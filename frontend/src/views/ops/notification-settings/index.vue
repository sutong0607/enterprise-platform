<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getPreferences, updatePreferences } from '../../../api/message'
import { useDictStore } from '../../../stores/dict'
import type { PreferenceItem } from '../../../types/ops'

defineOptions({ name: 'OpsNotificationSettingsView' })

const dict = useDictStore()
const preferences = ref<PreferenceItem[]>([])
const loading = ref(true)
const saving = ref(false)
const error = ref('')

interface Option {
  value: string
  label: string
}

const typeOptions = computed<Option[]>(() => {
  const known = dict.optionsFor('notification_type').map((item) => ({
    value: item.dictValue,
    label: item.dictLabel,
  }))
  for (const pref of preferences.value) {
    if (!known.some((item) => item.value === pref.notificationType)) {
      known.push({ value: pref.notificationType, label: pref.notificationType })
    }
  }
  return known
})

const channelOptions = computed<Option[]>(() => {
  const known = dict.optionsFor('notification_channel').map((item) => ({
    value: item.dictValue,
    label: item.dictLabel,
  }))
  for (const pref of preferences.value) {
    if (!known.some((item) => item.value === pref.channel)) {
      known.push({ value: pref.channel, label: pref.channel })
    }
  }
  return known
})

function prefOf(type: string, channel: string): PreferenceItem | undefined {
  return preferences.value.find(
    (item) => item.notificationType === type && item.channel === channel,
  )
}

function isEnabled(type: string, channel: string): boolean {
  return prefOf(type, channel)?.enabled ?? false
}

function setEnabled(type: string, channel: string, enabled: boolean): void {
  const current = prefOf(type, channel)
  if (current) current.enabled = enabled
  else preferences.value.push({ notificationType: type, channel, enabled })
}

async function load(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    await Promise.all([dict.load('notification_type'), dict.load('notification_channel')])
    preferences.value = await getPreferences()
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '订阅偏好加载失败'
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  saving.value = true
  try {
    const payload: PreferenceItem[] = []
    for (const type of typeOptions.value) {
      for (const channel of channelOptions.value) {
        payload.push({
          notificationType: type.value,
          channel: channel.value,
          enabled: isEnabled(type.value, channel.value),
        })
      }
    }
    preferences.value = await updatePreferences(payload)
    ElMessage.success('订阅偏好已保存')
  } catch {
    // The http layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="admin-page notification-settings">
    <header class="admin-page__head">
      <div>
        <h1>通知设置</h1>
        <p>
          按通知类型与通道管理你的订阅偏好。未设置的组合默认订阅；关闭后对应通道的消息将被跳过。
        </p>
      </div>
      <el-button
        type="primary"
        :loading="saving"
        :disabled="loading || !!error"
        data-testid="notif-settings-save"
        @click="save"
      >
        保存设置
      </el-button>
    </header>

    <el-alert
      v-if="error"
      type="error"
      :closable="false"
      show-icon
      :title="error"
      class="notification-settings__error"
    >
      <template #default>
        <el-button size="small" data-testid="notif-settings-retry" @click="load">重试</el-button>
      </template>
    </el-alert>

    <el-skeleton v-if="loading" :rows="5" animated />
    <div v-else-if="!error" class="notification-settings__card">
      <table class="notification-settings__table" data-testid="notif-settings-table">
        <thead>
          <tr>
            <th>通知类型</th>
            <th v-for="channel in channelOptions" :key="channel.value">
              {{ channel.label }}（{{ channel.value }}）
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="type in typeOptions" :key="type.value">
            <td class="notification-settings__type">{{ type.label }}（{{ type.value }}）</td>
            <td v-for="channel in channelOptions" :key="channel.value">
              <el-switch
                :model-value="isEnabled(type.value, channel.value)"
                :data-testid="`notif-pref-${type.value}-${channel.value}`"
                :aria-label="`${type.label} ${channel.label}`"
                @change="
                  (value: string | number | boolean) =>
                    setEnabled(type.value, channel.value, Boolean(value))
                "
              />
            </td>
          </tr>
        </tbody>
      </table>
      <p class="notification-settings__hint">
        邮件与短信当前为 Mock 通道：开启后发送端只记录日志，不会真实送达邮箱或手机。
      </p>
    </div>
  </div>
</template>

<style scoped>
.admin-page__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.admin-page__head h1 {
  margin: 0;
  font-size: 24px;
  letter-spacing: -0.02em;
}

.admin-page__head p {
  margin: 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.notification-settings__error {
  margin-bottom: 14px;
}

.notification-settings__card {
  padding: 12px 18px 18px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 12px;
  background: var(--app-card, #fff);
}

.notification-settings__table {
  width: 100%;
  border-collapse: collapse;
}

.notification-settings__table th,
.notification-settings__table td {
  padding: 12px 10px;
  border-bottom: 1px solid var(--app-border, #eef2f7);
  font-size: 13px;
  text-align: left;
}

.notification-settings__table th {
  color: var(--app-text-muted, #64748b);
  font-weight: 600;
}

.notification-settings__type {
  color: var(--app-text, #0f172a);
  font-weight: 600;
}

.notification-settings__hint {
  margin: 14px 0 0;
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}
</style>
