<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import type { TabPaneName, TabsPaneContext } from 'element-plus'
import { useTabsStore } from '../../stores/tabs'

const route = useRoute()
const router = useRouter()
const tabs = useTabsStore()

function onTabClick(pane: TabsPaneContext): void {
  const path = pane.paneName
  if (typeof path === 'string' && path !== route.path) void router.push(path)
}

function onTabRemove(name: TabPaneName): void {
  const next = tabs.close(String(name))
  if (next) void router.push(next)
  else if (tabs.tabs.length === 0) void router.push('/')
}
</script>

<template>
  <div v-if="tabs.tabs.length" class="app-tabs" data-testid="app-tabs">
    <el-tabs
      :model-value="route.path"
      type="card"
      class="tabs-bar"
      @tab-click="onTabClick"
      @tab-remove="onTabRemove"
    >
      <el-tab-pane
        v-for="tab in tabs.tabs"
        :key="tab.path"
        :name="tab.path"
        :label="tab.title"
        :closable="tabs.tabs.length > 1"
      />
    </el-tabs>
  </div>
</template>

<style scoped>
.app-tabs {
  flex-shrink: 0;
  padding: 8px 16px 0;
  border-bottom: 1px solid var(--app-border, #e5e9f1);
  background: var(--app-card, #fff);
}

.tabs-bar :deep(.el-tabs__header) {
  margin: 0;
  border-bottom: none;
}

.tabs-bar :deep(.el-tabs__nav) {
  border: none;
}

.tabs-bar :deep(.el-tabs__item) {
  height: 32px;
  margin-right: 6px;
  padding: 0 14px !important;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 8px 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  line-height: 32px;
  background: transparent;
}

.tabs-bar :deep(.el-tabs__item.is-active) {
  border-bottom-color: var(--app-card, #fff);
  color: var(--el-color-primary);
  font-weight: 600;
  background: var(--el-color-primary-light-9);
}

.tabs-bar :deep(.el-tabs__content) {
  display: none;
}
</style>
