import type { AxiosRequestConfig } from 'axios'
import type { CaptchaResponse, LoginRequestBody, LoginResponse, MeResponse } from '../types/auth'
import { request } from './http'

/** Stage 3/4 auth endpoints. All of them return the unified Result envelope. */

export function captchaApi(): Promise<CaptchaResponse> {
  return request.get<CaptchaResponse>('/auth/captcha', { skipAuth: true })
}

export function loginApi(
  body: LoginRequestBody,
  config?: AxiosRequestConfig,
): Promise<LoginResponse> {
  return request.post<LoginResponse>('/auth/login', body, {
    skipAuth: true,
    skipAuthRefresh: true,
    ...config,
  })
}

export function refreshApi(
  refreshToken: string,
  config?: AxiosRequestConfig,
): Promise<LoginResponse> {
  return request.post<LoginResponse>(
    '/auth/refresh',
    { refreshToken },
    { skipAuth: true, skipAuthRefresh: true, ...config },
  )
}

export function logoutApi(
  refreshToken?: string | null,
  config?: AxiosRequestConfig,
): Promise<void> {
  return request.post<void>('/auth/logout', refreshToken ? { refreshToken } : {}, config)
}

export function meApi(config?: AxiosRequestConfig): Promise<MeResponse> {
  return request.get<MeResponse>('/auth/me', config)
}
