<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import {
  createOpenWebhook,
  deleteOpenWebhook,
  disableOpenWebhook,
  enableOpenWebhook,
  listOpenApps,
  listOpenDeliveries,
  listOpenWebhooks,
  retryOpenDelivery,
  updateOpenWebhook,
} from '../../../api/open'
import type { OpenAppView } from '../../../types/open'
import type {
  OpenWebhookCreatedView,
  OpenWebhookView,
  WebhookDeliveryView,
} from '../../../types/open'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { formatDateTime } from '../../../utils/format'
import { notifySuccess } from '../../../utils/notify'

defineOptions({ name: 'OpenWebhookView' })

const EVENT_TYPES = [
  'crm.customer.created',
  'crm.customer.updated',
  'crm.customer.deleted',
  'crm.opportunity.created',
  'crm.opportunity.updated',
  'crm.opportunity.deleted',
  'crm.opportunity.stage_changed',
  'kb.doc.published',
  'kb.doc.rollback',
  'kb.doc.deleted',
]

const tableRef = ref()
const keyword = ref('')
const status = ref('')
const apps = ref<OpenAppView[]>([])
const appsById = computed(() => new Map(apps.value.map((app) => [app.id, app])))
const dialogVisible = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const form = reactive({
  appId: '',
  webhookName: '',
  url: '',
  eventTypes: [] as string[],
  description: '',
})
const createdSecret = ref<OpenWebhookCreatedView | null>(null)
const secretVisible = ref(false)

const deliveryVisible = ref(false)
const deliveryWebhook = ref<OpenWebhookView | null>(null)
const deliveries = ref<WebhookDeliveryView[]>([])
const deliveryTotal = ref(0)
const deliveryPage = ref(1)
const deliverySize = ref(10)
const deliveryLoading = ref(false)

