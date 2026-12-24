import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getDictOptions } from '../api/system'
import type { DictDataView } from '../types/system'

/**
 * Dictionary options cache. Every option comes from GET /system/dicts/options/{dictType};
 * components never hard-code enum labels/values.
 */
export const useDictStore = defineStore('dict', () => {
  const options = ref<Record<string, DictDataView[]>>({})
  const loading = ref<Record<string, boolean>>({})
  const failures = ref<Record<string, string | null>>({})
  const inflight = new Map<string, Promise<DictDataView[]>>()

  function optionsFor(dictType: string): DictDataView[] {
    return options.value[dictType] ?? []
  }

  function isLoading(dictType: string): boolean {
    return loading.value[dictType] === true
  }

  function errorFor(dictType: string): string | null {
    return failures.value[dictType] ?? null
  }

  async function load(dictType: string, force = false): Promise<DictDataView[]> {
    const type = dictType.trim()
    if (!type) return []
    if (!force && options.value[type]) return options.value[type]
    const pending = inflight.get(type)
    if (pending) return pending

    loading.value = { ...loading.value, [type]: true }
    failures.value = { ...failures.value, [type]: null }
    const task = getDictOptions(type)
      .then((data) => {
        options.value = { ...options.value, [type]: data }
        failures.value = { ...failures.value, [type]: null }
        return data
      })
      .catch((cause: unknown) => {
        failures.value = {
          ...failures.value,
          [type]: cause instanceof Error ? cause.message : '字典加载失败',
        }
        return [] as DictDataView[]
      })
      .finally(() => {
        inflight.delete(type)
        loading.value = { ...loading.value, [type]: false }
      })
    inflight.set(type, task)
    return task
  }

  function invalidate(dictType?: string): void {
    if (!dictType) {
      options.value = {}
      failures.value = {}
      return
    }
    const nextOptions = { ...options.value }
    delete nextOptions[dictType]
    options.value = nextOptions
    const nextFailures = { ...failures.value }
    delete nextFailures[dictType]
    failures.value = nextFailures
  }

  return { options, loading, failures, optionsFor, isLoading, errorFor, load, invalidate }
})
