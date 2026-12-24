<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, Expand, Fold, Moon, Sunny, SwitchButton } from '@element-plus/icons-vue'
import { t, useI18n } from '../../i18n'
import { resetDynamicRoutes } from '../../router'
import { DEFAULT_PRIMARY_COLOR, THEME_COLOR_PRESETS, useAppStore } from '../../stores/app'
import { useAuthStore } from '../../stores/auth'
import { useTabsStore } from '../../stores/tabs'
import { useNotificationStore } from '../../stores/notifications'
import NotificationBell from '../../components/NotificationBell.vue'
import GlobalSearch from '../../components/GlobalSearch.vue'

const route = useRoute()
const router = useRouter()
const app = useAppStore()
const auth = useAuthStore()
const tabs = useTabsStore()
const notifications = useNotificationStore()

onMounted(() => {
  notifications.start()
})

onBeforeUnmount(() => {
  notifications.stop()
})
const { locale, setLocale } = useI18n()

const displayName = computed(
  () =>
    auth.user?.nickname || auth.user?.realName || auth.user?.username || t('layout.userFallback'),
)
const avatarText = computed(() => displayName.value.slice(0, 1).toUpperCase())
const breadcrumbs = computed<string[]>(() => {
  const trail = route.meta.breadcrumb
  if (Array.isArray(trail) && trail.length) return trail
  return route.meta.title ? [route.meta.title] : []
})

function onColorChange(value: string | null): void {
  if (value) app.setPrimaryColor(value || DEFAULT_PRIMARY_COLOR)
}

function onLocaleCommand(command: string | number | object): void {
  setLocale(command === 'en-US' ? 'en-US' : 'zh-CN')
}

async function onUserCommand(command: string | number | object): Promise<void> {
  if (command !== 'logout') return
  await auth.logout()
  notifications.reset()
  resetDynamicRoutes()
  tabs.reset()
  await router.replace({ path: '/login' })
}
</script>

<template>
  <header class="app-header">
    <div class="header-left">
      <el-button
        text
        circle
        class="icon-btn"
        :aria-label="app.sidebarCollapsed ? t('layout.expand') : t('layout.collapse')"
        data-testid="sidebar-toggle"
        @click="app.toggleSidebar"
      >
        <el-icon :size="18">
          <Expand v-if="app.sidebarCollapsed" />
          <Fold v-else />
        </el-icon>
      </el-button>

      <el-breadcrumb separator="/" class="header-breadcrumb">
        <el-breadcrumb-item v-for="(item, index) in breadcrumbs" :key="index">
          {{ item }}
        </el-breadcrumb-item>
      </el-breadcrumb>
    </div>

    <div class="header-right">
      <GlobalSearch />
      <NotificationBell />

      <el-dropdown @command="onLocaleCommand">
        <button
          type="button"
          class="header-chip"
          :title="t('layout.language')"
          data-testid="locale-switch"
        >
          {{ locale === 'zh-CN' ? '中文' : 'EN' }}
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="zh-CN">{{ t('layout.languageZh') }}</el-dropdown-item>
            <el-dropdown-item command="en-US">{{ t('layout.languageEn') }}</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>

      <el-tooltip :content="t('layout.darkMode')" placement="bottom">
        <el-button
          text
          circle
          class="icon-btn"
          :aria-label="t('layout.darkMode')"
          data-testid="dark-toggle"
          @click="app.toggleDark"
        >
          <el-icon :size="17">
            <Sunny v-if="app.dark" />
            <Moon v-else />
          </el-icon>
        </el-button>
      </el-tooltip>

      <el-popover placement="bottom-end" :width="214" trigger="click">
        <template #reference>
          <el-button
            text
            circle
            class="icon-btn"
            :aria-label="t('layout.themeColor')"
            data-testid="theme-color"
          >
            <span class="theme-dot" :style="{ background: app.primaryColor }"></span>
          </el-button>
        </template>
        <div class="theme-panel">
          <span class="theme-panel-label">{{ t('layout.themeColor') }}</span>
          <div class="theme-swatches">
            <button
              v-for="color in THEME_COLOR_PRESETS"
              :key="color"
              type="button"
              class="swatch"
              :class="{ 'is-active': app.primaryColor === color }"
              :style="{ background: color }"
              :aria-label="color"
              @click="app.setPrimaryColor(color)"
            ></button>
          </div>
          <el-color-picker
            :model-value="app.primaryColor"
            :predefine="THEME_COLOR_PRESETS"
            size="small"
            @change="onColorChange"
          />
        </div>
      </el-popover>

      <el-dropdown trigger="click" @command="onUserCommand">
        <button type="button" class="user-trigger" data-testid="user-menu">
          <el-avatar :size="30" :src="auth.user?.avatar ?? undefined" class="user-avatar">
            {{ avatarText }}
          </el-avatar>
          <span class="user-name" data-testid="header-username">{{ displayName }}</span>
          <el-icon :size="12"><ArrowDown /></el-icon>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item disabled>{{ auth.user?.username }}</el-dropdown-item>
            <el-dropdown-item divided command="logout" :icon="SwitchButton">
              {{ t('layout.logout') }}
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </header>
</template>

<style scoped>
.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-shrink: 0;
  height: 56px;
  padding: 0 18px;
  border-bottom: 1px solid var(--app-border, #e5e9f1);
  background: var(--app-header, rgba(255, 255, 255, 0.88));
  backdrop-filter: blur(10px);
}

.header-left,
.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.header-left {
  flex: 1;
}

.header-breadcrumb {
  margin-left: 4px;
  overflow: hidden;
  white-space: nowrap;
}

.header-right {
  flex-shrink: 0;
}

.icon-btn {
  color: var(--app-text-muted, #64748b);
}

.header-chip {
  padding: 4px 10px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 999px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  background: transparent;
  cursor: pointer;
}

.theme-dot {
  display: inline-block;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  box-shadow: 0 0 0 2px var(--app-card, #fff);
}

.theme-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.theme-panel-label {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.theme-swatches {
  display: flex;
  gap: 10px;
}

.swatch {
  width: 24px;
  height: 24px;
  padding: 0;
  border: 2px solid transparent;
  border-radius: 50%;
  cursor: pointer;
}

.swatch.is-active {
  box-shadow: 0 0 0 2px var(--app-card, #fff);
  border-color: var(--app-text, #0f172a);
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 3px 6px;
  border: 0;
  border-radius: 10px;
  color: var(--app-text, #0f172a);
  font-size: 13px;
  background: transparent;
  cursor: pointer;
}

.user-trigger:hover {
  background: var(--el-fill-color-light);
}

.user-avatar {
  flex-shrink: 0;
  color: #fff;
  font-size: 12px;
  font-weight: 650;
  background: var(--el-color-primary);
}

.user-name {
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 600px) {
  .user-name {
    display: none;
  }
}
</style>
