<script setup lang="ts">
import ErrorShell from './ErrorShell.vue'

defineOptions({ name: 'NotFoundView' })
</script>

<template>
  <ErrorShell code="404" title-key="error.404.name" description-key="error.404.desc" />
</template>