const columns: ProTableColumn[] = [
  { key: 'webhookName', prop: 'webhookName', label: '订阅名称', minWidth: 170 },
  { key: 'app', label: '所属应用', minWidth: 160, slotName: 'app' },
  { key: 'url', label: '投递地址', minWidth: 240, slotName: 'url' },
  { key: 'eventTypes', label: '事件', minWidth: 210, slotName: 'eventTypes' },
  { key: 'status', label: '状态', width: 90, slotName: 'status' },
  { key: 'createdAt', label: '创建时间', width: 190, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 310,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadWebhooks(query: ProTableQuery): Promise<ProTableResult<OpenWebhookView>> {
  return listOpenWebhooks({
    page: query.page,
    size: query.size,
    keyword: keyword.value.trim() || undefined,
    status: status.value || undefined,
  })
}

async function refresh(): Promise<void> {
  await tableRef.value?.search()
}

function appName(appId: string): string {
  return appsById.value.get(appId)?.appName ?? appId
}

async function loadApps(): Promise<void> {
  const result = await listOpenApps({ page: 1, size: 100 })
  apps.value = result.list
}

onMounted(() => {
  void loadApps()
})

function resetForm(): void {
  form.appId = apps.value[0]?.id ?? ''
  form.webhookName = ''
  form.url = ''
  form.eventTypes = []
  form.description = ''
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: OpenWebhookView): void {
  editingId.value = row.id
  form.appId = row.appId
  form.webhookName = row.webhookName
  form.url = row.url
  form.eventTypes = [...row.eventTypes]
  form.description = row.description ?? ''
  dialogVisible.value = true
}

async function submitWebhook(): Promise<void> {
  if (!form.appId) {
    ElMessage.warning('请选择所属应用')
    return
  }
  if (!form.webhookName.trim() || !form.url.trim()) {
    ElMessage.warning('请填写订阅名称和投递地址')
    return
  }
  if (form.eventTypes.length === 0) {
    ElMessage.warning('请至少选择一个事件类型')
    return
  }
  saving.value = true
  try {
    const payload = {
      appId: form.appId,
      webhookName: form.webhookName.trim(),
      url: form.url.trim(),
      eventTypes: [...form.eventTypes],
      description: form.description.trim() || null,
    }
    if (editingId.value) {
      await updateOpenWebhook(editingId.value, payload)
      notifySuccess('Webhook 已更新')
    } else {
      createdSecret.value = await createOpenWebhook(payload)
      secretVisible.value = true
      notifySuccess('Webhook 已创建，请保存只显示一次的签名密钥')
    }
    dialogVisible.value = false
    await refresh()
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row: OpenWebhookView): Promise<void> {
  if (row.status === 'ENABLED') {
    await ElMessageBox.confirm(`确认禁用 Webhook「${row.webhookName}」？`, '禁用 Webhook', {
      type: 'warning',
    })
    await disableOpenWebhook(row.id)
    notifySuccess('Webhook 已禁用')
  } else {
    await enableOpenWebhook(row.id)
    notifySuccess('Webhook 已启用')
  }
  await refresh()
}

async function removeWebhook(row: OpenWebhookView): Promise<void> {
  await ElMessageBox.confirm(`确认删除 Webhook「${row.webhookName}」？`, '删除 Webhook', {
    type: 'warning',
  })
  await deleteOpenWebhook(row.id)
  notifySuccess('Webhook 已删除')
  await refresh()
}

async function openDeliveries(row: OpenWebhookView): Promise<void> {
  deliveryWebhook.value = row
  deliveryPage.value = 1
  deliveryVisible.value = true
  await loadDeliveries()
}

async function loadDeliveries(): Promise<void> {
  if (!deliveryWebhook.value) return
  deliveryLoading.value = true
  try {
    const result = await listOpenDeliveries(deliveryWebhook.value.id, {
      page: deliveryPage.value,
      size: deliverySize.value,
    })
    deliveries.value = result.list
    deliveryTotal.value = result.total
  } finally {
    deliveryLoading.value = false
  }
}

async function retryDelivery(row: WebhookDeliveryView): Promise<void> {
  if (!deliveryWebhook.value) return
  await retryOpenDelivery(deliveryWebhook.value.id, row.id)
  notifySuccess('已发起重试，日志已更新')
  await loadDeliveries()
}

function deliveryTagType(value: string): 'success' | 'danger' | 'warning' | 'info' {
  if (value === 'SUCCESS') return 'success'
  if (value === 'FAILED') return 'danger'
  if (value === 'PENDING') return 'warning'
  return 'info'
}

async function copySecret(): Promise<void> {
  if (!createdSecret.value) return
  try {
    await navigator.clipboard.writeText(createdSecret.value.secret)
    notifySuccess('已复制签名密钥')
  } catch {
    ElMessage.warning('复制失败，请手动选择')
  }
}
</script>

<template>
  <div class="open-webhook-page" data-testid="open-webhook-page">
    <div class="page-toolbar">
      <div class="filters">
        <el-input
          v-model="keyword"
          placeholder="订阅名称"
          clearable
          style="width: 220px"
          data-testid="open-webhook-keyword"
          @keyup.enter="refresh"
        />
        <el-select
          v-model="status"
          placeholder="状态"
          clearable
          style="width: 130px"
          @change="refresh"
        >
          <el-option label="启用" value="ENABLED" />
          <el-option label="禁用" value="DISABLED" />
        </el-select>
        <el-button data-testid="open-webhook-search" @click="refresh">查询</el-button>
      </div>
      <el-button
        v-auth="'open:webhook:create'"
        type="primary"
        data-testid="open-webhook-create"
        @click="openCreate"
      >
        新建 Webhook
      </el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="事件推送使用 X-Webhook-Timestamp + rawBody 的 HMAC-SHA256 签名；失败会自动退避重试，达到上限后保留 FAILED 日志并支持手工重试。"
    />

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadWebhooks"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="open-webhook-table"
    >
      <template #app="{ row }">{{ appName(row.appId) }}</template>
      <template #url="{ row }">
        <span class="mono url-text">{{ row.url }}</span>
      </template>
      <template #eventTypes="{ row }">
        <el-tag
          v-for="event in row.eventTypes.slice(0, 3)"
          :key="event"
          size="small"
          class="event-tag"
        >
          {{ event }}
        </el-tag>
        <span v-if="row.eventTypes.length > 3" class="more-events"
          >+{{ row.eventTypes.length - 3 }}</span
        >
      </template>
      <template #status="{ row }">
        <el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'" size="small">
          {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
        </el-tag>
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'open:webhook:update'"
          link
          type="primary"
          data-testid="open-webhook-edit"
          @click="openEdit(row)"
          >编辑</el-button
        >
        <el-button
          v-auth="'open:webhook:update'"
          link
          :type="row.status === 'ENABLED' ? 'warning' : 'success'"
          @click="toggleStatus(row)"
          >{{ row.status === 'ENABLED' ? '禁用' : '启用' }}</el-button
        >
        <el-button
          v-auth="'open:webhook:list'"
          link
          type="primary"
          data-testid="open-webhook-deliveries"
          @click="openDeliveries(row)"
          >投递日志</el-button
        >
        <el-button v-auth="'open:webhook:delete'" link type="danger" @click="removeWebhook(row)"
          >删除</el-button
        >
      </template>
    </ProTable>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑 Webhook' : '新建 Webhook'"
      width="680px"
      data-testid="open-webhook-dialog"
    >
      <el-form label-width="110px" @submit.prevent>
        <el-form-item label="所属应用" required>
          <el-select v-model="form.appId" filterable style="width: 100%">
            <el-option v-for="app in apps" :key="app.id" :label="app.appName" :value="app.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="订阅名称" required>
          <el-input
            v-model="form.webhookName"
            maxlength="128"
            data-testid="open-webhook-name-input"
          />
        </el-form-item>
        <el-form-item label="投递地址" required>
          <el-input
            v-model="form.url"
            placeholder="https://example.com/webhook"
            data-testid="open-webhook-url-input"
          />
        </el-form-item>
        <el-form-item label="事件类型" required>
          <el-select
            v-model="form.eventTypes"
            multiple
            filterable
            allow-create
            default-first-option
            placeholder="选择或输入事件类型"
            style="width: 100%"
            data-testid="open-webhook-events-input"
          >
            <el-option label="* 全部事件" value="*" />
            <el-option v-for="event in EVENT_TYPES" :key="event" :label="event" :value="event" />
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="2"
            maxlength="500"
            data-testid="open-webhook-description-input"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          data-testid="open-webhook-submit"
          @click="submitWebhook"
        >
          {{ editingId ? '保存' : '创建 Webhook' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="secretVisible"
      title="Webhook 签名密钥"
      width="600px"
      data-testid="open-webhook-secret-dialog"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="签名密钥只显示一次，用于校验 X-Webhook-Signature，请立即保存。"
      />
      <div v-if="createdSecret" class="secret-box">
        <code data-testid="open-webhook-secret">{{ createdSecret.secret }}</code>
        <el-button size="small" type="primary" @click="copySecret">复制</el-button>
      </div>
      <template #footer>
        <el-button type="primary" @click="secretVisible = false">我已保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="deliveryVisible"
      :title="`投递日志 · ${deliveryWebhook?.webhookName ?? ''}`"
      width="980px"
      data-testid="open-webhook-deliveries-dialog"
    >
      <div class="delivery-toolbar">
        <span>共 {{ deliveryTotal }} 条投递</span>
        <el-button size="small" :loading="deliveryLoading" @click="loadDeliveries">刷新</el-button>
      </div>
      <el-table v-loading="deliveryLoading" :data="deliveries" size="small" max-height="460">
        <el-table-column prop="eventType" label="事件" width="190" />
        <el-table-column label="状态" width="95">
          <template #default="{ row }">
            <el-tag :type="deliveryTagType(row.status)" size="small">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="尝试" width="70">
          <template #default="{ row }">{{ row.attempts }} / {{ row.maxAttempts }}</template>
        </el-table-column>
        <el-table-column prop="lastHttpStatus" label="HTTP" width="70" />
        <el-table-column label="最近错误" min-width="180">
          <template #default="{ row }">{{ row.lastError || row.responseBody || '-' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status !== 'SUCCESS'"
              v-auth="'open:webhook:update'"
              link
              type="primary"
              data-testid="open-webhook-retry"
              @click="retryDelivery(row)"
              >重试</el-button
            >
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="deliveryPage"
        v-model:page-size="deliverySize"
        :total="deliveryTotal"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        @current-change="loadDeliveries"
        @size-change="loadDeliveries"
      />
    </el-dialog>
  </div>
</template>

<style scoped>
.open-webhook-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.page-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
.url-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}
.event-tag {
  margin: 2px 4px 2px 0;
}
.more-events {
  color: #64748b;
  font-size: 12px;
}
.secret-box {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 16px;
}
.secret-box code {
  flex: 1;
  padding: 8px 10px;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  background: #f8fafc;
  font-size: 12px;
  word-break: break-all;
}
.delivery-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
  color: #64748b;
  font-size: 12px;
}
</style>
