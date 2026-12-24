<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import {
  createOpenApp,
  deleteOpenApp,
  disableOpenApp,
  enableOpenApp,
  listOpenApps,
  rotateOpenAppSecret,
  updateOpenApp,
} from '../../../api/open'
import type { OpenAppCreatedView, OpenAppView } from '../../../types/open'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'

defineOptions({ name: 'OpenAppView' })

const tableRef = ref()
const keyword = ref('')
const status = ref('')
const loading = ref(false)
const dialogVisible = ref(false)
const editingId = ref<string | null>(null)
const form = reactive({
  appName: '',
  description: '',
  redirectUrisText: '',
  scopesText: 'profile',
  rateLimitPerMinute: 60,
})
const secretDialogVisible = ref(false)
const revealed = ref<OpenAppCreatedView | null>(null)
const revealedTitle = ref('应用创建成功')

const columns: ProTableColumn[] = [
  { key: 'appName', prop: 'appName', label: '应用名称', minWidth: 170 },
  { key: 'appKey', label: 'AppKey', width: 260, slotName: 'appKey' },
  { key: 'status', label: '状态', width: 90, slotName: 'status' },
  { key: 'rateLimitPerMinute', prop: 'rateLimitPerMinute', label: '每分钟限流', width: 110 },
  { key: 'secretPrefix', label: '密钥前缀', width: 110, slotName: 'secretPrefix' },
  { key: 'createdAt', label: '创建时间', width: 190, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 300,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadApps(query: ProTableQuery): Promise<ProTableResult<OpenAppView>> {
  return listOpenApps({
    page: query.page,
    size: query.size,
    keyword: keyword.value.trim() || undefined,
    status: status.value || undefined,
  })
}

async function refresh(): Promise<void> {
  await tableRef.value?.search()
}

function resetForm(): void {
  form.appName = ''
  form.description = ''
  form.redirectUrisText = ''
  form.scopesText = 'profile'
  form.rateLimitPerMinute = 60
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: OpenAppView): void {
  editingId.value = row.id
  form.appName = row.appName
  form.description = row.description ?? ''
  form.redirectUrisText = row.redirectUris.join('\n')
  form.scopesText = row.scopes.join(', ')
  form.rateLimitPerMinute = row.rateLimitPerMinute
  dialogVisible.value = true
}

function splitLines(value: string): string[] {
  return value
    .split(/[\n,]/)
    .map((item) => item.trim())
    .filter((item) => item.length > 0)
}

async function submitApp(): Promise<void> {
  const appName = form.appName.trim()
  if (!appName) {
    ElMessage.warning('请填写应用名称')
    return
  }
  const rate = Number(form.rateLimitPerMinute)
  const payload = {
    appName,
    description: form.description.trim() || null,
    redirectUris: splitLines(form.redirectUrisText),
    scopes: splitLines(form.scopesText.replace(/\s+/g, '')),
    rateLimitPerMinute: Number.isFinite(rate) ? rate : 60,
  }
  loading.value = true
  try {
    if (editingId.value) {
      await updateOpenApp(editingId.value, payload)
      notifySuccess('应用已更新')
    } else {
      const created = await createOpenApp(payload)
      revealed.value = created
      revealedTitle.value = '应用创建成功'
      secretDialogVisible.value = true
      notifySuccess('应用已创建，请保存只显示一次的 AppSecret')
    }
    dialogVisible.value = false
    await refresh()
  } finally {
    loading.value = false
  }
}

async function toggleStatus(row: OpenAppView): Promise<void> {
  if (row.status === 'ENABLED') {
    await ElMessageBox.confirm(
      `禁用「${row.appName}」后，所有签名请求、OAuth 令牌换取与访问令牌都会立即被拒绝。确认禁用？`,
      '禁用应用',
      { type: 'warning', confirmButtonText: '禁用', cancelButtonText: '取消' },
    )
    await disableOpenApp(row.id)
    notifySuccess('应用已禁用')
  } else {
    await enableOpenApp(row.id)
    notifySuccess('应用已启用')
  }
  await refresh()
}

async function rotateSecret(row: OpenAppView): Promise<void> {
  await ElMessageBox.confirm(
    `轮换「${row.appName}」的 AppSecret 后旧密钥立即失效，需要同步更新调用方。确认轮换？`,
    '轮换密钥',
    { type: 'warning', confirmButtonText: '轮换', cancelButtonText: '取消' },
  )
  const rotated = await rotateOpenAppSecret(row.id)
  revealed.value = rotated
  revealedTitle.value = 'AppSecret 已轮换'
  secretDialogVisible.value = true
  notifySuccess('密钥已轮换，旧密钥已失效')
  await refresh()
}

async function removeApp(row: OpenAppView): Promise<void> {
  await ElMessageBox.confirm(`确认删除应用「${row.appName}」？`, '删除应用', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  })
  await deleteOpenApp(row.id)
  notifySuccess('应用已删除')
  await refresh()
}

async function copySecret(): Promise<void> {
  if (!revealed.value) return
  try {
    await navigator.clipboard.writeText(revealed.value.appSecret)
    notifySuccess('已复制 AppSecret')
  } catch {
    ElMessage.warning('复制失败，请手动选择并保存')
  }
}

async function copyAppKey(): Promise<void> {
  if (!revealed.value) return
  try {
    await navigator.clipboard.writeText(revealed.value.app.appKey)
    notifySuccess('已复制 AppKey')
  } catch {
    ElMessage.warning('复制失败，请手动选择')
  }
}

function closeSecret(): void {
  secretDialogVisible.value = false
  revealed.value = null
}
</script>

<template>
  <div class="open-app-page" data-testid="open-app-page">
    <div class="page-toolbar">
      <div class="filters">
        <el-input
          v-model="keyword"
          placeholder="应用名称 / AppKey"
          clearable
          style="width: 240px"
          data-testid="open-app-keyword"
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
        <el-button data-testid="open-app-search" @click="refresh">查询</el-button>
      </div>
      <el-button
        v-auth="'open:app:create'"
        type="primary"
        data-testid="open-app-create"
        @click="openCreate"
      >
        新建应用
      </el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="docs-hint"
      title="AppSecret 只在创建或轮换时显示一次，服务端以 AES-256-GCM 密文保存。公开接入指南与 OpenAPI 文档位于服务端 /open/docs。"
    />

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadApps"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="open-app-table"
    >
      <template #appKey="{ row }">
        <code class="mono" data-testid="open-app-key">{{ row.appKey }}</code>
      </template>
      <template #status="{ row }">
        <el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'" size="small">
          {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
        </el-tag>
      </template>
      <template #secretPrefix="{ row }">
        <code class="mono">{{ row.secretPrefix || '-' }}…</code>
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'open:app:update'"
          link
          type="primary"
          data-testid="open-app-edit"
          :data-row-id="row && row.id"
          @click="openEdit(row)"
          >编辑</el-button
        >
        <el-button
          v-auth="'open:app:update'"
          link
          :type="row.status === 'ENABLED' ? 'warning' : 'success'"
          data-testid="open-app-toggle"
          :data-row-id="row && row.id"
          @click="toggleStatus(row)"
          >{{ row.status === 'ENABLED' ? '禁用' : '启用' }}</el-button
        >
        <el-button
          v-auth="'open:app:update'"
          link
          type="primary"
          data-testid="open-app-rotate"
          :data-row-id="row && row.id"
          @click="rotateSecret(row)"
          >轮换密钥</el-button
        >
        <el-button
          v-auth="'open:app:delete'"
          link
          type="danger"
          data-testid="open-app-delete"
          :data-row-id="row && row.id"
          @click="removeApp(row)"
          >删除</el-button
        >
      </template>
    </ProTable>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑应用' : '新建应用'"
      width="640px"
      data-testid="open-app-dialog"
    >
      <el-form label-width="120px" @submit.prevent>
        <el-form-item label="应用名称" required>
          <el-input
            v-model="form.appName"
            maxlength="128"
            placeholder="如：合作伙伴数据同步"
            data-testid="open-app-name-input"
          />
        </el-form-item>
        <el-form-item label="说明">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="2"
            maxlength="500"
            data-testid="open-app-description-input"
          />
        </el-form-item>
        <el-form-item label="OAuth 回调地址">
          <el-input
            v-model="form.redirectUrisText"
            type="textarea"
            :rows="3"
            placeholder="每行一个，必须为 http/https 完整地址，如 https://partner.example.com/callback"
            data-testid="open-app-redirects-input"
          />
        </el-form-item>
        <el-form-item label="Scopes">
          <el-input
            v-model="form.scopesText"
            placeholder="逗号分隔，默认 profile"
            data-testid="open-app-scopes-input"
          />
        </el-form-item>
        <el-form-item label="每分钟限流">
          <el-input-number
            v-model="form.rateLimitPerMinute"
            :min="1"
            :max="100000"
            :step="10"
            data-testid="open-app-ratelimit-input"
          />
          <span class="form-tip">按 AppKey 在 60 秒固定窗口计数</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="loading"
          data-testid="open-app-submit"
          @click="submitApp"
        >
          {{ editingId ? '保存' : '创建应用' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="secretDialogVisible"
      :title="revealedTitle"
      width="620px"
      :close-on-click-modal="false"
      data-testid="open-app-secret-dialog"
      @closed="closeSecret"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="AppSecret 只在此刻显示一次。关闭后服务端无法再次查看明文，请立即复制到安全的位置。"
      />
      <div v-if="revealed" class="secret-grid">
        <div class="secret-row">
          <span class="secret-label">AppKey</span>
          <code class="secret-value" data-testid="open-app-secret-key">{{
            revealed.app.appKey
          }}</code>
          <el-button size="small" @click="copyAppKey">复制</el-button>
        </div>
        <div class="secret-row">
          <span class="secret-label">AppSecret</span>
          <code class="secret-value" data-testid="open-app-secret">{{ revealed.appSecret }}</code>
          <el-button size="small" type="primary" @click="copySecret">复制</el-button>
        </div>
      </div>
      <template #footer>
        <el-button type="primary" data-testid="open-app-secret-close" @click="closeSecret">
          我已保存，关闭
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.open-app-page {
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
.docs-hint {
  margin: 0;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
.form-tip {
  margin-left: 10px;
  color: #64748b;
  font-size: 12px;
}
.secret-grid {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 16px;
}
.secret-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.secret-label {
  width: 84px;
  flex-shrink: 0;
  color: #475569;
  font-size: 13px;
}
.secret-value {
  flex: 1;
  min-width: 0;
  padding: 8px 10px;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  background: #f8fafc;
  font-size: 12px;
  word-break: break-all;
}
</style>
