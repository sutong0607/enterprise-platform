import { expect, test } from '@playwright/test'
import { Api, RID, closeRedis, loginUi, tag } from '../support/api'

const PASSWORD = 'E2eStage13@123'

test.describe('主流程 · 登录与权限', () => {
  let api: Api
  test.beforeAll(async () => {
    api = await Api.create()
  })
  test.afterAll(async () => {
    await api.dispose()
    await closeRedis()
  })

  test('管理员通过真实登录页（图形验证码）登录并进入计费页面', async ({ page }) => {
    const pageErrors: string[] = []
    page.on('pageerror', (error) => pageErrors.push(error.message))

    await loginUi(page, 'admin', 'Admin@123456')
    await page.goto('/billing/plan', { waitUntil: 'domcontentloaded' })
    await page.locator('[data-testid=billing-plan-page]').waitFor({ timeout: 20_000 })
    await expect(page.locator('[data-testid=billing-plan-page]')).toContainText('套餐')
    expect(pageErrors).toEqual([])
  })

  test('无权限角色被后端 403 拒绝，管理员仍可访问计费接口', async () => {
    const admin = await api.login('admin', 'Admin@123456')
    const roleCode = tag('E13ROLE')
    const username = `e13_${RID.toLowerCase()}`.slice(0, 32)

    const role = await api.ok<any>('POST', '/system/roles', {
      token: admin.accessToken,
      data: { roleCode, roleName: `E2E 无权限角色 ${RID}` },
    })
    await api.ok('POST', '/system/users', {
      token: admin.accessToken,
      data: {
        username,
        password: PASSWORD,
        nickname: `E2E 无权限用户 ${RID}`,
        deptId: '1',
        roleIds: [role.id],
      },
    })

    const limited = await api.login(username, PASSWORD)
    const me = await api.ok<any>('GET', '/auth/me', { token: limited.accessToken })
    expect(me.user.username).toBe(username)
    expect(me.permissions).toEqual([])

    // Backend @PreAuthorize is the authority: both billing and admin endpoints are 403.
    await api.expectStatus('GET', '/billing/plans', { token: limited.accessToken }, 403)
    await api.expectStatus('GET', '/system/users', { token: limited.accessToken }, 403)

    // Admin (SUPER_ADMIN seeded role) keeps access.
    const plans = await api.ok<any>('GET', '/billing/plans', { token: admin.accessToken })
    expect(Array.isArray(plans.list)).toBe(true)

    // Tenant code login path is exercised elsewhere; the default tenant still works.
    const again = await api.login('admin', 'Admin@123456')
    expect(again.accessToken).toBeTruthy()
  })
})
