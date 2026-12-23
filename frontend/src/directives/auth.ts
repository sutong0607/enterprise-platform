import type { Directive } from 'vue'
import { useAuthStore } from '../stores/auth'

const originalDisplay = new WeakMap<HTMLElement, string>()

function requiredCodes(value: unknown): string[] {
  if (typeof value === 'string') return value ? [value] : []
  if (Array.isArray(value)) {
    return value.filter((code): code is string => typeof code === 'string' && code.length > 0)
  }
  return []
}

function applyAuth(el: HTMLElement, value: unknown): void {
  const auth = useAuthStore()
  const codes = requiredCodes(value)
  // Array values are any-of; an empty/missing value hides the element.
  const allowed = codes.length > 0 && codes.some((code) => auth.hasPerm(code))
  if (allowed) {
    const display = originalDisplay.get(el)
    if (display !== undefined) el.style.display = display
    el.removeAttribute('data-auth-hidden')
    return
  }
  if (!originalDisplay.has(el)) originalDisplay.set(el, el.style.display)
  el.style.display = 'none'
  el.setAttribute('data-auth-hidden', 'true')
}

/**
 * v-auth="'system:user:create'" or v-auth="['system:user:update', ...]".
 * Hides the element (display:none) when the current user lacks every permission.
 */
export const vAuth: Directive<HTMLElement, string | string[]> = {
  mounted(el, binding) {
    applyAuth(el, binding.value)
  },
  updated(el, binding) {
    applyAuth(el, binding.value)
  },
}
