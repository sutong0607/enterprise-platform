import type { Money } from '../types/billing'

/** Display-only money formatting. All billing arithmetic happens on the server in BigDecimal. */
export function formatMoney(value: Money | null | undefined, digits = 4): string {
  if (value === null || value === undefined || value === '') return '—'
  const numeric = Number(value)
  return Number.isFinite(numeric) ? numeric.toFixed(digits) : String(value)
}
