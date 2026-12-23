import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { loginApi, logoutApi, meApi, refreshApi } from '../api/auth'
import { ApiError } from '../api/http'
import type { LoginRequestBody, LoginResponse, MeResponse, MenuNode, UserInfo } from '../types/auth'
import { REFRESH_TOKEN_KEY, readString, removeKey, writeString } from '../utils/storage'

/**
 * Auth session store.
 *
 * - Access token lives ONLY in this store's memory (never localStorage/sessionStorage).
 * - Refresh token lives in sessionStorage (`ep.auth.refreshToken`) so an F5 can
 *   restore the session by calling POST /auth/refresh and then GET /auth/me.
 */
export const useAuthStore = defineStore('auth', () => {
  const accessToken = ref<string | null>(null)
  const refreshToken = ref<string | null>(readString('session', REFRESH_TOKEN_KEY) || null)
  const user = ref<UserInfo | null>(null)
  const roles = ref<string[]>([])
  const permissions = ref<string[]>([])
  const menus = ref<MenuNode[]>([])

  let refreshInFlight: Promise<void> | null = null

  const isAuthenticated = computed(() => accessToken.value !== null)
  const hasRefreshToken = computed(() => refreshToken.value !== null)
  /** Getter-style permission check: auth.hasPerm('system:user:list'). */
  const hasPerm = computed(() => {
    return (code: string | null | undefined): boolean =>
      typeof code === 'string' && code.length > 0 && permissions.value.includes(code)
  })

  function applyLoginResponse(response: LoginResponse): void {
    accessToken.value = response.accessToken
    refreshToken.value = response.refreshToken
    writeString('session', REFRESH_TOKEN_KEY, response.refreshToken)
    user.value = response.user
    permissions.value = Array.isArray(response.permissions) ? [...response.permissions] : []
  }

  function clearAuth(): void {
    accessToken.value = null
    refreshToken.value = null
    user.value = null
    roles.value = []
    permissions.value = []
    menus.value = []
    removeKey('session', REFRESH_TOKEN_KEY)
  }

  /**
   * Login: POST /auth/login then GET /auth/me to fill permissions + menus.
   * `tenantCode` is optional; an empty value is omitted so the backend default applies.
   */
  async function login(
    tenantCode: string | undefined,
    username: string,
    password: string,
    captchaUuid: string,
    captchaCode: string,
  ): Promise<void> {
    const body: LoginRequestBody = {
      username,
      password,
      uuid: captchaUuid,
      code: captchaCode,
    }
    const tenant = tenantCode?.trim()
    if (tenant) body.tenantCode = tenant
    const response = await loginApi(body, { silent: true })
    applyLoginResponse(response)
    try {
      await loadMe({ silent: true })
    } catch (error) {
      clearAuth()
      throw error
    }
  }

  /**
   * Rotate the refresh token. Concurrent callers share one in-flight request.
   * On failure the local session is cleared (the http layer then redirects to /login).
   */
  function refresh(): Promise<void> {
    if (refreshInFlight) return refreshInFlight
    const token = refreshToken.value ?? readString('session', REFRESH_TOKEN_KEY)
    if (!token) {
      clearAuth()
      return Promise.reject(
        new ApiError({ message: '登录状态已失效，请重新登录', code: 401, httpStatus: null }),
      )
    }
    const task = (async () => {
      try {
        const response = await refreshApi(token, { silent: true })
        applyLoginResponse(response)
      } catch (error) {
        clearAuth()
        throw error
      }
    })().finally(() => {
      refreshInFlight = null
    })
    refreshInFlight = task
    return task
  }

  async function loadMe(options?: { silent?: boolean }): Promise<MeResponse> {
    const me = await meApi(options?.silent ? { silent: true } : undefined)
    user.value = me.user
    roles.value = Array.isArray(me.roles) ? [...me.roles] : []
    permissions.value = Array.isArray(me.permissions) ? [...me.permissions] : []
    menus.value = Array.isArray(me.menus) ? me.menus : []
    return me
  }

  /** Best-effort server logout; local state is always cleared. */
  async function logout(): Promise<void> {
    const token = refreshToken.value
    try {
      if (accessToken.value) await logoutApi(token, { silent: true })
    } catch {
      // Server may be unreachable or the token already revoked: still clear locally.
    } finally {
      clearAuth()
    }
  }

  return {
    accessToken,
    refreshToken,
    user,
    roles,
    permissions,
    menus,
    isAuthenticated,
    hasRefreshToken,
    hasPerm,
    login,
    refresh,
    loadMe,
    logout,
    clearAuth,
  }
})
