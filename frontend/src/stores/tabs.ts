import { ref } from 'vue'
import { defineStore } from 'pinia'
import { TABS_KEY, readJson, removeKey, writeJson } from '../utils/storage'

export interface TabItem {
  path: string
  title: string
}

function loadTabs(): TabItem[] {
  const stored = readJson<unknown>('session', TABS_KEY)
  if (!Array.isArray(stored)) return []
  return stored.filter(
    (item): item is TabItem =>
      typeof item === 'object' &&
      item !== null &&
      typeof (item as TabItem).path === 'string' &&
      typeof (item as TabItem).title === 'string',
  )
}

/**
 * Multi-tab bar state. Tabs are persisted in sessionStorage only (not tokens) so
 * an F5 keeps the open tabs while dynamic routes are rebuilt by the router guard.
 */
export const useTabsStore = defineStore('tabs', () => {
  const tabs = ref<TabItem[]>(loadTabs())
  const activePath = ref('')

  function persist(): void {
    if (tabs.value.length === 0) removeKey('session', TABS_KEY)
    else writeJson('session', TABS_KEY, tabs.value)
  }

  function visit(path: string, title: string): void {
    if (!path || !title) return
    const existing = tabs.value.find((tab) => tab.path === path)
    if (existing) {
      if (existing.title !== title) existing.title = title
    } else {
      tabs.value.push({ path, title })
    }
    activePath.value = path
    persist()
  }

  function setActive(path: string): void {
    activePath.value = path
  }

  /** Remove a tab; returns the path to navigate to when the active tab was closed. */
  function close(path: string): string | null {
    const index = tabs.value.findIndex((tab) => tab.path === path)
    if (index === -1) return null
    const wasActive = activePath.value === path
    tabs.value.splice(index, 1)
    persist()
    if (!wasActive) return null
    const next = tabs.value[index] ?? tabs.value[index - 1] ?? null
    activePath.value = next?.path ?? ''
    return next?.path ?? null
  }

  function prune(isValid: (path: string) => boolean): void {
    tabs.value = tabs.value.filter((tab) => isValid(tab.path))
    if (activePath.value && !tabs.value.some((tab) => tab.path === activePath.value)) {
      activePath.value = ''
    }
    persist()
  }

  function reset(): void {
    tabs.value = []
    activePath.value = ''
    removeKey('session', TABS_KEY)
  }

  return { tabs, activePath, visit, setActive, close, prune, reset }
})
