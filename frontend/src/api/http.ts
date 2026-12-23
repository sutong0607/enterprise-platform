import axios, { AxiosError, type AxiosRequestConfig, type AxiosResponse } from 'axios'
import type { ApiResult } from '../types/api'
import { notifyError } from '../utils/notify'

/**
 * Per-request switches understood by the interceptors.
 *
 * - skipAuth: do not inject the Authorization header (login/captcha/refresh).
 * - skipAuthRefresh: a 401 from this request must not trigger refresh (refresh itself).
 * - silent: suppress the global error toast; the caller renders the error inline.
 */
declare module 'axios' {
  export interface AxiosRequestConfig {
    skipAuth?: boolean
    skipAuthRefresh?: boolean
    silent?: boolean
    _retry?: boolean
    _sentToken?: string | null
  }
}

export interface ApiErrorInit {
  message: string
  code: number
  httpStatus: number | null
  traceId?: string
  data?: unknown
  cause?: unknown
}

/** Normalised error for every failed request (transport, HTTP or business code). */
export class ApiError extends Error {
  readonly code: number
  readonly httpStatus: number | null
  readonly traceId: string | undefined
  readonly data: unknown

  constructor(init: ApiErrorInit) {
    super(init.message, init.cause === undefined ? undefined : { cause: init.cause })
    this.name = 'ApiError'
    this.code = init.code
    this.httpStatus = init.httpStatus
    this.traceId = init.traceId
    this.data = init.data
  }
}

/**
 * The request layer only needs these three capabilities from the auth session.
 * The Pinia store registers itself as the adapter in main.ts, which keeps
 * http.ts free of circular store/router imports and makes it unit-testable.
 */
export interface HttpAuthAdapter {
  getAccessToken(): string | null
  hasRefreshToken(): boolean
  /** Rotate the session; must persist the new access token in the store. */
  refresh(): Promise<unknown>
  /** Clear auth state, routes and navigate to /login. */
  onAuthFailure(): void
}

export const http = axios.create({
  baseURL: '/api',
  timeout: 15000,
  headers: { Accept: 'application/json' },
})

let authAdapter: HttpAuthAdapter | null = null
let refreshInFlight: Promise<void> | null = null

export function setAuthAdapter(adapter: HttpAuthAdapter | null): void {
  authAdapter = adapter
  refreshInFlight = null
}

export function isApiResult(value: unknown): value is ApiResult<unknown> {
  if (typeof value !== 'object' || value === null) return false
  const candidate = value as { code?: unknown; message?: unknown }
  return typeof candidate.code === 'number' && typeof candidate.message === 'string'
}

/** Single-flight refresh: all concurrent 401s await the same rotation. */
function refreshSession(): Promise<void> {
  if (!authAdapter) {
    return Promise.reject(
      new ApiError({ message: '登录状态已失效，请重新登录', code: 401, httpStatus: null }),
    )
  }
  if (!refreshInFlight) {
    const adapter = authAdapter
    refreshInFlight = Promise.resolve()
      .then(() => adapter.refresh())
      .then(() => undefined)
      .finally(() => {
        refreshInFlight = null
      })
  }
  return refreshInFlight
}

function fallbackHttpMessage(status: number): string {
  if (status === 401) return '登录状态已失效，请重新登录'
  if (status === 403) return '无访问权限'
  if (status === 404) return '请求的资源不存在'
  if (status >= 500) return '服务器内部错误，请稍后重试'
  return `请求失败（HTTP ${status}）`
}

function apiErrorFromResponse(error: AxiosError, status: number | null): ApiError {
  const body: unknown = error.response?.data
  if (isApiResult(body)) {
    return new ApiError({
      message: body.message || fallbackHttpMessage(status ?? 500),
      code: body.code,
      httpStatus: status,
      traceId: body.traceId,
      data: body.data,
      cause: error,
    })
  }
  if (status !== null) {
    return new ApiError({
      message: fallbackHttpMessage(status),
      code: status,
      httpStatus: status,
      cause: error,
    })
  }
  const code = error.code ?? ''
  const isTimeout =
    code === 'ECONNABORTED' || code === 'ETIMEDOUT' || /timeout/i.test(error.message)
  return new ApiError({
    message: isTimeout ? '请求超时，请稍后重试' : '网络异常，无法连接服务器',
    code: -1,
    httpStatus: null,
    cause: error,
  })
}

http.interceptors.request.use((config) => {
  if (!config.skipAuth) {
    const token = authAdapter?.getAccessToken() ?? null
    config._sentToken = token
    if (token) config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

http.interceptors.response.use(
  // The interceptor unwraps Result.data even though axios types say AxiosResponse;
  // `request` below casts the resolved value to T. No caller should use raw http.
  (response: AxiosResponse): AxiosResponse => {
    const body: unknown = response.data
    if (isApiResult(body)) {
      if (body.code === 0) return body.data as unknown as AxiosResponse
      const error = new ApiError({
        message: body.message || '请求失败',
        code: body.code,
        httpStatus: response.status,
        traceId: body.traceId,
        data: body.data,
      })
      if (!response.config.silent) notifyError(error.message)
      throw error
    }
    return body as unknown as AxiosResponse
  },
  async (error: unknown): Promise<unknown> => {
    if (!axios.isAxiosError(error)) {
      const message = error instanceof Error ? error.message : '请求失败，请稍后重试'
      notifyError(message)
      throw error
    }
    const config = error.config
    const status: number | null = error.response?.status ?? null

    if (status === 401 && config && !config.skipAuthRefresh) {
      let retryWithFreshToken = false
      if (config._retry !== true) {
        const currentToken = authAdapter?.getAccessToken() ?? null
        if (currentToken !== null && currentToken !== config._sentToken) {
          // Another request already rotated the token while this one was in flight.
          retryWithFreshToken = true
        } else if (authAdapter?.hasRefreshToken()) {
          try {
            await refreshSession()
            retryWithFreshToken = true
          } catch {
            retryWithFreshToken = false
          }
        }
      }
      if (retryWithFreshToken) {
        config._retry = true
        // A 401 must never pop an error toast when refresh+retry succeeds.
        return http.request(config)
      }
      authAdapter?.onAuthFailure()
      throw apiErrorFromResponse(error, status)
    }

    const apiError = apiErrorFromResponse(error, status)
    if (!config?.silent) notifyError(apiError.message)
    throw apiError
  },
)

/** Typed helpers whose resolved value is the unwrapped `Result.data`. */
export const request = {
  get<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    return http.get(url, config) as unknown as Promise<T>
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return http.post(url, data, config) as unknown as Promise<T>
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return http.put(url, data, config) as unknown as Promise<T>
  },
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    return http.delete(url, config) as unknown as Promise<T>
  },
}
