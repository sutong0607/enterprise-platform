import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  createWebVitalCollector,
  rateWebVital,
  startWebVitals,
  type WebVitalMetric,
} from '../webVitals'
import { initMonitoring, monitoring } from '../monitoring'

describe('web vitals rating and collection', () => {
  it('rates metrics against the Core Web Vitals thresholds', () => {
    expect(rateWebVital('LCP', 2000)).toBe('good')
    expect(rateWebVital('LCP', 2500)).toBe('good')
    expect(rateWebVital('LCP', 3000)).toBe('needs-improvement')
    expect(rateWebVital('LCP', 4001)).toBe('poor')
    expect(rateWebVital('CLS', 0.05)).toBe('good')
    expect(rateWebVital('CLS', 0.2)).toBe('needs-improvement')
    expect(rateWebVital('CLS', 0.3)).toBe('poor')
    expect(rateWebVital('INP', 150)).toBe('good')
    expect(rateWebVital('INP', 600)).toBe('poor')
    expect(rateWebVital('TTFB', 900)).toBe('needs-improvement')
  })

  it('folds LCP / CLS / INP entries and ignores noise', () => {
    const collector = createWebVitalCollector()
    collector.observe({ entryType: 'largest-contentful-paint', startTime: 1200, id: 'p1' })
    collector.observe({ entryType: 'largest-contentful-paint', startTime: 800, id: 'p2' })
    collector.observe({ entryType: 'layout-shift', value: 0.12, hadRecentInput: false, id: 's1' })
    collector.observe({ entryType: 'layout-shift', value: 0.3, hadRecentInput: true, id: 's2' })
    collector.observe({ entryType: 'layout-shift', value: 0.03, id: 's3' })
    collector.observe({ entryType: 'event', duration: 240, interactionId: 1, id: 'e1' })
    collector.observe({ entryType: 'event', duration: 900, id: 'e2' })
    collector.observe({ entryType: 'first-input', duration: 180, id: 'f1' })
    collector.observe({ entryType: 'paint', name: 'first-contentful-paint', startTime: 500 })

    const metrics = collector.metrics({ responseStart: 1000, requestStart: 200 })
    expect(metrics.map((metric) => metric.name)).toEqual(['LCP', 'CLS', 'INP', 'TTFB'])
    expect(metrics[0]).toMatchObject({ value: 1200, rating: 'good', id: 'p1' })
    expect(metrics[1].value).toBeCloseTo(0.15, 4)
    expect(metrics[1].rating).toBe('needs-improvement')
    expect(metrics[2]).toMatchObject({ value: 240, rating: 'needs-improvement' })
    expect(metrics[3]).toMatchObject({ value: 800, rating: 'good' })
    expect(collector.metrics().map((metric) => metric.name)).toEqual(['LCP', 'CLS', 'INP'])
  })

  it('observes performance entries and flushes once via pagehide', () => {
    class FakeObserver {
      static callbacks: Record<string, (list: { getEntries: () => unknown[] }) => void> = {}
      static disconnected = 0
      constructor(callback: (list: { getEntries: () => unknown[] }) => void) {
        this.callback = callback
      }
      callback: (list: { getEntries: () => unknown[] }) => void
      observe(options: { type: string }): void {
        FakeObserver.callbacks[options.type] = this.callback
      }
      disconnect(): void {
        FakeObserver.disconnected += 1
      }
    }
    vi.stubGlobal('PerformanceObserver', FakeObserver)
    const getEntries = vi
      .spyOn(performance, 'getEntriesByType')
      .mockReturnValue([
        { responseStart: 700, requestStart: 100 },
      ] as unknown as PerformanceEntryList)

    const reported: WebVitalMetric[] = []
    const cleanup = startWebVitals((metric) => reported.push(metric))
    expect(reported.map((metric) => metric.name)).toEqual(['TTFB'])
    FakeObserver.callbacks['largest-contentful-paint']({
      getEntries: () => [{ entryType: 'largest-contentful-paint', startTime: 2700, id: 'l' }],
    })
    FakeObserver.callbacks['layout-shift']({
      getEntries: () => [{ entryType: 'layout-shift', value: 0.2, id: 'c' }],
    })
    window.dispatchEvent(new Event('pagehide'))
    window.dispatchEvent(new Event('pagehide'))
    expect(reported.map((metric) => metric.name)).toEqual(['TTFB', 'LCP', 'CLS'])
    expect(reported[0]).toMatchObject({ value: 600, rating: 'good' })
    expect(reported[1]).toMatchObject({ value: 2700, rating: 'needs-improvement' })
    expect(FakeObserver.disconnected).toBe(4)
    cleanup()
    getEntries.mockRestore()
    vi.unstubAllGlobals()
  })

  it('disables Sentry and web vitals when no DSN is configured', () => {
    const app = { mount: () => undefined } as never
    expect(initMonitoring(app)).toBe(false)
    expect(monitoring.sentryEnabled).toBe(false)
  })
})

afterEach(() => {
  vi.restoreAllMocks()
})
