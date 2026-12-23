<script setup lang="ts">
import ErrorShell from './ErrorShell.vue'

defineOptions({ name: 'ServerErrorView' })
</script>

<template>
  <ErrorShell
    code="500"
    title-key="error.500.name"
    description-key="error.500.desc"
    :retry="true"
  />
</template>
