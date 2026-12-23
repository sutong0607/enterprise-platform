import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import MockAdapter from 'axios-mock-adapter'
import { notifyError } from '../../utils/notify'
import { ApiError, http, request, setAuthAdapter, type HttpAuthAdapter } from '../http'

vi.mock('../../utils/notify', () => ({
  notifyError: vi.fn(),
  notifyWarning: vi.fn(),
  notifySuccess: vi.fn(),
}))

const success = <T>(data: T) => ({ code: 0, message: '成功', data, traceId: 'trace-ok' })
const unauthorized = {
  code: 401,
  message: '未认证或登录已过期',
  data: null,
  traceId: 'trace-401',
}

let mock: MockAdapter
let state: { token: string | null; refresh: string | null }
let adapter: HttpAuthAdapter

async function flush(ms = 20): Promise<void> {
  await new Promise((resolve) => setTimeout(resolve, ms))
}

function requestAuthHeader(index: number): string | undefined {
  const headers = mock.history.get[index]?.headers as Record<string, unknown> | undefined
  const value = headers?.Authorization ?? headers?.authorization
  return typeof value === 'string' ? value : undefined
}

beforeEach(() => {
  mock = new MockAdapter(http)
  state = { token: 'old-access', refresh: 'old-refresh' }
  adapter = {
    getAccessToken: vi.fn(() => state.token),
    hasRefreshToken: vi.fn(() => state.refresh !== null),
    refresh: vi.fn(async () => {
      state.token = 'new-access'
      state.refresh = 'new-refresh'
    }),
    onAuthFailure: vi.fn(),
  }
  setAuthAdapter(adapter)
})

afterEach(() => {
  mock.restore()
  setAuthAdapter(null)
})

describe('http request layer', () => {
  it('unwraps Result.data and injects the in-memory Bearer access token', async () => {
    mock.onGet('/demo').reply(200, success({ id: '1', name: 'demo' }))

    const data = await request.get<{ id: string; name: string }>('/demo')

    expect(data).toEqual({ id: '1', name: 'demo' })
    expect(requestAuthHeader(0)).toBe('Bearer old-access')
  })

  it('rejects a non-zero business code with the backend message and notifies once', async () => {
    const body = {
      code: 1000,
      message: '部门下存在用户，不能删除',
      data: null,
      traceId: 'trace-biz',
    }
    mock.onPost('/biz').reply(200, body)

    const error = await request.post('/biz').catch((reason: unknown) => reason)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({
      name: 'ApiError',
      code: 1000,
      httpStatus: 200,
      message: '部门下存在用户，不能删除',
      traceId: 'trace-biz',
    })
    expect(notifyError).toHaveBeenCalledTimes(1)
    expect(notifyError).toHaveBeenCalledWith('部门下存在用户，不能删除')
  })

  it('uses the backend message for an HTTP error and respects silent', async () => {
    const body = { code: 400, message: 'username 不能为空', data: null, traceId: 'trace-400' }
    mock.onPost('/login').reply(400, body)

    await expect(request.post('/login', {}, { silent: true })).rejects.toMatchObject({
      code: 400,
      httpStatus: 400,
      message: 'username 不能为空',
    })
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('on 401 refreshes once, retries with the new token and shows no error toast', async () => {
    mock
      .onGet('/secure')
      .replyOnce(401, unauthorized)
      .onGet('/secure')
      .replyOnce(200, success('ok'))

    const data = await request.get<string>('/secure')

    expect(data).toBe('ok')
    expect(adapter.refresh).toHaveBeenCalledTimes(1)
    expect(mock.history.get).toHaveLength(2)
    expect(requestAuthHeader(0)).toBe('Bearer old-access')
    expect(requestAuthHeader(1)).toBe('Bearer new-access')
    expect(adapter.onAuthFailure).not.toHaveBeenCalled()
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('single-flights concurrent 401s: both requests share one refresh and both retry', async () => {
    mock.onGet('/a').replyOnce(401, unauthorized).onGet('/a').replyOnce(200, success('A'))
    mock.onGet('/b').replyOnce(401, unauthorized).onGet('/b').replyOnce(200, success('B'))

    let release!: () => void
    const gate = new Promise<void>((resolve) => {
      release = resolve
    })
    adapter.refresh = vi.fn(async () => {
      await gate
      state.token = 'new-access'
      state.refresh = 'new-refresh'
    })

    const first = request.get<string>('/a')
    const second = request.get<string>('/b')
    await flush()
    expect(adapter.refresh).toHaveBeenCalledTimes(1)

    release()
    await expect(Promise.all([first, second])).resolves.toEqual(['A', 'B'])

    expect(adapter.refresh).toHaveBeenCalledTimes(1)
    expect(mock.history.get.filter((config) => config.url === '/a')).toHaveLength(2)
    expect(mock.history.get.filter((config) => config.url === '/b')).toHaveLength(2)
    expect(adapter.onAuthFailure).not.toHaveBeenCalled()
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('calls onAuthFailure without retrying when refresh fails', async () => {
    mock.onGet('/secure').replyOnce(401, unauthorized)
    adapter.refresh = vi.fn(async () => {
      throw new Error('refresh endpoint rejected')
    })

    const error = await request.get('/secure').catch((reason: unknown) => reason)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ code: 401, httpStatus: 401 })
    expect(adapter.refresh).toHaveBeenCalledTimes(1)
    expect(adapter.onAuthFailure).toHaveBeenCalledTimes(1)
    expect(mock.history.get).toHaveLength(1)
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('retries at most once: a 401 on the retried request calls onAuthFailure', async () => {
    mock.onGet('/secure').replyOnce(401, unauthorized).onGet('/secure').replyOnce(401, unauthorized)

    await expect(request.get('/secure')).rejects.toMatchObject({ code: 401 })

    expect(adapter.refresh).toHaveBeenCalledTimes(1)
    expect(adapter.onAuthFailure).toHaveBeenCalledTimes(1)
    expect(mock.history.get).toHaveLength(2)
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('does not attempt refresh for endpoints marked skipAuthRefresh such as /auth/login', async () => {
    mock
      .onPost('/auth/login')
      .reply(401, { code: 401, message: '用户名或密码错误', data: null, traceId: 't' })

    await expect(
      request.post('/auth/login', {}, { skipAuth: true, skipAuthRefresh: true, silent: true }),
    ).rejects.toMatchObject({ code: 401, message: '用户名或密码错误' })

    expect(adapter.refresh).not.toHaveBeenCalled()
    expect(adapter.onAuthFailure).not.toHaveBeenCalled()
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('normalises a network failure and notifies', async () => {
    mock.onGet('/net').networkError()

    const error = await request.get('/net').catch((reason: unknown) => reason)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ code: -1, httpStatus: null })
    expect((error as ApiError).message).toContain('网络异常')
    expect(notifyError).toHaveBeenCalledTimes(1)
    expect(notifyError).toHaveBeenCalledWith((error as ApiError).message)
  })

  it('normalises a timeout and notifies with a timeout message', async () => {
    mock.onGet('/slow').timeout()

    const error = await request.get('/slow').catch((reason: unknown) => reason)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ code: -1, httpStatus: null })
    expect((error as ApiError).message).toBe('请求超时，请稍后重试')
    expect(notifyError).toHaveBeenCalledWith('请求超时，请稍后重试')
  })
})
