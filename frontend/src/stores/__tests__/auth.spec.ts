import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { loginApi, logoutApi, meApi, refreshApi } from '../../api/auth'
import { ApiError } from '../../api/http'
import type { LoginResponse, MeResponse, MenuNode, UserInfo } from '../../types/auth'
import { REFRESH_TOKEN_KEY } from '../../utils/storage'
import { useAuthStore } from '../auth'

vi.mock('../../api/auth', () => ({
  captchaApi: vi.fn(),
  loginApi: vi.fn(),
  logoutApi: vi.fn(),
  meApi: vi.fn(),
  refreshApi: vi.fn(),
}))

const mockedLogin = vi.mocked(loginApi)
const mockedLogout = vi.mocked(logoutApi)
const mockedMe = vi.mocked(meApi)
const mockedRefresh = vi.mocked(refreshApi)

const user: UserInfo = {
  id: '1',
  tenantId: '1',
  username: 'admin',
  nickname: '超级管理员',
  realName: '超级管理员',
  deptId: '1',
  mobile: null,
  email: null,
  avatar: null,
  status: 1,
}

const dashboardMenu: MenuNode = {
  id: '1001',
  parentId: null,
  menuName: '工作台',
  menuType: 'C',
  routePath: '/dashboard',
  componentPath: 'dashboard/index',
  icon: 'Odometer',
  permissionCode: 'dashboard:overview:view',
  perms: 'dashboard:overview:view',
  sortNo: 10,
  visible: 1,
  children: [],
}

const loginResponse: LoginResponse = {
  accessToken: 'access-1',
  refreshToken: 'refresh-1',
  tokenType: 'Bearer',
  expiresIn: 1800,
  user,
  permissions: ['dashboard:overview:view', 'system:user:list'],
}

const rotatedResponse: LoginResponse = {
  ...loginResponse,
  accessToken: 'access-2',
  refreshToken: 'refresh-2',
}

const meResponse: MeResponse = {
  user,
  roles: ['SUPER_ADMIN'],
  permissions: ['dashboard:overview:view', 'system:user:list'],
  menus: [dashboardMenu],
}

beforeEach(() => {
  setActivePinia(createPinia())
  mockedLogin.mockResolvedValue(loginResponse)
  mockedMe.mockResolvedValue(meResponse)
  mockedRefresh.mockResolvedValue(rotatedResponse)
  mockedLogout.mockResolvedValue(undefined)
})

