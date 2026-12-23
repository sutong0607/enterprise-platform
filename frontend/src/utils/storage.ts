/**
 * Centralised storage keys.
 *
 * - Refresh token and tabs: sessionStorage only (cleared when the tab closes).
 * - UI preferences (dark mode, theme colour, locale): localStorage (no secrets).
 * - Access token: NEVER written to any web storage; it lives in the Pinia store.
 */
export const REFRESH_TOKEN_KEY = 'ep.auth.refreshToken'
export const TABS_KEY = 'ep.ui.tabs'
export const UI_PREFS_KEY = 'ep.ui.prefs'
export const LOCALE_KEY = 'ep.ui.locale'

function getStorage(kind: 'session' | 'local'): Storage | null {
  try {
    return kind === 'session' ? window.sessionStorage : window.localStorage
  } catch {
    return null
  }
}

export function readString(kind: 'session' | 'local', key: string): string | null {
  try {
    return getStorage(kind)?.getItem(key) ?? null
  } catch {
    return null
  }
}

export function writeString(kind: 'session' | 'local', key: string, value: string): void {
  try {
    getStorage(kind)?.setItem(key, value)
  } catch {
    // Storage can be unavailable (private mode / quota); degrade to in-memory state.
  }
}

export function removeKey(kind: 'session' | 'local', key: string): void {
  try {
    getStorage(kind)?.removeItem(key)
  } catch {
    // ignore
  }
}

export function readJson<T>(kind: 'session' | 'local', key: string): T | null {
  const raw = readString(kind, key)
  if (!raw) return null
  try {
    return JSON.parse(raw) as T
  } catch {
    return null
  }
}

export function writeJson(kind: 'session' | 'local', key: string, value: unknown): void {
  try {
    writeString(kind, key, JSON.stringify(value))
  } catch {
    // ignore
  }
}
