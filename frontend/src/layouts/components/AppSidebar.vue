<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { t } from '../../i18n'
import { useAppStore } from '../../stores/app'
import { useAuthStore } from '../../stores/auth'
import type { MenuNode } from '../../types/auth'
import SidebarMenuItem from './SidebarMenuItem.vue'

const app = useAppStore()
const auth = useAuthStore()
const route = useRoute()

const topMenus = computed<MenuNode[]>(() =>
  (auth.menus ?? []).filter((node) => node.menuType !== 'F' && node.visible !== 0),
)
</script>

<template>
  <aside class="app-sidebar" :class="{ 'is-collapsed': app.sidebarCollapsed }">
    <router-link class="sidebar-brand" to="/" :title="t('app.name')">
      <span class="brand-mark">E</span>
      <span v-show="!app.sidebarCollapsed" class="brand-text">{{ t('app.name') }}</span>
    </router-link>

    <el-scrollbar class="sidebar-scroll">
      <el-menu
        v-if="topMenus.length"
        :default-active="route.path"
        :collapse="app.sidebarCollapsed"
        :collapse-transition="false"
        router
        class="sidebar-menu"
        data-testid="sidebar-menu"
      >
        <SidebarMenuItem v-for="node in topMenus" :key="node.id" :node="node" />
      </el-menu>
      <p v-else class="sidebar-empty">{{ t('layout.noMenus') }}</p>
    </el-scrollbar>

    <div v-show="!app.sidebarCollapsed" class="sidebar-foot">
      <span>{{ t('app.tagline') }}</span>
    </div>
  </aside>
</template>

<style scoped>
.app-sidebar {
  position: sticky;
  top: 0;
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  width: 232px;
  height: 100vh;
  border-right: 1px solid var(--app-border, #e5e9f1);
  background: var(--app-sidebar, #fff);
  transition: width 0.2s ease;
}

.app-sidebar.is-collapsed {
  width: 64px;
}

.sidebar-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 56px;
  padding: 0 16px;
  overflow: hidden;
  border-bottom: 1px solid var(--app-border, #eef1f6);
  white-space: nowrap;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  color: #fff;
  font-size: 15px;
  font-weight: 750;
  background: linear-gradient(135deg, var(--el-color-primary), #0f172a);
  box-shadow: 0 6px 14px rgba(37, 99, 235, 0.22);
}

.brand-text {
  color: var(--app-text, #0f172a);
  font-size: 14px;
  font-weight: 650;
  letter-spacing: 0.01em;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-scroll {
  flex: 1;
  min-height: 0;
}

.sidebar-menu {
  border-right: none;
  background: transparent;
}

.sidebar-menu :deep(.el-menu-item),
.sidebar-menu :deep(.el-sub-menu__title) {
  height: 44px;
  margin: 2px 8px;
  border-radius: 9px;
  line-height: 44px;
}

.sidebar-menu :deep(.el-menu-item.is-active) {
  color: var(--el-color-primary);
  font-weight: 600;
  background: var(--el-color-primary-light-9);
}

.sidebar-menu :deep(.el-menu--inline .el-menu-item) {
  min-width: 0;
}

.sidebar-empty {
  margin: 18px 16px;
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
  line-height: 1.6;
}

.sidebar-foot {
  padding: 12px 16px;
  border-top: 1px solid var(--app-border, #eef1f6);
  color: var(--app-text-muted, #94a3b8);
  font-size: 11px;
  white-space: nowrap;
  overflow: hidden;
}
</style>
