<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Bell, Setting } from '@element-plus/icons-vue'
import { useNotificationStore } from '../stores/notifications'
import { useAuthStore } from '../stores/auth'
import { formatDateTime } from '../utils/format'
import type { NotificationView } from '../types/ops'

defineOptions({ name: 'NotificationBell' })

const router = useRouter()
const auth = useAuthStore()
const notifications = useNotificationStore()
const visible = ref(false)

const unread = computed(() => notifications.unread)

function onShow(): void {
  void notifications.refreshRecent().catch(() => undefined)
}

function safeLink(value: string | null): string | null {
  if (!value) return null
  if (!value.startsWith('/') || value.startsWith('//') || value.includes('\\')) return null
  return value
}

async function openNotification(item: NotificationView): Promise<void> {
  try {
    if (item.isRead === 0) await notifications.markRead(item.id)
  } catch {
    return
  }
  visible.value = false
  const link = safeLink(item.linkUrl)
  if (link) {
    await router.push(link)
  } else if (auth.hasPerm('ops:notification:list')) {
    await router.push('/ops/notification')
  }
}

async function readAll(): Promise<void> {
  try {
    await notifications.markAllRead()
  } catch {
    // The http layer shows the error toast; keep the panel state untouched.
  }
}

async function goSettings(): Promise<void> {
  visible.value = false
  await router.push('/ops/notification-settings')
}

async function goAll(): Promise<void> {
  visible.value = false
  await router.push('/ops/notification')
}
</script>

<template>
  <el-popover
    v-model:visible="visible"
    placement="bottom-end"
    :width="380"
    trigger="click"
    popper-class="notification-popover"
    @show="onShow"
  >
    <template #reference>
      <button
        type="button"
        class="icon-btn bell-button"
        :aria-label="`消息通知（${unread} 条未读）`"
        data-testid="notification-bell"
      >
        <el-badge :value="unread" :max="99" :hidden="unread === 0" data-testid="notification-badge">
          <el-icon :size="18"><Bell /></el-icon>
        </el-badge>
      </button>
    </template>

    <div class="notification-panel" data-testid="notification-panel">
      <div class="notification-panel__head">
        <strong>消息通知</strong>
        <span
          v-if="unread > 0"
          class="notification-panel__unread"
          data-testid="notification-unread"
        >
          {{ unread }} 条未读
        </span>
        <span class="notification-panel__spacer"></span>
        <el-button
          v-if="unread > 0"
          link
          type="primary"
          size="small"
          data-testid="notification-read-all"
          @click="readAll"
        >
          全部已读
        </el-button>
        <el-button
          v-if="auth.hasPerm('ops:notification:settings')"
          link
          size="small"
          :icon="Setting"
          data-testid="notification-settings-link"
          @click="goSettings"
        >
          设置
        </el-button>
      </div>
      <div v-if="notifications.recent.length === 0" class="notification-panel__empty">暂无消息</div>
      <ul v-else class="notification-list">
        <li
          v-for="item in notifications.recent"
          :key="item.id"
          class="notification-item"
          :class="{ 'is-unread': item.isRead === 0 }"
          data-testid="notification-item"
          @click="openNotification(item)"
        >
          <span class="notification-item__dot" :class="{ 'is-visible': item.isRead === 0 }"></span>
          <div class="notification-item__body">
            <div class="notification-item__title">{{ item.title }}</div>
            <div class="notification-item__content">{{ item.content }}</div>
            <div class="notification-item__time">{{ formatDateTime(item.createdAt) }}</div>
          </div>
        </li>
      </ul>
      <div v-if="auth.hasPerm('ops:notification:list')" class="notification-panel__footer">
        <el-button link type="primary" data-testid="notification-view-all" @click="goAll">
          查看全部
        </el-button>
      </div>
    </div>
  </el-popover>
</template>

<style scoped>
.bell-button {
  position: relative;
}

.notification-panel {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.notification-panel__head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 6px;
  border-bottom: 1px solid var(--app-border, #e5e9f1);
}

.notification-panel__unread {
  color: var(--el-color-danger);
  font-size: 12px;
}

.notification-panel__spacer {
  flex: 1;
}

.notification-panel__empty {
  padding: 22px 0;
  color: var(--app-text-muted, #94a3b8);
  font-size: 13px;
  text-align: center;
}

.notification-list {
  display: flex;
  flex-direction: column;
  max-height: 360px;
  margin: 0;
  padding: 0;
  overflow-y: auto;
  list-style: none;
}

.notification-item {
  display: flex;
  gap: 8px;
  padding: 9px 6px;
  border-radius: 8px;
  cursor: pointer;
}

.notification-item:hover {
  background: var(--el-fill-color-light);
}

.notification-item__dot {
  flex-shrink: 0;
  width: 8px;
  height: 8px;
  margin-top: 6px;
  border-radius: 50%;
  background: transparent;
}

.notification-item__dot.is-visible {
  background: var(--el-color-danger);
}

.notification-item__body {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.notification-item__title {
  color: var(--app-text, #0f172a);
  font-size: 13px;
  font-weight: 650;
}

.notification-item.is-unread .notification-item__title {
  color: var(--el-color-primary);
}

.notification-item__content {
  overflow: hidden;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notification-item__time {
  color: var(--app-text-muted, #94a3b8);
  font-size: 11px;
}

.notification-panel__footer {
  display: flex;
  justify-content: center;
  padding-top: 4px;
  border-top: 1px solid var(--app-border, #e5e9f1);
}
</style>
