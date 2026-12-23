<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { t } from '../../i18n'

defineOptions({ name: 'ErrorShell' })

const props = defineProps<{
  code: string
  titleKey: string
  descriptionKey: string
  retry?: boolean
}>()

const router = useRouter()
const title = computed(() => t(props.titleKey))
const description = computed(() => t(props.descriptionKey))

function goHome(): void {
  void router.replace('/')
}

function reloadPage(): void {
  window.location.reload()
}
</script>

<template>
  <div class="error-page">
    <div class="error-panel">
      <div class="error-code" aria-hidden="true">{{ code }}</div>
      <h1>{{ title }}</h1>
      <p>{{ description }}</p>
      <div class="error-actions">
        <el-button type="primary" size="large" @click="goHome">
          {{ t('common.backHome') }}
        </el-button>
        <el-button v-if="retry" size="large" @click="reloadPage">{{
          t('error.500.action')
        }}</el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.error-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 32px 20px;
  background:
    radial-gradient(circle at 15% 12%, rgba(37, 99, 235, 0.12), transparent 26rem),
    radial-gradient(circle at 88% 4%, rgba(14, 165, 233, 0.1), transparent 22rem),
    var(--app-bg, #f5f7fb);
}

.error-panel {
  width: 100%;
  max-width: 560px;
  padding: 40px 36px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 22px;
  text-align: center;
  background: var(--app-card, #fff);
  box-shadow: 0 24px 60px rgba(15, 23, 42, 0.08);
}

.error-code {
  color: var(--el-color-primary);
  font-size: clamp(72px, 16vw, 128px);
  font-weight: 800;
  line-height: 1;
  letter-spacing: -0.06em;
  opacity: 0.9;
}

.error-panel h1 {
  margin: 18px 0 10px;
  color: var(--app-text, #0f172a);
  font-size: 24px;
}

.error-panel p {
  margin: 0 auto 26px;
  max-width: 420px;
  color: var(--app-text-muted, #64748b);
  font-size: 14px;
  line-height: 1.8;
}

.error-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
}
</style>
