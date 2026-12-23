import { computed, readonly, ref } from 'vue'
import en from './en'
import zhCN from './zh-CN'
import { LOCALE_KEY, readString, writeString } from '../utils/storage'

export type AppLocale = 'zh-CN' | 'en-US'

const dictionaries: Record<AppLocale, Record<string, string>> = {
  'zh-CN': zhCN,
  'en-US': en,
}

function detectLocale(): AppLocale {
  const stored = readString('local', LOCALE_KEY)
  return stored === 'en-US' || stored === 'zh-CN' ? stored : 'zh-CN'
}

const locale = ref<AppLocale>(detectLocale())

/** Lightweight i18n skeleton: flat keys with `{param}` interpolation. */
export function t(key: string, params?: Record<string, string | number>): string {
  const current = dictionaries[locale.value]
  const template = current[key] ?? zhCN[key] ?? key
  if (!params) return template
  return template.replace(/\{(\w+)\}/g, (match, name: string) =>
    name in params ? String(params[name]) : match,
  )
}

export function setLocale(next: AppLocale): void {
  if (!(next in dictionaries)) return
  locale.value = next
  writeString('local', LOCALE_KEY, next)
  if (typeof document !== 'undefined') document.documentElement.lang = next
}

export function useI18n() {
  return {
    locale: readonly(locale),
    locales: computed(() => Object.keys(dictionaries) as AppLocale[]),
    t,
    setLocale,
  }
}
