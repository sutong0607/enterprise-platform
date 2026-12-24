import { request, type APIRequestContext, type Page } from '@playwright/test'
import { createHmac, randomUUID } from 'node:crypto'
import Redis from 'ioredis'
import mysql from 'mysql2/promise'

export const API_URL = (process.env.E2E_API_URL ?? 'http://127.0.0.1:8080').replace(/\/$/, '')
export const WEB_URL = (process.env.E2E_WEB_URL ?? 'http://127.0.0.1:5173').replace(/\/$/, '')
/** Run id shared by all files when passed in (npm run e2e sets E2E_RID). */
export const RID = process.env.E2E_RID ?? Date.now().toString(36).toUpperCase().slice(-6)

export function tag(prefix: string, suffix: string | number = ''): string {
  return `${prefix}${RID}${suffix}`.toUpperCase().replace(/[^A-Z0-9_-]/g, '')
}

// ------------------------------------------------------------------ Redis (captcha lookup)

let redisClient: Redis | null = null

export function redis(): Redis {
  if (!redisClient) {
    redisClient = new Redis({
      host: process.env.E2E_REDIS_HOST ?? '127.0.0.1',
      port: Number(process.env.E2E_REDIS_PORT ?? 6379),
      password: process.env.E2E_REDIS_PASSWORD || undefined,
      maxRetriesPerRequest: 1,
      lazyConnect: false,
    })
  }
  return redisClient
}

export async function redisGet(key: string): Promise<string> {
  const value = await redis().get(key)
  if (!value) throw new Error(`Redis key missing: ${key}`)
  return value
}

export async function closeRedis(): Promise<void> {
  if (redisClient) {
    await redisClient.quit().catch(() => undefined)
    redisClient = null
  }
}

// ------------------------------------------------------------------ MySQL fixtures (tenant isolation)

export function mysqlConfigured(): boolean {
  return Boolean(process.env.E2E_MYSQL_HOST)
}

export async function withMysql<T>(fn: (conn: mysql.Connection) => Promise<T>): Promise<T> {
  const conn = await mysql.createConnection({
    host: process.env.E2E_MYSQL_HOST,
    port: Number(process.env.E2E_MYSQL_PORT ?? 3306),
    user: process.env.E2E_MYSQL_USER ?? 'app',
    password: process.env.E2E_MYSQL_PASSWORD ?? '',
    database: process.env.E2E_MYSQL_DATABASE ?? 'enterprise_platform',
  })
  try {
    return await fn(conn)
  } finally {
    await conn.end()
  }
}

// ------------------------------------------------------------------ API client

export interface ApiResponse {
  status: number
  body: any
  headers: Record<string, string>
}

export interface Session {
  accessToken: string
  refreshToken: string
  [key: string]: unknown
}

interface CallOptions {
  token?: string
  data?: unknown
  headers?: Record<string, string>
  raw?: string
}

export class Api {
  constructor(private readonly ctx: APIRequestContext) {}

  static async create(): Promise<Api> {
    const ctx = await request.newContext({
      baseURL: API_URL,
      extraHTTPHeaders: { Accept: 'application/json' },
    })
    return new Api(ctx)
  }

  async call(method: string, path: string, opts: CallOptions = {}): Promise<ApiResponse> {
    const headers: Record<string, string> = { ...(opts.headers ?? {}) }
    if (opts.token) headers.Authorization = `Bearer ${opts.token}`
    const res = await this.ctx.fetch(path, {
      method,
      headers,
      data: opts.raw !== undefined ? opts.raw : opts.data,
      failOnStatusCode: false,
    })
    const text = await res.text()
    let body: any = null
    try {
      body = JSON.parse(text)
    } catch {
      body = null
    }
    return { status: res.status(), body, headers: res.headers() }
  }

  async ok<T = any>(method: string, path: string, opts: CallOptions = {}): Promise<T> {
    const res = await this.call(method, path, opts)
    if (res.status !== 200 || !res.body || res.body.code !== 0) {
      throw new Error(
        `expected OK ${method} ${path} -> ${res.status} ${JSON.stringify(res.body).slice(0, 400)}`,
      )
    }
    return res.body.data as T
  }

