<script setup lang="ts">
import { computed, watchEffect } from 'vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import en from 'element-plus/es/locale/lang/en'
import { useI18n } from './i18n'
import { useAppStore } from './stores/app'
import { applyTheme } from './utils/theme'

const app = useAppStore()
const { locale } = useI18n()

watchEffect(() => {
  applyTheme(app.dark, app.primaryColor)
})

const elementLocale = computed(() => (locale.value === 'en-US' ? en : zhCn))
</script>

<template>
  <el-config-provider :locale="elementLocale">
    <router-view />
  </el-config-provider>
</template>
