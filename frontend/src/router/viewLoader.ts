import { defineAsyncComponent, type Component } from 'vue'
import RoutePlaceholder from '../views/placeholder/index.vue'

/**
 * Every view under src/views is discoverable lazily. Backend menus reference a
 * view by `componentPath` such as `dashboard/index` or `system/user/index`.
 * A path without a corresponding file resolves to undefined so the caller can
 * fall back to RoutePlaceholder (Stage 6 will add the real views).
 */
const viewModules = import.meta.glob([
  '../views/**/*.vue',
  '!../views/login/**',
  '!../views/error/**',
  '!../views/placeholder/**',
])

export function resolveView(componentPath: string | null | undefined): Component | undefined {
  const normalized = (componentPath ?? '')
    .trim()
    .replace(/^\/+/, '')
    .replace(/\.vue$/, '')
  if (!normalized || normalized.includes('..')) return undefined
  const loader = viewModules[`../views/${normalized}.vue`]
  if (!loader) return undefined
  return defineAsyncComponent(loader as () => Promise<{ default: Component }>)
}

export { RoutePlaceholder }
