import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import * as auth from '../auth'
import * as billing from '../billing'
import * as crm from '../crm'
import * as files from '../files'
import * as form from '../form'
import * as health from '../health'
import { http } from '../http'
import * as kb from '../kb'
import * as message from '../message'
import * as open from '../open'
import * as report from '../report'
import * as search from '../search'
import * as system from '../system'
import * as workflow from '../workflow'

/**
 * A permissive stand-in argument: stringifies to 'x', is callable and spreads as
 * an empty object. API helpers are thin wrappers, so this exercises every helper's
 * URL/method construction without hand-writing a payload for each one.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any -- permissive proxy for thin API wrappers
const anyArg: any = new Proxy(
  {},
  {
    get(_target, prop) {
      if (prop === Symbol.toPrimitive) return () => 'x'
      if (prop === 'then') return undefined
      if (prop === 'toString') return () => 'x'
      if (prop === 'valueOf') return () => 0
      return anyArg
    },
  },
)

const modules: Record<string, Record<string, unknown>> = {
  auth,
  billing,
  crm,
  files,
  form,
  kb,
  message,
  open,
  report,
  search,
  system,
  workflow,
}

describe('frontend api modules', () => {
  let mock: MockAdapter
  let calls: Array<{ method?: string; url?: string; params?: unknown; data?: unknown }>

  beforeEach(() => {
    mock = new MockAdapter(http)
    calls = []
    mock.onAny().reply((config) => {
      calls.push({
        method: config.method,
        url: config.url,
        params: config.params,
        data: config.data,
      })
      return [200, { code: 0, message: 'ok', data: {}, traceId: 'test-trace' }]
    })
  })

  afterEach(() => {
    mock.restore()
  })

  it('every exported API helper sends a request and resolves through the Result unwrapper', async () => {
    for (const [moduleName, mod] of Object.entries(modules)) {
      const exported = Object.entries(mod).filter(
        ([name, value]) =>
          typeof value === 'function' &&
          !(
            moduleName === 'health' &&
            (name === 'fetchHealth' || name === 'getHealthErrorMessage')
          ),
      )
      expect(exported.length, `${moduleName} should export request helpers`).toBeGreaterThan(0)
      for (const [name, fn] of exported) {
        const before = calls.length
        const result = await (fn as (...args: unknown[]) => Promise<unknown>)(
          anyArg,
          anyArg,
          anyArg,
        )
        expect(calls.length, `${moduleName}.${name} must dispatch a request`).toBeGreaterThan(
          before,
        )
        expect(result, `${moduleName}.${name} should return the unwrapped data`).toEqual({})
      }
    }
  })

  it('builds query strings with cleanParams and encodes path ids', async () => {
    await system.listUsers()
    await system.getUser('u/1 2')
    await system.listAuditLogs({ module: 'crm', username: 'admin', page: 2, size: 20 })
    await billing.getBillingPlan('p/1')
    await crm.getCustomer('c/1')

    expect(calls[0]).toMatchObject({ method: 'get', url: '/system/users' })
    expect(calls[1]).toMatchObject({ method: 'get', url: '/system/users/u%2F1%202' })
    expect(calls[2].url).toBe('/system/audit-logs')
    expect(calls[2].params).toEqual({ module: 'crm', username: 'admin', page: 2, size: 20 })
    expect(calls[3]).toMatchObject({ method: 'get', url: '/billing/plans/p%2F1' })
    expect(calls[4]).toMatchObject({ method: 'get', url: '/crm/customers/c%2F1' })
  })

  it('uses the declared HTTP verb for writes', async () => {
    await system.createUser({} as never)
    await system.updateUser('u1', {} as never)
    await system.deleteUser('u1')
    await billing.refundBillingPayment('p1', 'refund')
    await crm.deleteOpportunity('o1')
    await workflow.approveTask('t1', 'ok')
    await report.publishDashboard('d1')
    await kb.rollbackKbDoc('doc1', 2)

    expect(calls.map((call) => call.method)).toEqual([
      'post',
      'put',
      'delete',
      'post',
      'delete',
      'post',
      'post',
      'post',
    ])
  })

  it('health helpers map axios and unknown failures to readable messages', () => {
    expect(health.getHealthErrorMessage(new Error('offline'))).toBe('offline')
    expect(health.getHealthErrorMessage(null)).toBe('未知错误')
    const withResponse = Object.assign(new Error('x'), {
      isAxiosError: true,
      response: { status: 503 },
    })
    expect(health.getHealthErrorMessage(withResponse)).toBe('健康检查失败：HTTP 503')
    const noResponse = Object.assign(new Error('x'), { isAxiosError: true })
    expect(health.getHealthErrorMessage(noResponse)).toContain('无法连接后端服务')
  })
})
