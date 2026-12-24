import type { App } from 'vue'
import { startWebVitals, type WebVitalMetric } from './webVitals'

export const monitoring = {
  sentryEnabled: false,
}

/**
 * Stage 13/14 frontend observability:
 * - Sentry Vue is enabled only when VITE_SENTRY_DSN is set (empty DSN = fully disabled). The
 *   SDK is loaded lazily (dynamic import) so the ~160KB vendor bundle is never fetched when
 *   Sentry is not configured.
 * - Web Vitals are dispatched as an `ep:web-vital` window event, beaconed to
 *   VITE_WEB_VITALS_ENDPOINT when configured, and forwarded to Sentry as structured messages.
 */
export function initMonitoring(app: App): boolean {
  const dsn = String(import.meta.env.VITE_SENTRY_DSN ?? '').trim()
  if (dsn) {
    void import('@sentry/vue').then((Sentry) => {
      Sentry.init({
        app,
        dsn,
        environment: String(import.meta.env.VITE_SENTRY_ENVIRONMENT ?? import.meta.env.MODE),
        release: String(import.meta.env.VITE_SENTRY_RELEASE ?? ''),
        integrations: [Sentry.browserTracingIntegration()],
        tracesSampleRate: Number(import.meta.env.VITE_SENTRY_TRACES_SAMPLE_RATE ?? 0.1),
      })
      monitoring.sentryEnabled = true
    })
  }

  startWebVitals((metric) => {
    window.dispatchEvent(new CustomEvent<WebVitalMetric>('ep:web-vital', { detail: metric }))
    const endpoint = String(import.meta.env.VITE_WEB_VITALS_ENDPOINT ?? '').trim()
    if (endpoint && typeof navigator.sendBeacon === 'function') {
      navigator.sendBeacon(endpoint, JSON.stringify(metric))
    }
    if (monitoring.sentryEnabled) {
      void import('@sentry/vue').then((Sentry) => {
        Sentry.captureMessage(`web-vital:${metric.name}`, {
          level: metric.rating === 'poor' ? 'warning' : 'info',
          tags: { web_vital: metric.name, rating: metric.rating },
          extra: { value: metric.value, id: metric.id },
        })
      })
    }
  })
  return Boolean(dsn)
}
