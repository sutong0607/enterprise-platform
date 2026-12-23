<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import Auth from '../../components/Auth.vue'
import { t } from '../../i18n'

defineOptions({ name: 'RoutePlaceholder' })

const route = useRoute()

const title = computed(() => route.meta.title ?? t('placeholder.title'))
const buttons = computed(() => route.meta.buttons ?? [])
const pagePermissionCodes = computed(() => {
  const codes = [route.meta.perms, ...buttons.value.map((button) => button.perms)]
  return Array.from(new Set(codes.filter((code): code is string => typeof code === 'string')))
})
const breadcrumb = computed(() => route.meta.breadcrumb ?? [])
</script>

<template>
  <div class="placeholder-page">
    <header class="page-heading">
      <div>
        <el-breadcrumb v-if="breadcrumb.length" separator="/" class="page-breadcrumb">
          <el-breadcrumb-item v-for="name in breadcrumb" :key="name">{{ name }}</el-breadcrumb-item>
        </el-breadcrumb>
        <h1>{{ title }}</h1>
        <p>{{ t('placeholder.desc') }}</p>
      </div>
      <el-tag type="info" effect="plain" round>{{ t('placeholder.title') }}</el-tag>
    </header>

    <el-card class="placeholder-card" shadow="never">
      <template #header>
        <div class="card-heading">
          <span class="card-title">{{ t('placeholder.buttons') }}</span>
          <span class="card-hint">{{ t('placeholder.buttonsHint') }}</span>
        </div>
      </template>

      <div v-if="buttons.length" class="action-row" data-testid="page-actions">
        <el-button
          v-for="button in buttons"
          :key="`${button.title}:${button.perms}`"
          v-auth="button.perms"
          type="primary"
          plain
          :data-perm="button.perms"
        >
          {{ button.title }}
        </el-button>
      </div>
      <el-alert
        v-else
        type="info"
        show-icon
        :closable="false"
        :title="t('placeholder.noButtons')"
        data-testid="no-actions"
      />

      <div class="granted">
        <span class="granted-label">{{ t('placeholder.currentPerms') }}</span>
        <div v-if="pagePermissionCodes.length" class="granted-tags">
          <Auth v-for="code in pagePermissionCodes" :key="code" :perm="code">
            <el-tag type="success" effect="light" size="small">{{ code }}</el-tag>
          </Auth>
        </div>
        <span v-else class="granted-empty">{{ t('placeholder.emptyPerms') }}</span>
      </div>
    </el-card>

    <el-card class="placeholder-card" shadow="never">
      <template #header>
        <span class="card-title">{{ t('placeholder.route') }}</span>
      </template>
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item :label="t('placeholder.route')">{{
          route.path
        }}</el-descriptions-item>
        <el-descriptions-item :label="t('placeholder.component')">
          {{ route.meta.componentPath || '—' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('placeholder.menuId')">
          {{ route.meta.menuId || '—' }}
        </el-descriptions-item>
        <el-descriptions-item :label="t('placeholder.permCode')">
          {{ route.meta.perms || '—' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-card>
  </div>
</template>

<style scoped>
.placeholder-page {
  display: grid;
  gap: 18px;
}

.page-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.page-breadcrumb {
  margin-bottom: 10px;
}

.page-heading h1 {
  margin: 0;
  color: var(--app-text, #0f172a);
  font-size: 24px;
  letter-spacing: -0.02em;
}

.page-heading p {
  margin: 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.placeholder-card {
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.placeholder-card :deep(.el-card__header) {
  padding: 14px 18px;
}

.placeholder-card :deep(.el-card__body) {
  padding: 18px;
}

.card-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 10px;
}

.card-title {
  color: var(--app-text, #0f172a);
  font-size: 14px;
  font-weight: 650;
}

.card-hint {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.action-row {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.granted {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed var(--app-border, #e2e8f0);
}

.granted-label {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.granted-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.granted-empty {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}
</style>
