<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import { ElMessage, ElMessageBox } from 'element-plus'
import { VideoPlay, View } from '@element-plus/icons-vue'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  createJob,
  deleteJob,
  executeJob,
  listJobLogs,
  listJobs,
  retryJobLog,
  updateJob,
} from '../../../api/message'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime, formatDuration } from '../../../utils/format'
import type { JobLogView, JobSavePayload, JobView } from '../../../types/ops'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'OpsJobView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({ keyword: '', status: '' })

const handlers = ['system.heartbeat', 'system.flaky']

const columns: ProTableColumn[] = [
  { key: 'jobName', prop: 'jobName', label: '任务名称', minWidth: 160 },
  { key: 'jobGroup', prop: 'jobGroup', label: '分组', width: 100 },
  { key: 'invokeTarget', prop: 'invokeTarget', label: '调用目标', minWidth: 170 },
  { key: 'cronExpression', prop: 'cronExpression', label: 'Cron', width: 140 },
  { key: 'status', label: '状态', width: 84, slotName: 'status' },
  { key: 'retryCount', prop: 'retryCount', label: '自动重试', width: 92 },
  { key: 'lastRunAt', label: '上次执行', width: 168, slotName: 'lastRunAt' },
  {
    key: 'actions',
    label: '操作',
    width: 260,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadJobs(query: ProTableQuery): Promise<ProTableResult<JobView>> {
  return listJobs({
    ...query,
    keyword: filters.keyword.trim() || undefined,
    status: filters.status || undefined,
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
  filters.keyword = ''
  filters.status = ''
  await handleSearch()
}

// ------------------------------------------------------------------ create / edit

const dialogVisible = ref(false)
const dialogTitle = ref('新增任务')
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  jobName: '',
  jobGroup: 'DEFAULT',
  invokeTarget: 'system.heartbeat',
  cronExpression: '0 0 3 * * *',
  concurrentFlag: 1,
  status: 0,
  retryCount: 0,
  retryIntervalSeconds: 0,
  remark: '',
})

const rules: FormRules = {
  jobName: [{ required: true, message: '任务名称不能为空', trigger: 'blur' }],
  invokeTarget: [{ required: true, message: '调用目标不能为空', trigger: 'blur' }],
  cronExpression: [{ required: true, message: 'Cron 表达式不能为空', trigger: 'blur' }],
}

function resetForm(row?: JobView): void {
  form.jobName = row?.jobName ?? ''
  form.jobGroup = row?.jobGroup ?? 'DEFAULT'
  form.invokeTarget = row?.invokeTarget ?? 'system.heartbeat'
  form.cronExpression = row?.cronExpression ?? '0 0 3 * * *'
  form.concurrentFlag = row?.concurrentFlag ?? 1
  form.status = row?.status ?? 0
  form.retryCount = row?.retryCount ?? 0
  form.retryIntervalSeconds = row?.retryIntervalSeconds ?? 0
  form.remark = row?.remark ?? ''
}

function openCreate(): void {
  editingId.value = null
  dialogTitle.value = '新增任务'
  resetForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: JobView): void {
  editingId.value = row.id
  dialogTitle.value = '编辑任务'
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveJob(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: JobSavePayload = {
      jobName: form.jobName.trim(),
      jobGroup: form.jobGroup.trim() || 'DEFAULT',
      invokeTarget: form.invokeTarget.trim(),
      cronExpression: form.cronExpression.trim(),
      concurrentFlag: form.concurrentFlag,
      status: form.status,
      retryCount: Number(form.retryCount),
      retryIntervalSeconds: Number(form.retryIntervalSeconds),
      remark: form.remark,
    }
    if (editingId.value) {
      await updateJob(editingId.value, payload)
      notifySuccess('任务已更新')
    } else {
      await createJob(payload)
      notifySuccess('任务已创建')
    }
    dialogVisible.value = false
    await tableRef.value?.search()
  } catch {
    // The http layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

async function removeJob(row: JobView): Promise<void> {
  try {
    await deleteJob(row.id)
    notifySuccess('任务已删除')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

// ------------------------------------------------------------------ execute / logs

async function runJob(row: JobView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确定立即执行任务「${row.jobName}」吗？执行结果会写入 sys_job_log。`,
      '手动执行任务',
      { type: 'warning', confirmButtonText: '执行', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    const log = await executeJob(row.id)
    if (log.success === 1) {
      ElMessage.success(`执行成功（第 ${log.attempt} 次尝试）`)
    } else {
      ElMessage.warning(`执行失败（第 ${log.attempt} 次尝试）：${log.message ?? ''}`)
    }
    await tableRef.value?.reload()
    if (logsVisible.value && logJob.value?.id === row.id) await loadLogs(1)
  } catch {
    // The http layer already shows the backend message.
  }
}

const logsVisible = ref(false)
const logJob = ref<JobView | null>(null)
const logs = ref<JobLogView[]>([])
const logsLoading = ref(false)
const logsPage = ref(1)
const logsSize = ref(10)
const logsTotal = ref(0)

async function loadLogs(page = logsPage.value): Promise<void> {
  if (!logJob.value) return
  logsLoading.value = true
  try {
    const result = await listJobLogs({ page, size: logsSize.value, jobId: logJob.value.id })
    logs.value = result.list ?? []
    logsTotal.value = result.total ?? 0
    logsPage.value = result.page ?? page
  } catch {
    logs.value = []
  } finally {
    logsLoading.value = false
  }
}

function openLogs(row: JobView): void {
  logJob.value = row
  logsVisible.value = true
  void loadLogs(1)
}

async function retryLog(log: JobLogView): Promise<void> {
  try {
    const next = await retryJobLog(log.id)
    if (next.success === 1) ElMessage.success('重试成功')
    else ElMessage.warning(`重试仍失败：${next.message ?? ''}`)
    await loadLogs()
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

function closeLogs(): void {
  logsVisible.value = false
  logJob.value = null
  logs.value = []
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>定时任务</h1>
        <p>
          轻量调度器：启用任务按 Cron 自动执行；支持手动触发、失败重试与 sys_job_log
          执行日志（重试次数 0~5）。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="任务名称 / 调用目标"
          clearable
          data-testid="job-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="user_status" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadJobs"
      row-key="id"
      data-testid="job-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'ops:job:create'"
          type="primary"
          data-testid="job-create"
          @click="openCreate"
        >
          新增任务
        </el-button>
        <el-button data-testid="job-refresh" @click="tableRef?.reload()">刷新</el-button>
      </template>
      <template #status="{ row }">
        <DictTag dict-type="user_status" :value="row.status" />
      </template>
      <template #lastRunAt="{ row }">{{ formatDateTime(row.lastRunAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'ops:job:execute'"
          link
          type="primary"
          :icon="VideoPlay"
          :data-testid="`job-execute-${row.id}`"
          @click="runJob(row)"
        >
          执行
        </el-button>
        <el-button
          v-auth="'ops:job:log'"
          link
          type="primary"
          :icon="View"
          :data-testid="`job-logs-${row.id}`"
          @click="openLogs(row)"
        >
          日志
        </el-button>
        <el-button
          v-auth="'ops:job:update'"
          link
          type="primary"
          :data-testid="`job-edit-${row.id}`"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <ConfirmDelete
          v-auth="'ops:job:delete'"
          link
          :data-testid="`job-delete-${row.id}`"
          :message="`确定删除任务「${row.jobName}」吗？`"
          @confirm="removeJob(row)"
        />
      </template>
    </ProTable>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="660px"
      @confirm="saveJob"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="任务名称" prop="jobName">
          <el-input v-model="form.jobName" maxlength="128" data-testid="job-form-name" />
        </el-form-item>
        <el-form-item label="任务分组">
          <el-input v-model="form.jobGroup" maxlength="64" />
        </el-form-item>
        <el-form-item label="调用目标" prop="invokeTarget">
          <el-select
            v-model="form.invokeTarget"
            filterable
            allow-create
            data-testid="job-form-target"
            style="width: 100%"
          >
            <el-option v-for="name in handlers" :key="name" :label="name" :value="name" />
          </el-select>
        </el-form-item>
        <el-form-item label="Cron 表达式" prop="cronExpression">
          <el-input
            v-model="form.cronExpression"
            placeholder="Spring 6 段 Cron，如 0 0 3 * * *"
            maxlength="128"
            data-testid="job-form-cron"
          />
        </el-form-item>
        <el-form-item label="自动重试次数">
          <el-input-number v-model="form.retryCount" :min="0" :max="5" />
          <span class="job-form-hint">失败后自动重试（0~5）</span>
        </el-form-item>
        <el-form-item label="重试间隔（秒）">
          <el-input-number v-model="form.retryIntervalSeconds" :min="0" :max="3600" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="允许并发">
          <el-switch v-model="form.concurrentFlag" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" maxlength="500" />
        </el-form-item>
      </el-form>
    </EditDialog>

    <el-dialog
      v-model="logsVisible"
      :title="`执行日志 · ${logJob?.jobName ?? ''}`"
      width="920px"
      @closed="closeLogs"
    >
      <div class="job-logs-toolbar">
        <el-button data-testid="job-logs-refresh" @click="loadLogs()">刷新日志</el-button>
      </div>
      <el-table v-loading="logsLoading" :data="logs" row-key="id" data-testid="job-log-table">
        <el-table-column label="时间" width="178">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="attempt" label="尝试" width="70" />
        <el-table-column prop="triggerType" label="触发方式" width="104" />
        <el-table-column label="结果" width="84">
          <template #default="{ row }">
            <DictTag dict-type="log_result" :value="row.success" />
          </template>
        </el-table-column>
        <el-table-column prop="message" label="信息" min-width="220" />
        <el-table-column label="耗时" width="100">
          <template #default="{ row }">{{ formatDuration(Number(row.durationMs)) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="96">
          <template #default="{ row }">
            <el-button
              v-if="row.success === 0"
              v-auth="'ops:job:execute'"
              link
              type="primary"
              :data-testid="`job-log-retry-${row.id}`"
              @click="retryLog(row)"
            >
              重试
            </el-button>
            <span v-else>—</span>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="logsPage"
        :page-size="logsSize"
        :total="logsTotal"
        layout="total, prev, pager, next"
        class="job-logs-pagination"
        @current-change="loadLogs"
      />
    </el-dialog>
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

.job-form-hint {
  margin-left: 10px;
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.job-logs-toolbar {
  margin-bottom: 10px;
}

.job-logs-pagination {
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
