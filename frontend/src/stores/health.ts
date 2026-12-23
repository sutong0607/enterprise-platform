import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { fetchHealth, getHealthErrorMessage, type HealthResponse } from '../api/health'

export type HealthRequestState = 'idle' | 'loading' | 'success' | 'error'

export const useHealthStore = defineStore('health', () => {
  const state = ref<HealthRequestState>('idle')
  const data = ref<HealthResponse | null>(null)
  const error = ref<string | null>(null)
  const checkedAt = ref<Date | null>(null)
  const isUp = computed(() => data.value?.status === 'UP')

  let requestSequence = 0

  async function check(): Promise<void> {
    const sequence = ++requestSequence
    state.value = 'loading'
    error.value = null
    try {
      const result = await fetchHealth()
      if (sequence !== requestSequence) return
      data.value = result
      checkedAt.value = new Date()
      state.value = 'success'
    } catch (cause) {
      if (sequence !== requestSequence) return
      data.value = null
      error.value = getHealthErrorMessage(cause)
      checkedAt.value = new Date()
      state.value = 'error'
    }
  }

  return { state, data, error, checkedAt, isUp, check }
})
