/**
 * Stage 13 Web Vitals collector (no third-party dependency).
 *
 * LCP / CLS / INP / TTFB are measured with PerformanceObserver, rated with the Core Web
 * Vitals thresholds, reported once on page hide, and forwarded by monitoring.ts to Sentry
 * and/or the optional VITE_WEB_VITALS_ENDPOINT beacon.
 */
export type WebVitalName = 'LCP' | 'CLS' | 'INP' | 'TTFB'
export type WebVitalRating = 'good' | 'needs-improvement' | 'poor'

export interface WebVitalMetric {
  name: WebVitalName
  value: number
  rating: WebVitalRating
  id: string
}

export interface WebVitalEntry {
  entryType?: string
  name?: string
  value?: number
  duration?: number
  id?: string
  hadRecentInput?: boolean
  interactionId?: number
  startTime?: number
  renderTime?: number
  loadTime?: number
  responseStart?: number
  requestStart?: number
}

const THRESHOLDS: Record<WebVitalName, [number, number]> = {
  LCP: [2500, 4000],
  CLS: [0.1, 0.25],
  INP: [200, 500],
  TTFB: [800, 1800],
}

export function rateWebVital(name: WebVitalName, value: number): WebVitalRating {
  const [good, poor] = THRESHOLDS[name]
  if (value <= good) return 'good'
  if (value <= poor) return 'needs-improvement'
  return 'poor'
}

/** Fold raw performance entries into the latest LCP / CLS / INP values. */
export function createWebVitalCollector() {
  let lcp = 0
  let lcpId = ''
  let cls = 0
  let clsId = ''
  let inp = 0
  let inpId = ''

  function observe(entry: WebVitalEntry): void {
    switch (entry.entryType) {
      case 'largest-contentful-paint': {
        const value = entry.startTime ?? entry.renderTime ?? entry.loadTime ?? 0
        if (value > lcp) {
          lcp = value
          lcpId = entry.id ?? ''
        }
        break
      }
      case 'layout-shift': {
        if (!entry.hadRecentInput && (entry.value ?? 0) > 0) {
          cls += entry.value ?? 0
          clsId = entry.id ?? ''
        }
        break
      }
      case 'event':
      case 'first-input': {
        const value = entry.duration ?? 0
        if (value > inp && (entry.entryType === 'first-input' || entry.interactionId)) {
          inp = value
          inpId = entry.id ?? ''
        }
        break
      }
      default:
        break
    }
  }

  function metrics(navigation?: WebVitalEntry): WebVitalMetric[] {
    const out: WebVitalMetric[] = []
    if (lcp > 0)
      out.push({ name: 'LCP', value: Math.round(lcp), rating: rateWebVital('LCP', lcp), id: lcpId })
    if (cls >= 0 && cls > 0) {
      out.push({
        name: 'CLS',
        value: Number(cls.toFixed(4)),
        rating: rateWebVital('CLS', cls),
        id: clsId,
      })
    }
    if (inp > 0)
      out.push({ name: 'INP', value: Math.round(inp), rating: rateWebVital('INP', inp), id: inpId })
    if (navigation && navigation.responseStart && navigation.responseStart > 0) {
      const ttfb = Math.max(0, navigation.responseStart - (navigation.requestStart ?? 0))
      out.push({
        name: 'TTFB',
        value: Math.round(ttfb),
        rating: rateWebVital('TTFB', ttfb),
        id: 'ttfb',
      })
    }
    return out
  }

  return { observe, metrics }
}

/**
 * Start observing Web Vitals. Returns a cleanup function. Safe in environments without
 * PerformanceObserver (server/old browsers): only TTFB is attempted, from Navigation Timing.
 */
export function startWebVitals(report: (metric: WebVitalMetric) => void): () => void {
  const collector = createWebVitalCollector()
  const observers: PerformanceObserver[] = []
  let flushed = false

  const observeType = (type: string): void => {
    if (typeof PerformanceObserver === 'undefined') return
    try {
      const observer = new PerformanceObserver((list) => {
        for (const entry of list.getEntries()) {
          collector.observe(entry as unknown as WebVitalEntry)
        }
      })
      observer.observe({ type, buffered: true } as PerformanceObserverInit)
      observers.push(observer)
    } catch {
      // entry type not supported by this browser: skip it
    }
  }
  for (const type of ['largest-contentful-paint', 'layout-shift', 'event', 'first-input']) {
    observeType(type)
  }

  const navigation = (): WebVitalEntry | undefined => {
    if (typeof performance === 'undefined' || typeof performance.getEntriesByType !== 'function') {
      return undefined
    }
    const [entry] = performance.getEntriesByType('navigation') as unknown as WebVitalEntry[]
    return entry
  }

  const pending = (): WebVitalMetric[] => collector.metrics(navigation())
  let reportedTtfb = false
  const reportTtfb = (): void => {
    if (reportedTtfb) return
    reportedTtfb = true
    const nav = navigation()
    if (!nav) return
    for (const metric of collector.metrics(nav)) {
      if (metric.name === 'TTFB') report(metric)
    }
  }

  const flush = (): void => {
    if (flushed) return
    flushed = true
    reportTtfb()
    for (const metric of pending()) {
      if (metric.name !== 'TTFB') report(metric)
    }
    for (const observer of observers) observer.disconnect()
  }

  const onVisibility = (): void => {
    if (document.visibilityState === 'hidden') flush()
  }
  document.addEventListener('visibilitychange', onVisibility)
  window.addEventListener('pagehide', flush)
  reportTtfb()

  return () => {
    document.removeEventListener('visibilitychange', onVisibility)
    window.removeEventListener('pagehide', flush)
    for (const observer of observers) observer.disconnect()
  }
}
