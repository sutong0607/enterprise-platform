/**
 * Stage 14 lab Web Vitals measurement (Lighthouse has no lab INP).
 * Loads the PRODUCTION build (vite preview, /api proxied to the real backend), logs in via the
 * real captcha form, performs real UI interactions (sidebar navigation, toggles) and reads
 * PerformanceObserver data (LCP, CLS, TTFB, event timing / INP).
 *
 * Env: E2E_WEB_URL (default http://127.0.0.1:4173), E2E_REDIS_HOST/PORT/PASSWORD, E2E_OUT.
 */
import { chromium } from '@playwright/test'
import Redis from 'ioredis'
import fs from 'node:fs'

const WEB = (process.env.E2E_WEB_URL ?? 'http://127.0.0.1:4173').replace(/\/$/, '')
const OUT = process.env.E2E_OUT ?? '../docs/evidence/stage14/web-vitals-lab.json'
const redis = new Redis({
  host: process.env.E2E_REDIS_HOST ?? '127.0.0.1',
  port: Number(process.env.E2E_REDIS_PORT ?? 6379),
  password: process.env.E2E_REDIS_PASSWORD || undefined,
  maxRetriesPerRequest: 1,
})

const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 900 } })
const page = await context.newPage()
await page.addInitScript(() => {
  window.__vitals = { lcp: 0, cls: 0, events: [], ttfb: 0, lcpId: '' }
  new PerformanceObserver((list) => {
    for (const e of list.getEntries()) {
      if (e.entryType === 'largest-contentful-paint' && e.startTime > window.__vitals.lcp) {
        window.__vitals.lcp = e.startTime
        window.__vitals.lcpId = e.id ?? ''
      }
    }
  }).observe({ type: 'largest-contentful-paint', buffered: true })
  new PerformanceObserver((list) => {
    for (const e of list.getEntries()) {
      if (!e.hadRecentInput) window.__vitals.cls += e.value ?? 0
    }
  }).observe({ type: 'layout-shift', buffered: true })
  new PerformanceObserver((list) => {
    for (const e of list.getEntries()) {
      if (e.interactionId) window.__vitals.events.push({ duration: e.duration, name: e.name })
    }
  }).observe({ type: 'event', buffered: true, durationThreshold: 16 })
  const nav = performance.getEntriesByType('navigation')[0]
  if (nav) window.__vitals.ttfb = Math.round(nav.responseStart - nav.requestStart)
})

const uuids = []
page.on('response', async (response) => {
  try {
    if (response.url().includes('/api/auth/captcha') && response.status() === 200) {
      const json = await response.json()
      if (json?.data?.uuid) uuids.push(json.data.uuid)
    }
  } catch {
    // ignore
  }
})

const t0 = Date.now()
await page.goto(`${WEB}/login`, { waitUntil: 'domcontentloaded' })
await page.locator('[data-testid=username]').fill('admin')
await page.locator('[data-testid=password]').fill('Admin@123456')
const deadline = Date.now() + 15000
while (!uuids.length && Date.now() < deadline) await page.waitForTimeout(100)
if (!uuids.length) throw new Error('no captcha uuid observed')
const code = await redis.get(`auth:captcha:${uuids[uuids.length - 1]}`)
await page.locator('[data-testid=captcha-code]').fill(code)
await page.locator('[data-testid=login-submit]').click()
await page.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 20000 })
await page.waitForSelector('.app-sidebar', { timeout: 20000 })
const loginMs = Date.now() - t0
await page.waitForTimeout(1500)
const landing = await page.evaluate(() => window.__vitals)

// Real interactions: navigate through sidebar menu items (click → Vue Router transition).
const clicked = []
const menuItems = page.locator('.el-menu-item, .el-sub-menu__title')
const count = Math.min(await menuItems.count(), 8)
for (let i = 0; i < count; i++) {
  const item = menuItems.nth(i)
  try {
    if (!(await item.isVisible())) continue
    await item.click({ timeout: 3000 })
    await page.waitForTimeout(700)
    clicked.push((await item.innerText()).trim().slice(0, 20))
  } catch {
    // item may be a submenu title with nothing to open; keep going
  }
}
// Also exercise the header (user menu / notification bell if present).
for (const sel of ['[data-testid=user-menu]', '[data-testid=notification-bell]']) {
  const loc = page.locator(sel)
  if ((await loc.count()) > 0) {
    try {
      await loc.first().click({ timeout: 2000 })
      await page.waitForTimeout(400)
      await page.keyboard.press('Escape')
      clicked.push(sel)
    } catch {
      // ignore
    }
  }
}
await page.waitForTimeout(500)
const after = await page.evaluate(() => window.__vitals)

const eventDurations = after.events.map((e) => e.duration).sort((a, b) => a - b)
const pct = (arr, p) => (arr.length ? arr[Math.min(arr.length - 1, Math.floor((p / 100) * arr.length))] : 0)
const inp = pct(eventDurations, 98)
const result = {
  stage: 'stage-14',
  kind: 'web-vitals-lab',
  generatedAt: new Date().toISOString(),
  url: `${WEB}/login → dashboard (production build via vite preview, /api proxied)`,
  viewport: '1440x900 desktop',
  lcpMs: Math.round(after.lcp),
  cls: Number(after.cls.toFixed(4)),
  ttfbMs: after.ttfb,
  inpMs: Math.round(inp),
  inpP75Ms: Math.round(pct(eventDurations, 75)),
  eventCount: eventDurations.length,
  maxEventMs: eventDurations.length ? Math.round(eventDurations[eventDurations.length - 1]) : 0,
  loginMs,
  interactions: clicked,
  rating: {
    lcp: after.lcp <= 2500 ? 'good' : after.lcp <= 4000 ? 'needs-improvement' : 'poor',
    cls: after.cls <= 0.1 ? 'good' : after.cls <= 0.25 ? 'needs-improvement' : 'poor',
    inp: inp <= 200 ? 'good' : inp <= 500 ? 'needs-improvement' : 'poor',
  },
  landingLcpMs: Math.round(landing.lcp),
  passed: after.lcp <= 2500 && after.cls <= 0.1 && inp <= 200,
}
fs.mkdirSync(new URL('..', `file://${process.cwd()}/`).pathname ? OUT.replace(/\/[^/]+$/, '') : '.', { recursive: true })
fs.writeFileSync(OUT, JSON.stringify(result, null, 2) + '\n')
console.log(JSON.stringify(result))
await browser.close()
await redis.quit()
