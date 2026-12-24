/**
 * Stage 14 core API load profile (k6).
 *
 * Scenarios: login (real captcha from Redis-backed keys prepared beforehand),
 * auth/me, CRM customer list, workflow todo, report dataset test-run, billing bills.
 * Run through perf/run-k6.sh (it prepares captchas and points BASE_URL at the real stack).
 *
 * Thresholds: all read APIs P95 < 300ms, overall error rate < 0.5%.
 * Login is BCrypt-bound (cost 10) and gets its own P95 < 800ms target instead of weakening hashing.
 */
import http from 'k6/http'
import { check } from 'k6'
import { SharedArray } from 'k6/data'
import exec from 'k6/execution'

const BASE = __ENV.BASE_URL || 'http://127.0.0.1:8080'
const CAPTCHA_FILE = __ENV.CAPTCHA_FILE || '/perf/captchas.json'
const captchas = new SharedArray('captchas', () => JSON.parse(open(CAPTCHA_FILE)))

const jsonHeaders = (token) => ({
  Accept: 'application/json',
  'Content-Type': 'application/json',
  ...(token ? { Authorization: `Bearer ${token}` } : {}),
})

export const options = {
  scenarios: {
    login: {
      executor: 'constant-vus',
      vus: 1,
      duration: '20s',
      exec: 'loginFlow',
    },
    me: {
      executor: 'constant-vus',
      vus: 3,
      duration: '20s',
      exec: 'meFlow',
    },
    customers: {
      executor: 'constant-vus',
      vus: 3,
      duration: '20s',
      exec: 'customersFlow',
    },
    workflow_todo: {
      executor: 'constant-vus',
      vus: 2,
      duration: '20s',
      exec: 'todoFlow',
    },
    report_query: {
      executor: 'constant-vus',
      vus: 2,
      duration: '20s',
      exec: 'reportFlow',
    },
    bills: {
      executor: 'constant-vus',
      vus: 2,
      duration: '20s',
      exec: 'billsFlow',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.005'],
    http_req_duration: ['p(95)<300'],
    'http_req_duration{scenario:login}': ['p(95)<800'],
    'http_req_failed{scenario:login}': ['rate<0.005'],
    'http_req_duration{scenario:me}': ['p(95)<300'],
    'http_req_duration{scenario:customers}': ['p(95)<300'],
    'http_req_duration{scenario:workflow_todo}': ['p(95)<300'],
    'http_req_duration{scenario:report_query}': ['p(95)<300'],
    'http_req_duration{scenario:bills}': ['p(95)<300'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
}

function ok(res) {
  return check(res, {
    'status 200': (r) => r.status === 200,
    'business code 0': (r) => {
      try {
        return r.json('code') === 0
      } catch (e) {
        return false
      }
    },
  })
}

export function setup() {
  // One admin login for the read scenarios.
  const first = captchas[captchas.length - 1]
  const login = http.post(
    `${BASE}/auth/login`,
    JSON.stringify({
      username: 'admin',
      password: 'Admin@123456',
      uuid: first.uuid,
      code: first.code,
    }),
    { headers: { 'Content-Type': 'application/json' } },
  )
  if (login.status !== 200) throw new Error(`setup login failed: ${login.status} ${login.body}`)
  const token = login.json('data.accessToken')

  // Real report dataset (SQL guard + tenant predicate exercised by test-run).
  const datasetName = `S14 perf dataset ${Date.now()}`
  const ds = http.post(
    `${BASE}/report/datasets`,
    JSON.stringify({
      datasetName,
      description: 'Stage 14 k6 report query scenario',
      sqlTemplate:
        'SELECT c.customer_no, c.customer_name, c.dept_id FROM crm_customer c ORDER BY c.customer_no',
      params: [],
      fields: [
        { name: 'customer_no', label: '客户编号', type: 'STRING' },
        { name: 'customer_name', label: '客户名称', type: 'STRING' },
        { name: 'dept_id', label: '部门', type: 'NUMBER' },
      ],
      timeoutSeconds: 10,
      maxRows: 200,
      cacheSeconds: 0,
    }),
    { headers: jsonHeaders(token) },
  )
  if (ds.status !== 200) throw new Error(`setup dataset failed: ${ds.status} ${ds.body}`)
  const datasetId = ds.json('data.id')

  return { token, datasetId }
}

export function loginFlow() {
  const index = exec.scenario.iterationInTest
  if (index >= captchas.length) throw new Error('captcha pool exhausted')
  const pair = captchas[index]
  const res = http.post(
    `${BASE}/auth/login`,
    JSON.stringify({
      username: 'admin',
      password: 'Admin@123456',
      uuid: pair.uuid,
      code: pair.code,
    }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'login' } },
  )
  ok(res)
}

export function meFlow(data) {
  ok(http.get(`${BASE}/auth/me`, { headers: jsonHeaders(data.token), tags: { name: 'auth_me' } }))
}

export function customersFlow(data) {
  ok(
    http.get(`${BASE}/crm/customers?page=1&size=20`, {
      headers: jsonHeaders(data.token),
      tags: { name: 'crm_customers' },
    }),
  )
}

export function todoFlow(data) {
  ok(
    http.get(`${BASE}/workflow/tasks/todo?page=1&size=20`, {
      headers: jsonHeaders(data.token),
      tags: { name: 'workflow_todo' },
    }),
  )
}

export function reportFlow(data) {
  ok(
    http.post(`${BASE}/report/datasets/${data.datasetId}/test-run`, JSON.stringify({ params: {} }), {
      headers: jsonHeaders(data.token),
      tags: { name: 'report_query' },
    }),
  )
}

export function billsFlow(data) {
  ok(
    http.get(`${BASE}/billing/bills?page=1&size=20`, {
      headers: jsonHeaders(data.token),
      tags: { name: 'billing_bills' },
    }),
  )
}
