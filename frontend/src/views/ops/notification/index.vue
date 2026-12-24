<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  adminMarkNotificationRead,
  listAdminNotifications,
  sendNotification,
} from '../../../api/message'
import { useAuthStore } from '../../../stores/auth'
import { useDictStore } from '../../../stores/dict'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type { NotificationView, SendNotificationPayload } from '../../../types/ops'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'OpsNotificationView' })

const auth = useAuthStore()
const dict = useDictStore()
const tableRef = ref()
const searching = ref(false)
const filters = reactive({ receiverId: '', isRead: '', notificationType: '', channel: '' })

const readOptions = [
  { value: '', label: '全部' },
  { value: '0', label: '未读' },
  { value: '1', label: '已读' },
]

const channelOptions = computed(() => dict.optionsFor('notification_channel'))

const columns: ProTableColumn[] = [
  { key: 'id', prop: 'id', label: 'ID', width: 170 },
  { key: 'receiverId', prop: 'receiverId', label: '接收人', width: 170 },
  { key: 'notificationType', label: '类型', width: 110, slotName: 'type' },
  { key: 'channel', label: '通道', width: 90, slotName: 'channel' },
  { key: 'title', prop: 'title', label: '标题', minWidth: 190 },
  { key: 'content', prop: 'content', label: '内容', minWidth: 200 },
  { key: 'isRead', label: '已读', width: 84, slotName: 'isRead' },
  { key: 'createdAt', label: '创建时间', width: 168, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 120,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadNotifications(query: ProTableQuery): Promise<ProTableResult<NotificationView>> {
  return listAdminNotifications({
    ...query,
    receiverId: filters.receiverId.trim() || undefined,
    isRead: filters.isRead === '' ? undefined : filters.isRead,
    notificationType: filters.notificationType || undefined,
    channel: filters.channel || undefined,
  })
}

async function handleSearch(): Promise<void> {
  searching.value = true
  try {
    await tableRef.value?.search()
  } finally {
    searching.value = false
  }
}

async function handleReset(): Promise<void> {
  filters.receiverId = ''
  filters.isRead = ''
  filters.notificationType = ''
  filters.channel = ''
  await handleSearch()
}

async function markRead(row: NotificationView): Promise<void> {
  try {
    await adminMarkNotificationRead(row.id)
    notifySuccess('已标记为已读')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

// ------------------------------------------------------------------ send dialog

const sendVisible = ref(false)
const sending = ref(false)
const sendFormRef = ref<FormInstance>()
const sendForm = reactive({
  receiverId: '',
  notificationType: 'SYSTEM',
  channels: ['SITE'] as string[],
  title: '',
  content: '',
  linkUrl: '',
})

const sendRules: FormRules = {
  receiverId: [
    { required: true, message: '接收人 ID 不能为空', trigger: 'blur' },
    { pattern: /^\d+$/, message: '接收人 ID 必须为数字', trigger: 'blur' },
  ],
  title: [
    { required: true, message: '标题不能为空', trigger: 'blur' },
    { max: 255, message: '标题不能超过 255 个字符', trigger: 'blur' },
  ],
  content: [{ required: true, message: '内容不能为空', trigger: 'blur' }],
}

function openSend(): void {
  sendForm.receiverId = auth.user?.id ?? ''
  sendForm.notificationType = 'SYSTEM'
  sendForm.channels = ['SITE']
  sendForm.title = ''
  sendForm.content = ''
  sendForm.linkUrl = ''
  sendVisible.value = true
  void nextTick(() => sendFormRef.value?.clearValidate())
}

async function submitSend(): Promise<void> {
  if (sending.value || !sendFormRef.value) return
  const valid = await sendFormRef.value.validate().catch(() => false)
  if (!valid) return
  if (sendForm.channels.length === 0) {
    ElMessage.error('至少选择一个发送通道')
    return
  }
  sending.value = true
  try {
    const payload: SendNotificationPayload = {
      receiverId: sendForm.receiverId.trim(),
      notificationType: sendForm.notificationType,
      channels: [...sendForm.channels],
      title: sendForm.title.trim(),
      content: sendForm.content,
      linkUrl: sendForm.linkUrl.trim() || undefined,
    }
    const result = await sendNotification(payload)
    const delivered = result.deliveredChannels.length ? result.deliveredChannels.join('、') : '无'
    const skipped = result.skippedChannels.length
      ? `；因订阅偏好跳过：${result.skippedChannels.join('、')}`
      : ''
    ElMessage.success(`发送完成：${delivered}${skipped}`)
    sendVisible.value = false
    await tableRef.value?.reload(true)
  } catch {
    // The http layer already shows the backend message.
  } finally {
    sending.value = false
  }
}

onMounted(() => {
  void dict.load('notification_channel')
})
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>消息通知</h1>
        <p>
          查看租户内消息并发送站内信（SITE）、邮件（EMAIL）或短信（SMS）。邮件/短信为 Mock
          通道，只记录日志。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="接收人 ID">
        <el-input
          v-model="filters.receiverId"
          placeholder="用户数字 ID"
          clearable
          data-testid="notif-filter-receiver"
        />
      </el-form-item>
      <el-form-item label="已读状态">
        <el-select v-model="filters.isRead" placeholder="全部" data-testid="notif-filter-read">
          <el-option
            v-for="item in readOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="类型">
        <DictSelect
          v-model="filters.notificationType"
          dict-type="notification_type"
          placeholder="全部"
        />
      </el-form-item>
      <el-form-item label="通道">
        <DictSelect v-model="filters.channel" dict-type="notification_channel" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadNotifications"
      row-key="id"
      data-testid="notification-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'ops:notification:send'"
          type="primary"
          data-testid="notification-send"
          @click="openSend"
        >
          发送通知
        </el-button>
        <el-button data-testid="notification-refresh" @click="tableRef?.reload()">刷新</el-button>
      </template>
      <template #type="{ row }">
        <DictTag dict-type="notification_type" :value="row.notificationType" />
      </template>
      <template #channel="{ row }">
        <DictTag dict-type="notification_channel" :value="row.channel" />
      </template>
      <template #isRead="{ row }">
        <el-tag :type="row.isRead === 1 ? 'success' : 'danger'" size="small">
          {{ row.isRead === 1 ? '已读' : '未读' }}
        </el-tag>
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-if="row.isRead === 0"
          v-auth="'ops:notification:read'"
          link
          type="primary"
          :data-testid="`notification-read-${row.id}`"
          @click="markRead(row)"
        >
          标记已读
        </el-button>
        <span v-else class="notification-read">—</span>
      </template>
    </ProTable>

    <EditDialog
      v-model="sendVisible"
      title="发送通知"
      :submitting="sending"
      width="620px"
      confirm-text="发送"
      @confirm="submitSend"
    >
      <el-form ref="sendFormRef" :model="sendForm" :rules="sendRules" label-width="92px">
        <el-form-item label="接收人 ID" prop="receiverId">
          <el-input
            v-model="sendForm.receiverId"
            placeholder="默认当前登录用户"
            data-testid="notif-form-receiver"
          />
        </el-form-item>
        <el-form-item label="通知类型">
          <DictSelect
            v-model="sendForm.notificationType"
            dict-type="notification_type"
            :clearable="false"
          />
        </el-form-item>
        <el-form-item label="发送通道">
          <el-checkbox-group v-model="sendForm.channels" data-testid="notif-form-channels">
            <el-checkbox
              v-for="channel in channelOptions"
              :key="channel.dictValue"
              :value="channel.dictValue"
            >
              {{ channel.dictLabel }}
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="标题" prop="title">
          <el-input v-model="sendForm.title" maxlength="255" data-testid="notif-form-title" />
        </el-form-item>
        <el-form-item label="内容" prop="content">
          <el-input
            v-model="sendForm.content"
            type="textarea"
            :rows="4"
            maxlength="10000"
            data-testid="notif-form-content"
          />
        </el-form-item>
        <el-form-item label="跳转链接">
          <el-input
            v-model="sendForm.linkUrl"
            placeholder="可选，站内绝对路径，如 /ops/notification"
            maxlength="512"
          />
        </el-form-item>
      </el-form>
    </EditDialog>
  </div>
</template>

<style scoped>
.admin-page__head {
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

.notification-read {
  color: var(--app-text-muted, #94a3b8);
}
</style>
