<script setup lang="ts">
import ErrorShell from './ErrorShell.vue'

defineOptions({ name: 'ForbiddenView' })
</script>

<template>
  <ErrorShell code="403" title-key="error.403.name" description-key="error.403.desc" />
</template>
