import * as ElementPlusIcons from '@element-plus/icons-vue'
import type { Component } from 'vue'

const registry = ElementPlusIcons as unknown as Record<string, Component>

/**
 * Backend menu.icon is an Element Plus icon name (e.g. "Odometer", "Setting").
 * Unknown names fall back to a generic Menu icon; empty icon yields undefined.
 */
export function resolveMenuIcon(name: string | null | undefined): Component | undefined {
  const key = (name ?? '').trim()
  if (!key) return undefined
  if (registry[key]) return registry[key]
  const pascal = key
    .replace(/^ep[-_]/i, '')
    .split(/[-_\s]+/)
    .filter(Boolean)
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join('')
  return registry[pascal] ?? registry.Menu
}