describe('auth store', () => {
  it('login keeps the access token in memory only and the refresh token in sessionStorage', async () => {
    const auth = useAuthStore()

    await auth.login('default', 'admin', 'Admin@123456', 'uuid-1', 'AB12')

    expect(mockedLogin).toHaveBeenCalledWith(
      {
        username: 'admin',
        password: 'Admin@123456',
        uuid: 'uuid-1',
        code: 'AB12',
        tenantCode: 'default',
      },
      { silent: true },
    )
    expect(auth.accessToken).toBe('access-1')
    expect(auth.refreshToken).toBe('refresh-1')
    expect(sessionStorage.getItem(REFRESH_TOKEN_KEY)).toBe('refresh-1')
    expect(localStorage.getItem(REFRESH_TOKEN_KEY)).toBeNull()
    expect(localStorage.length).toBe(0)
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.user).toEqual(user)
    expect(auth.permissions).toEqual(['dashboard:overview:view', 'system:user:list'])
    expect(auth.roles).toEqual(['SUPER_ADMIN'])
    expect(auth.menus).toEqual([dashboardMenu])
  })

  it('omits tenantCode when blank so the backend default tenant applies', async () => {
    const auth = useAuthStore()
    await auth.login('   ', 'admin', 'pw', 'uuid-1', 'AB12')

    const payload = mockedLogin.mock.calls[0][0]
    expect(payload).not.toHaveProperty('tenantCode')
    expect(payload).toMatchObject({
      username: 'admin',
      password: 'pw',
      uuid: 'uuid-1',
      code: 'AB12',
    })
  })

  it('F5 restore: a fresh store has no access token but keeps the refresh token, then refresh + loadMe rebuilds state', async () => {
    const first = useAuthStore()
    await first.login('default', 'admin', 'pw', 'uuid-1', 'AB12')

    // Simulate F5: new Pinia, memory gone, sessionStorage survives.
    setActivePinia(createPinia())
    const restored = useAuthStore()
    expect(restored.accessToken).toBeNull()
    expect(restored.refreshToken).toBe('refresh-1')
    expect(restored.user).toBeNull()
    expect(restored.menus).toEqual([])

    await restored.refresh()
    expect(mockedRefresh).toHaveBeenCalledWith('refresh-1', { silent: true })
    expect(restored.accessToken).toBe('access-2')
    expect(sessionStorage.getItem(REFRESH_TOKEN_KEY)).toBe('refresh-2')

    await restored.loadMe()
    expect(mockedMe).toHaveBeenCalledWith(undefined)
    expect(restored.roles).toEqual(['SUPER_ADMIN'])
    expect(restored.permissions).toEqual(['dashboard:overview:view', 'system:user:list'])
    expect(restored.menus).toEqual([dashboardMenu])
    expect(restored.user).toEqual(user)
  })

  it('clears tokens, user, permissions and menus when refresh fails', async () => {
    const auth = useAuthStore()
    await auth.login('default', 'admin', 'pw', 'uuid-1', 'AB12')
    mockedRefresh.mockRejectedValueOnce(
      new ApiError({ message: 'Refresh Token 无效或已过期', code: 401, httpStatus: 401 }),
    )

    await expect(auth.refresh()).rejects.toMatchObject({ code: 401 })

    expect(auth.accessToken).toBeNull()
    expect(auth.refreshToken).toBeNull()
    expect(auth.user).toBeNull()
    expect(auth.permissions).toEqual([])
    expect(auth.menus).toEqual([])
    expect(sessionStorage.getItem(REFRESH_TOKEN_KEY)).toBeNull()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.hasRefreshToken).toBe(false)
  })

  it('single-flights concurrent refresh calls', async () => {
    const auth = useAuthStore()
    await auth.login('default', 'admin', 'pw', 'uuid-1', 'AB12')
    let release!: () => void
    const gate = new Promise<void>((resolve) => {
      release = resolve
    })
    mockedRefresh.mockImplementation(async () => {
      await gate
      return rotatedResponse
    })

    const first = auth.refresh()
    const second = auth.refresh()
    release()
    await Promise.all([first, second])

    expect(mockedRefresh).toHaveBeenCalledTimes(1)
    expect(auth.accessToken).toBe('access-2')
  })

  it('rejects refresh without a token and never calls the api', async () => {
    const auth = useAuthStore()
    await expect(auth.refresh()).rejects.toMatchObject({ code: 401 })
    expect(mockedRefresh).not.toHaveBeenCalled()
  })

  it('logout revokes on the server then clears local state even if the request fails', async () => {
    const auth = useAuthStore()
    await auth.login('default', 'admin', 'pw', 'uuid-1', 'AB12')

    await auth.logout()
    expect(mockedLogout).toHaveBeenCalledWith('refresh-1', { silent: true })
    expect(auth.accessToken).toBeNull()
    expect(auth.refreshToken).toBeNull()
    expect(auth.permissions).toEqual([])
    expect(auth.menus).toEqual([])
    expect(sessionStorage.getItem(REFRESH_TOKEN_KEY)).toBeNull()

    await auth.login('default', 'admin', 'pw', 'uuid-1', 'AB12')
    mockedLogout.mockRejectedValueOnce(new Error('network down'))
    await auth.logout()
    expect(auth.accessToken).toBeNull()
    expect(sessionStorage.getItem(REFRESH_TOKEN_KEY)).toBeNull()
  })

  it('clears a partially established login session if loadMe fails', async () => {
    const auth = useAuthStore()
    mockedMe.mockRejectedValueOnce(new Error('me failed'))

    await expect(auth.login('default', 'admin', 'pw', 'uuid-1', 'AB12')).rejects.toThrow(
      'me failed',
    )

    expect(auth.accessToken).toBeNull()
    expect(auth.refreshToken).toBeNull()
    expect(auth.user).toBeNull()
    expect(auth.permissions).toEqual([])
    expect(auth.menus).toEqual([])
    expect(sessionStorage.getItem(REFRESH_TOKEN_KEY)).toBeNull()
  })

  it('hasPerm matches exact permission codes only', async () => {
    const auth = useAuthStore()
    await auth.login('default', 'admin', 'pw', 'uuid-1', 'AB12')

    expect(auth.hasPerm('system:user:list')).toBe(true)
    expect(auth.hasPerm('dashboard:overview:view')).toBe(true)
    expect(auth.hasPerm('system:user:create')).toBe(false)
    expect(auth.hasPerm('system')).toBe(false)
    expect(auth.hasPerm('')).toBe(false)
    expect(auth.hasPerm(null)).toBe(false)
    expect(auth.hasPerm(undefined)).toBe(false)
  })

  it('loadMe fills roles, permissions and menus from /auth/me', async () => {
    const auth = useAuthStore()
    const response = await auth.loadMe()

    expect(response).toEqual(meResponse)
    expect(auth.roles).toEqual(['SUPER_ADMIN'])
    expect(auth.permissions).toEqual(meResponse.permissions)
    expect(auth.menus).toEqual([dashboardMenu])
    expect(auth.user).toEqual(user)
  })
})
