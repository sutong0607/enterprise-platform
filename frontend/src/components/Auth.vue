<script setup lang="ts">
import { computed } from 'vue'
import { useAuthStore } from '../stores/auth'

defineOptions({ name: 'Auth' })

const props = defineProps<{ perm: string | string[] }>()
const auth = useAuthStore()

const allowed = computed(() => {
  const codes = Array.isArray(props.perm) ? props.perm : [props.perm]
  return codes.some((code) => auth.hasPerm(code))
})
</script>

<template>
  <slot v-if="allowed" />
  <slot v-else name="no-perm" />
</template>
