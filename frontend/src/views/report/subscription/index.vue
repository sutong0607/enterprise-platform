<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import {
  createSubscription,
  deleteSubscription,
  getReportOptions,
  listSubscriptionRuns,
  listSubscriptions,
  runSubscription,
  updateSubscription,
} from '../../../api/report'
import { formatDateTime } from '../../../utils/format'
import type {
  ReportOptions,
  SubscriptionRecipient,
  SubscriptionRunView,
  SubscriptionSavePayload,
  SubscriptionView,
} from '../../../types/report'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'ReportSubscriptionView' })

const tableRef = ref()
const keyword = ref('')
const targetTypeFilter = ref('')

const options = ref<ReportOptions>({
  roles: [],
  users: [],
  datasets: [],
  dashboards: [],
  dataSource: { active: 'primary', configured: false, url: null, username: null },
})

const columns: ProTableColumn[] = [
  { key: 'subscriptionName', prop: 'subscriptionName', label: '订阅名称', minWidth: 170 },
  { key: 'target', label: '目标', minWidth: 180, slotName: 'target' },
  { key: 'cronExpression', prop: 'cronExpression', label: 'Cron', width: 140 },
  { key: 'recipients', label: '接收人', minWidth: 170, slotName: 'recipients' },
  { key: 'channels', label: '通道', width: 110, slotName: 'channels' },
  { key: 'enabled', label: '启用', width: 80, slotName: 'enabled' },
  { key: 'lastStatus', label: '最近运行', width: 150, slotName: 'lastStatus' },
  { key: 'nextRunAt', label: '下次运行', width: 170, slotName: 'nextRunAt' },
  {
    key: 'actions',
    label: '操作',
    width: 320,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadSubscriptions(query: ProTableQuery): Promise<ProTableResult<SubscriptionView>> {
  return listSubscriptions({
    page: query.page,
    size: query.size,
    keyword: keyword.value.trim() || undefined,
    targetType: targetTypeFilter.value || undefined,
  })
}

async function refresh(): Promise<void> {
  await tableRef.value?.search()
}

function recipientSummary(row: SubscriptionView): string {
  return row.recipients
    .map((item) => {
      if (item.type === 'USER') {
        const user = options.value.users.find((u) => u.id === item.value)
        return `用户 ${user?.name ?? item.value}`
      }
      if (item.type === 'ROLE') {
        const role = options.value.roles.find((r) => r.id === item.value)
        return `角色 ${role?.name ?? item.value}`
      }
      return `邮箱 ${item.value}`
    })
    .join('、')
}

// ------------------------------------------------------------------ create / edit

interface SubscriptionForm {
  subscriptionName: string
  targetType: 'DASHBOARD' | 'DATASET'
  targetId: string
  cronExpression: string
  recipients: SubscriptionRecipient[]
  channels: string[]
  paramsText: string
  enabled: boolean
}

const editVisible = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const form = reactive<SubscriptionForm>({
  subscriptionName: '',
  targetType: 'DASHBOARD',
  targetId: '',
  cronExpression: '0 0 9 * * *',
  recipients: [],
  channels: ['SITE'],
  paramsText: '{}',
  enabled: true,
})

const targetOptions = computed(() =>
  form.targetType === 'DASHBOARD'
    ? options.value.dashboards.map((item) => ({
        id: item.id,
        name: item.name,
        status: item.status,
      }))
    : options.value.datasets.map((item) => ({ id: item.id, name: item.name, status: '' })),
)

const cronPresets = [
  { label: '每天 9:00（0 0 9 * * *）', value: '0 0 9 * * *' },
  { label: '每小时整点（0 0 * * * *）', value: '0 0 * * * *' },
  { label: '每 5 分钟（0 */5 * * * *）', value: '0 */5 * * * *' },
  { label: '每 10 秒（*/10 * * * * *）', value: '*/10 * * * * *' },
]

function defaultRecipient(): SubscriptionRecipient {
  return { type: 'USER', value: options.value.users[0]?.id ?? '' }
}

async function openCreate(): Promise<void> {
  editingId.value = null
  form.subscriptionName = ''
  form.targetType = 'DASHBOARD'
  form.targetId = options.value.dashboards[0]?.id ?? options.value.datasets[0]?.id ?? ''
  form.cronExpression = '0 0 9 * * *'
  form.recipients = [defaultRecipient()]
  form.channels = ['SITE']
  form.paramsText = '{}'
  form.enabled = true
  editVisible.value = true
}

async function openEdit(row: SubscriptionView): Promise<void> {
  editingId.value = row.id
  form.subscriptionName = row.subscriptionName
  form.targetType = row.targetType
  form.targetId = row.targetId
  form.cronExpression = row.cronExpression
  form.recipients = row.recipients.map((item) => ({ ...item }))
  form.channels = [...row.channels]
  form.paramsText = JSON.stringify(row.params ?? {}, null, 2)
  form.enabled = row.enabled
  editVisible.value = true
}

function addRecipient(): void {
  form.recipients.push(defaultRecipient())
}

function removeRecipient(index: number): void {
  form.recipients.splice(index, 1)
}

function onTargetTypeChange(): void {
  form.targetId = targetOptions.value[0]?.id ?? ''
}

async function submitSubscription(): Promise<void> {
  if (saving.value) return
  let params: Record<string, unknown> | undefined
  if (form.targetType === 'DATASET') {
    try {
      const parsed: unknown = form.paramsText.trim() ? JSON.parse(form.paramsText) : {}
      if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
        throw new Error('必须是 JSON 对象')
      }
      params = parsed as Record<string, unknown>
    } catch {
      ElMessage.error('数据集参数必须是合法的 JSON 对象')
      return
    }
  }
  if (!form.targetId) {
    ElMessage.warning('请选择订阅目标')
    return
  }
  const payload: SubscriptionSavePayload = {
    subscriptionName: form.subscriptionName.trim(),
    targetType: form.targetType,
    targetId: form.targetId,
    cronExpression: form.cronExpression.trim(),
    recipients: form.recipients
      .filter((item) => item.value.trim() !== '')
      .map((item) => ({ type: item.type, value: item.value.trim() })),
    channels: [...form.channels],
    enabled: form.enabled,
  }
  if (form.targetType === 'DATASET') payload.params = params ?? {}
  saving.value = true
  try {
    if (editingId.value) {
      await updateSubscription(editingId.value, payload)
      ElMessage.success('订阅已更新')
    } else {
      await createSubscription(payload)
      ElMessage.success('订阅已创建')
    }
    editVisible.value = false
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  } finally {
    saving.value = false
  }
}

// ------------------------------------------------------------------ run now / runs / delete

const runningId = ref('')

async function runNow(row: SubscriptionView): Promise<void> {
  if (runningId.value) return
  runningId.value = row.id
  try {
    const result = await runSubscription(row.id)
    if (result.status === 'SUCCESS') {
      ElMessage.success(`已运行：成功通知 ${result.notifiedCount} / ${result.recipientCount} 人`)
    } else {
      ElMessage.error(`运行失败：${result.message}`)
    }
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  } finally {
    runningId.value = ''
  }
}

const runsVisible = ref(false)
const runsLoading = ref(false)
const runsRow = ref<SubscriptionView | null>(null)
const runs = ref<SubscriptionRunView[]>([])

async function openRuns(row: SubscriptionView): Promise<void> {
  runsRow.value = row
  runsVisible.value = true
  runsLoading.value = true
  runs.value = []
  try {
    const page = await listSubscriptionRuns(row.id, 1, 50)
    runs.value = page.list
  } catch {
    /* error toast handled by the request layer */
  } finally {
    runsLoading.value = false
  }
}

async function removeSubscription(row: SubscriptionView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认删除订阅「${row.subscriptionName}」？其调度任务也会被删除。`,
      '删除确认',
      {
        type: 'warning',
      },
    )
  } catch {
    return
  }
  try {
    await deleteSubscription(row.id)
    ElMessage.success('已删除')
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  }
}

onMounted(async () => {
  try {
    options.value = await getReportOptions()
  } catch {
    /* error toast handled by the request layer */
  }
  await refresh()
})
</script>

<template>
  <div class="report-subscription-page" data-testid="report-subscription-page">
    <div class="toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索订阅名称 / Cron"
        clearable
        style="width: 240px"
        data-testid="subscription-keyword"
        @keyup.enter="refresh"
      />
      <el-select
        v-model="targetTypeFilter"
        placeholder="目标类型"
        clearable
        style="width: 140px"
        data-testid="subscription-type-filter"
      >
        <el-option label="看板" value="DASHBOARD" />
        <el-option label="数据集" value="DATASET" />
      </el-select>
      <el-button data-testid="subscription-search" @click="refresh">查询</el-button>
      <div class="spacer" />
      <el-button
        v-auth="'rpt:subscription:create'"
        type="primary"
        data-testid="subscription-create"
        @click="openCreate"
        >新建订阅</el-button
      >
    </div>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadSubscriptions"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="report-subscription-table"
    >
      <template #target="{ row }">
        <el-tag size="small" :type="row.targetType === 'DASHBOARD' ? 'primary' : 'success'">
          {{ row.targetType === 'DASHBOARD' ? '看板' : '数据集' }}
        </el-tag>
        {{ row.targetName ?? row.targetId }}
      </template>
      <template #recipients="{ row }">{{ recipientSummary(row) }}</template>
      <template #channels="{ row }">
        <el-tag
          v-for="channel in row.channels"
          :key="channel"
          size="small"
          style="margin-right: 4px"
          >{{ channel }}</el-tag
        >
      </template>
      <template #enabled="{ row }">
        <el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{
          row.enabled ? '启用' : '停用'
        }}</el-tag>
      </template>
      <template #lastStatus="{ row }">
        <template v-if="row.lastStatus">
          <el-tag :type="row.lastStatus === 'SUCCESS' ? 'success' : 'danger'" size="small">{{
            row.lastStatus
          }}</el-tag>
          <div class="sub">{{ formatDateTime(row.lastRunAt) }}</div>
        </template>
        <span v-else class="sub">尚未运行</span>
      </template>
      <template #nextRunAt="{ row }">{{
        row.nextRunAt ? formatDateTime(row.nextRunAt) : '—'
      }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'rpt:subscription:run'"
          link
          type="primary"
          :loading="runningId === row.id"
          data-testid="sub-run"
          @click="runNow(row)"
          >立即运行</el-button
        >
        <el-button link type="primary" data-testid="sub-runs" @click="openRuns(row)"
          >运行记录</el-button
        >
        <el-button
          v-auth="'rpt:subscription:update'"
          link
          type="primary"
          data-testid="sub-edit"
          @click="openEdit(row)"
          >编辑</el-button
        >
        <el-button
          v-auth="'rpt:subscription:delete'"
          link
          type="danger"
          data-testid="sub-delete"
          @click="removeSubscription(row)"
          >删除</el-button
        >
      </template>
    </ProTable>

    <el-dialog
      v-model="editVisible"
      :title="editingId ? '编辑订阅' : '新建订阅'"
      width="760px"
      top="6vh"
      data-testid="subscription-edit-dialog"
    >
      <el-form label-width="110px">
        <el-form-item label="订阅名称" required>
          <el-input v-model="form.subscriptionName" maxlength="128" data-testid="sub-name-input" />
        </el-form-item>
        <el-form-item label="目标类型" required>
          <el-radio-group
            v-model="form.targetType"
            data-testid="sub-target-type"
            @change="onTargetTypeChange"
          >
            <el-radio-button value="DASHBOARD">看板</el-radio-button>
            <el-radio-button value="DATASET">数据集</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="订阅目标" required>
          <el-select
            v-model="form.targetId"
            filterable
            placeholder="选择目标"
            style="width: 340px"
            data-testid="sub-target-select"
          >
            <el-option
              v-for="item in targetOptions"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="Cron 频率" required>
          <div class="cron-row">
            <el-input
              v-model="form.cronExpression"
              placeholder="Spring 6 段 Cron，如 0 0 9 * * *"
              style="width: 280px"
              data-testid="sub-cron-input"
            />
            <el-select
              placeholder="常用预设"
              style="width: 210px"
              @change="(value: string) => (form.cronExpression = value)"
            >
              <el-option
                v-for="preset in cronPresets"
                :key="preset.value"
                :label="preset.label"
                :value="preset.value"
              />
            </el-select>
          </div>
        </el-form-item>
        <el-form-item label="通知通道" required>
          <el-checkbox-group v-model="form.channels">
            <el-checkbox value="SITE">站内信</el-checkbox>
            <el-checkbox value="EMAIL">邮件（Mock）</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="接收人" required>
          <div class="recipients">
            <div v-for="(recipient, index) in form.recipients" :key="index" class="recipient-row">
              <el-select
                v-model="recipient.type"
                style="width: 100px"
                :data-testid="`sub-recipient-type-${index}`"
              >
                <el-option label="用户" value="USER" />
                <el-option label="角色" value="ROLE" />
                <el-option label="邮箱" value="EMAIL" />
              </el-select>
              <el-select
                v-if="recipient.type === 'USER'"
                v-model="recipient.value"
                filterable
                placeholder="选择用户"
                style="width: 220px"
                :data-testid="`sub-recipient-user-${index}`"
              >
                <el-option
                  v-for="user in options.users"
                  :key="user.id"
                  :label="`${user.name} (#${user.id})`"
                  :value="user.id"
                />
              </el-select>
              <el-select
                v-else-if="recipient.type === 'ROLE'"
                v-model="recipient.value"
                filterable
                placeholder="选择角色"
                style="width: 220px"
              >
                <el-option
                  v-for="role in options.roles"
                  :key="role.id"
                  :label="role.name"
                  :value="role.id"
                />
              </el-select>
              <el-input
                v-else
                v-model="recipient.value"
                placeholder="邮箱地址"
                style="width: 240px"
              />
              <el-button link type="danger" @click="removeRecipient(index)">移除</el-button>
            </div>
            <el-button size="small" data-testid="sub-add-recipient" @click="addRecipient"
              >添加接收人</el-button
            >
          </div>
          <div class="hint">
            角色会在发送时解析为当前启用用户；邮箱优先匹配系统用户（走通知中心），未匹配的地址走
            Stage 7 Mock 邮件日志。
          </div>
        </el-form-item>
        <el-form-item v-if="form.targetType === 'DATASET'" label="数据集参数">
          <el-input
            v-model="form.paramsText"
            type="textarea"
            :rows="3"
            data-testid="sub-params-input"
          />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" data-testid="sub-enabled" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          data-testid="sub-save"
          @click="submitSubscription"
          >保存</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="runsVisible"
      :title="`运行记录 · ${runsRow?.subscriptionName ?? ''}`"
      width="880px"
      data-testid="subscription-runs-dialog"
    >
      <div v-loading="runsLoading">
        <el-table :data="runs" size="small" border data-testid="sub-runs-table">
          <el-table-column prop="createdAt" label="运行时间" width="180" />
          <el-table-column prop="triggerType" label="触发" width="100" />
          <el-table-column prop="status" label="状态" width="100" />
          <el-table-column label="接收/通知" width="110">
            <template #default="{ row }"
              >{{ row.recipientCount }} / {{ row.notifiedCount }}</template
            >
          </el-table-column>
          <el-table-column label="摘要 / 错误" min-width="280">
            <template #default="{ row }">{{ row.errorMessage || row.summary }}</template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!runsLoading && runs.length === 0" description="暂无运行记录" />
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.report-subscription-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
}
.spacer {
  flex: 1;
}
.sub {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 20px;
  margin-top: 4px;
}
.cron-row {
  display: flex;
  gap: 8px;
  align-items: center;
}
.recipients {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}
.recipient-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
</style>
