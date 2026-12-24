<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import ProTable from '../../../components/ProTable.vue'
import { downloadCrmJob, getCrmJob, listCrmJobErrors, listCrmJobs } from '../../../api/crm'
import { saveBlob } from '../../../utils/download'
import { formatDateTime, textOrDash } from '../../../utils/format'
import { notifySuccess } from '../../../utils/notify'
import type { ImportErrorView, JobQuery, JobView } from '../../../types/crm'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'CrmJobView' })

const route = useRoute()
const tableRef = ref()
const filters = reactive({ jobType: '', status: '' })
const latestJobs = ref<JobView[]>([])
const currentJobId = computed(() => String(route.query.jobId ?? ''))
const currentJob = ref<JobView | null>(null)

const columns: ProTableColumn[] = [
  { key: 'id', prop: 'id', label: '任务ID', minWidth: 170 },
  { key: 'jobType', label: '类型', width: 96, slotName: 'jobType' },
  { key: 'fileName', prop: 'fileName', label: '文件', minWidth: 180, slotName: 'fileName' },
  { key: 'status', label: '状态', width: 92, slotName: 'status' },
  { key: 'progress', label: '进度', width: 180, slotName: 'progress' },
  { key: 'processedRows', label: '处理/总数', width: 108, slotName: 'rows' },
  { key: 'successRows', label: '成功', width: 70 },
  { key: 'failedRows', label: '失败', width: 70 },
  { key: 'createdByName', prop: 'createdByName', label: '创建人', width: 110 },
  { key: 'createdAt', label: '创建时间', width: 160, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 180,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadJobs(query: ProTableQuery): Promise<ProTableResult<JobView>> {
  const params: JobQuery = {
    ...query,
    jobType: filters.jobType || undefined,
    status: filters.status || undefined,
  }
  return listCrmJobs(params).then((result) => {
    latestJobs.value = result.list
    return result
  })
}

async function refresh(): Promise<void> {
  await tableRef.value?.search()
}

async function loadCurrentJob(): Promise<void> {
  if (!currentJobId.value) {
    currentJob.value = null
    return
  }
  try {
    currentJob.value = await getCrmJob(currentJobId.value)
  } catch {
    currentJob.value = null
  }
}

// ------------------------------------------------------------------ errors dialog

const errorsVisible = ref(false)
const errorsLoading = ref(false)
const errorJob = ref<JobView | null>(null)
const errors = ref<ImportErrorView[]>([])
const errorTotal = ref(0)
const errorPage = ref(1)
const errorSize = 20

async function loadErrors(): Promise<void> {
  if (!errorJob.value) return
  errorsLoading.value = true
  try {
    const page = await listCrmJobErrors(errorJob.value.id, errorPage.value, errorSize)
    errors.value = page.list
    errorTotal.value = page.total
  } catch {
    errors.value = []
    errorTotal.value = 0
  } finally {
    errorsLoading.value = false
  }
}

async function openErrors(job: JobView): Promise<void> {
  errorJob.value = job
  errorPage.value = 1
  errorsVisible.value = true
  await loadErrors()
}

async function onErrorPageChange(page: number): Promise<void> {
  errorPage.value = page
  await loadErrors()
}

// ------------------------------------------------------------------ download

const downloadingId = ref('')

async function download(job: JobView): Promise<void> {
  if (downloadingId.value) return
  downloadingId.value = job.id
  try {
    const blob = await downloadCrmJob(job.id)
    saveBlob(blob, job.resultFileName ?? `crm-customers-${job.id}.xlsx`)
    notifySuccess('导出文件已开始下载')
  } catch {
    // error toast handled by http layer
  } finally {
    downloadingId.value = ''
  }
}

function isActive(job: JobView | null | undefined): boolean {
  return job?.status === 'PENDING' || job?.status === 'RUNNING'
}

let timer: ReturnType<typeof setInterval> | null = null

function schedulePoll(): void {
  if (timer) clearInterval(timer)
  timer = setInterval(() => {
    void loadCurrentJob()
    if (isActive(currentJob.value) || latestJobs.value.some((job) => isActive(job))) {
      void tableRef.value?.reload()
    }
  }, 1200)
}

watch(currentJobId, () => {
  void loadCurrentJob()
  void tableRef.value?.reload()
})

onMounted(() => {
  void loadCurrentJob()
  schedulePoll()
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
})
</script>

<template>
  <div class="admin-page crm-job-page">
    <header class="admin-page__head">
      <div>
        <h1>任务中心</h1>
        <p>客户导入/导出异步任务：查看进度、逐行错误明细，并下载导出结果。</p>
      </div>
    </header>

    <div v-if="currentJob" class="crm-current-job" data-testid="crm-current-job">
      <div class="crm-current-job__head">
        <span class="crm-current-job__title">当前任务 {{ currentJob.id }}</span>
        <el-tag v-if="currentJob.jobType === 'CUSTOMER_IMPORT'" size="small">客户导入</el-tag>
        <el-tag v-else size="small" type="warning">客户导出</el-tag>
        <DictTag dict-type="crm_job_status" :value="currentJob.status" />
        <span class="crm-current-job__file">{{
          textOrDash(currentJob.fileName ?? currentJob.resultFileName)
        }}</span>
        <span class="crm-current-job__spacer" />
        <el-button
          v-if="currentJob.jobType === 'CUSTOMER_EXPORT' && currentJob.status === 'SUCCESS'"
          size="small"
          type="primary"
          :loading="downloadingId === currentJob.id"
          data-testid="crm-current-job-download"
          @click="download(currentJob)"
        >
          下载导出文件
        </el-button>
        <el-button
          v-if="currentJob.jobType === 'CUSTOMER_IMPORT' && currentJob.failedRows > 0"
          size="small"
          data-testid="crm-current-job-errors"
          @click="openErrors(currentJob)"
        >
          错误明细（{{ currentJob.failedRows }}）
        </el-button>
      </div>
      <el-progress
        :percentage="currentJob.progress"
        :stroke-width="10"
        :status="
          currentJob.status === 'FAILED'
            ? 'exception'
            : currentJob.status === 'SUCCESS'
              ? 'success'
              : undefined
        "
        data-testid="crm-current-job-progress"
      />
      <div class="crm-current-job__stats">
        处理 {{ currentJob.processedRows }} / {{ currentJob.totalRows }} · 成功
        {{ currentJob.successRows }} · 失败 {{ currentJob.failedRows }} · 更新于
        {{ formatDateTime(currentJob.updatedAt) }}
      </div>
      <el-alert
        v-if="currentJob.errorMessage"
        type="error"
        :closable="false"
        :title="currentJob.errorMessage"
        data-testid="crm-current-job-error"
      />
    </div>

    <div class="crm-job-filters">
      <el-select
        v-model="filters.jobType"
        placeholder="全部类型"
        clearable
        style="width: 150px"
        data-testid="crm-job-type-filter"
      >
        <el-option label="客户导入" value="CUSTOMER_IMPORT" />
        <el-option label="客户导出" value="CUSTOMER_EXPORT" />
      </el-select>
      <DictSelect v-model="filters.status" dict-type="crm_job_status" placeholder="全部状态" />
      <el-button type="primary" data-testid="crm-job-search" @click="refresh">查询</el-button>
      <el-button data-testid="crm-job-refresh" @click="refresh">刷新</el-button>
    </div>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadJobs"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="crm-job-table"
    >
      <template #jobType="{ row }">
        <el-tag v-if="row.jobType === 'CUSTOMER_IMPORT'" size="small">客户导入</el-tag>
        <el-tag v-else size="small" type="warning">客户导出</el-tag>
      </template>
      <template #status="{ row }">
        <DictTag dict-type="crm_job_status" :value="row.status" />
      </template>
      <template #progress="{ row }">
        <el-progress
          :percentage="row.progress"
          :stroke-width="8"
          :status="
            row.status === 'FAILED' ? 'exception' : row.status === 'SUCCESS' ? 'success' : undefined
          "
        />
      </template>
      <template #rows="{ row }">{{ row.processedRows }} / {{ row.totalRows }}</template>
      <template #fileName="{ row }">{{ textOrDash(row.fileName ?? row.resultFileName) }}</template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-if="row.jobType === 'CUSTOMER_IMPORT'"
          link
          type="primary"
          data-testid="crm-job-errors"
          @click="openErrors(row)"
        >
          错误明细
        </el-button>
        <el-button
          v-if="row.jobType === 'CUSTOMER_EXPORT' && row.status === 'SUCCESS'"
          link
          type="primary"
          :loading="downloadingId === row.id"
          data-testid="crm-job-download"
          @click="download(row)"
        >
          下载
        </el-button>
        <el-button v-if="row.errorMessage" link type="danger" disabled :title="row.errorMessage">
          失败原因
        </el-button>
      </template>
    </ProTable>

    <el-dialog
      v-model="errorsVisible"
      title="导入错误明细"
      width="760px"
      data-testid="crm-job-errors-dialog"
    >
      <div class="crm-job-errors__head">
        <span>任务 {{ errorJob?.id }} · {{ errorJob?.fileName }}</span>
        <span>失败 {{ errorJob?.failedRows }} 行 / 共 {{ errorJob?.totalRows }} 行</span>
      </div>
      <el-table
        v-loading="errorsLoading"
        :data="errors"
        border
        size="small"
        data-testid="crm-job-errors-table"
      >
        <el-table-column prop="rowNo" label="Excel 行号" width="100" />
        <el-table-column prop="fieldName" label="字段" width="110" />
        <el-table-column prop="message" label="错误说明" min-width="230" />
        <el-table-column prop="rawRow" label="原始行摘要" min-width="230" show-overflow-tooltip />
      </el-table>
      <el-pagination
        v-if="errorTotal > errorSize"
        class="crm-job-errors__pager"
        layout="total, prev, pager, next"
        :total="errorTotal"
        :page-size="errorSize"
        :current-page="errorPage"
        @current-change="onErrorPageChange"
      />
      <template #footer>
        <el-button @click="errorsVisible = false">关闭</el-button>
      </template>
    </el-dialog>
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
  color: var(--app-text, #0f172a);
  font-size: 24px;
  letter-spacing: -0.02em;
}

.admin-page__head p {
  margin: 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.crm-current-job {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px 16px;
  margin-bottom: 14px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.crm-current-job__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.crm-current-job__title {
  font-weight: 600;
}

.crm-current-job__file {
  color: var(--app-text-muted, #64748b);
}

.crm-current-job__spacer {
  flex: 1 1 auto;
}

.crm-current-job__stats {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.crm-job-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.crm-job-errors__head {
  display: flex;
  justify-content: space-between;
  margin-bottom: 10px;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
}

.crm-job-errors__pager {
  margin-top: 10px;
  justify-content: flex-end;
}
</style>
