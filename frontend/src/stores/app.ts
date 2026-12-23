import { ref } from 'vue'
import { defineStore } from 'pinia'
import { UI_PREFS_KEY, readJson, writeJson } from '../utils/storage'

export interface UiPrefs {
  dark: boolean
  primaryColor: string
  sidebarCollapsed: boolean
}

export const DEFAULT_PRIMARY_COLOR = '#2563eb'
export const THEME_COLOR_PRESETS = ['#2563eb', '#7c3aed', '#0f766e', '#d97706', '#be123c']

function loadPrefs(): UiPrefs {
  const stored = readJson<Partial<UiPrefs>>('local', UI_PREFS_KEY) ?? {}
  return {
    dark: typeof stored.dark === 'boolean' ? stored.dark : false,
    primaryColor:
      typeof stored.primaryColor === 'string' && /^#[0-9a-fA-F]{6}$/.test(stored.primaryColor)
        ? stored.primaryColor
        : DEFAULT_PRIMARY_COLOR,
    sidebarCollapsed:
      typeof stored.sidebarCollapsed === 'boolean' ? stored.sidebarCollapsed : false,
  }
}

/** UI-only preferences (dark mode, theme colour, sidebar). No tokens live here. */
export const useAppStore = defineStore('app', () => {
  const initial = loadPrefs()
  const dark = ref(initial.dark)
  const primaryColor = ref(initial.primaryColor)
  const sidebarCollapsed = ref(initial.sidebarCollapsed)

  function persist(): void {
    const prefs: UiPrefs = {
      dark: dark.value,
      primaryColor: primaryColor.value,
      sidebarCollapsed: sidebarCollapsed.value,
    }
    writeJson('local', UI_PREFS_KEY, prefs)
  }

  function setDark(value: boolean): void {
    dark.value = value
    persist()
  }

  function toggleDark(): void {
    dark.value = !dark.value
    persist()
  }

  function setPrimaryColor(color: string): void {
    if (/^#[0-9a-fA-F]{6}$/.test(color)) {
      primaryColor.value = color
      persist()
    }
  }

  function setSidebarCollapsed(value: boolean): void {
    sidebarCollapsed.value = value
    persist()
  }

  function toggleSidebar(): void {
    sidebarCollapsed.value = !sidebarCollapsed.value
    persist()
  }

  return {
    dark,
    primaryColor,
    sidebarCollapsed,
    setDark,
    toggleDark,
    setPrimaryColor,
    setSidebarCollapsed,
    toggleSidebar,
  }
})