  /** Fetch a binary (signed invoice download) and return the raw bytes for PDF magic checks. */
  async fetchBinary(path: string): Promise<{ status: number; body: Buffer; contentType: string }> {
    const res = await this.ctx.fetch(path, { failOnStatusCode: false })
    return {
      status: res.status(),
      body: Buffer.from(await res.body()),
      contentType: res.headers()['content-type'] ?? '',
    }
  }

  async expectStatus(
    method: string,
    path: string,
    opts: CallOptions,
    status: number,
  ): Promise<ApiResponse> {
    const res = await this.call(method, path, opts)
    if (res.status !== status) {
      throw new Error(
        `expected ${status} for ${method} ${path} -> got ${res.status} ${JSON.stringify(res.body).slice(0, 300)}`,
      )
    }
    return res
  }

  async login(username: string, password: string, tenantCode?: string): Promise<Session> {
    const captcha = await this.ok<any>('GET', '/auth/captcha')
    const code = await redisGet(`auth:captcha:${captcha.uuid}`)
    const payload: Record<string, unknown> = { username, password, uuid: captcha.uuid, code }
    if (tenantCode) payload.tenantCode = tenantCode
    return this.ok<Session>('POST', '/auth/login', { data: payload })
  }

  async dispose(): Promise<void> {
    await this.ctx.dispose()
  }
}

// ------------------------------------------------------------------ billing callback signature

export function callbackSecret(): string {
  return (
    process.env.E2E_BILLING_CALLBACK_SECRET ??
    process.env.BILLING_CALLBACK_SECRET ??
    'billing-local-callback-secret-0123456789abcdef'
  )
}

export function signCallback(timestamp: number | string, nonce: string, rawBody: string): string {
  return createHmac('sha256', callbackSecret())
    .update(`${timestamp}.${nonce}.${rawBody}`)
    .digest('hex')
}

export function paymentCallbackRaw(
  paymentNo: string,
  callbackId: string,
  providerTxnId: string,
  amount: string,
): string {
  return JSON.stringify({
    paymentNo,
    callbackId,
    providerTxnId,
    amount: Number(amount),
    currency: 'CNY',
    status: 'SUCCESS',
  })
}

/** Send the signed billing public callback through the API. */
export async function sendPaymentCallback(
  api: Api,
  raw: string,
  opts: { signature?: string; timestamp?: number | string; nonce?: string } = {},
): Promise<ApiResponse> {
  const timestamp = opts.timestamp ?? Math.floor(Date.now() / 1000)
  const nonce = opts.nonce ?? `E2E-N-${randomUUID()}`
  const signature = opts.signature ?? signCallback(timestamp, nonce, raw)
  return api.call('POST', '/billing/public/payment-callback', {
    raw,
    headers: {
      'Content-Type': 'application/json',
      'X-Billing-Signature': signature,
      'X-Billing-Timestamp': String(timestamp),
      'X-Billing-Nonce': nonce,
    },
  })
}

// ------------------------------------------------------------------ UI login

/**
 * Log in through the real Vue login form. The captcha answer is read from Redis (the same
 * backing store the backend uses); the login page's own captcha API call supplies the uuid.
 */
export async function loginUi(
  page: Page,
  username: string,
  password: string,
  tenantCode?: string,
): Promise<void> {
  const uuids: string[] = []
  page.on('response', async (response) => {
    try {
      if (response.url().includes('/api/auth/captcha') && response.status() === 200) {
        const json = await response.json()
        if (json?.data?.uuid) uuids.push(json.data.uuid)
      }
    } catch {
      // ignore non-JSON responses
    }
  })
  await page.goto('/login', { waitUntil: 'domcontentloaded' })
  await page.locator('[data-testid=username]').fill(username)
  await page.locator('[data-testid=password]').fill(password)
  if (tenantCode) {
    await page.locator('.tenant-toggle').click()
    await page.locator('[data-testid=tenant-input]').fill(tenantCode)
  }
  const deadline = Date.now() + 15_000
  while (!uuids.length && Date.now() < deadline) await page.waitForTimeout(100)
  if (!uuids.length) throw new Error('no captcha uuid observed from /api/auth/captcha')
  const uuid = uuids[uuids.length - 1]
  const code = await redisGet(`auth:captcha:${uuid}`)
  await page.locator('[data-testid=captcha-code]').fill(code)
  await page.locator('[data-testid=login-submit]').click()
  await page.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 20_000 })
  await page.waitForSelector('.app-sidebar', { timeout: 20_000 })
  await page.waitForTimeout(300)
}
