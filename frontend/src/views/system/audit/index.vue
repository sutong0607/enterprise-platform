<script setup lang="ts">
import { reactive, ref } from 'vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import { exportAuditLogs, listAuditLogs } from '../../../api/system'
import { saveBlob, timestampForFile } from '../../../utils/download'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime, formatDuration } from '../../../utils/format'
import type { AuditLogView } from '../../../types/system'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'SystemAuditView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({
  module: '',
  username: '',
  userId: '',
  success: '',
  dateRange: [] as string[],
})

const columns: ProTableColumn[] = [
  {
    key: 'createdAt',
    prop: 'createdAt',
    label: '操作时间',
    width: 172,
    sortable: true,
    slotName: 'createdAt',
  },
  { key: 'username', prop: 'username', label: '操作人', width: 128 },
  { key: 'module', prop: 'module', label: '模块', width: 112, sortable: true },
  { key: 'action', prop: 'action', label: '动作', minWidth: 160 },
  { key: 'resource', prop: 'resource', label: '资源', minWidth: 130 },
  { key: 'success', label: '结果', width: 88, slotName: 'success' },
  {
    key: 'durationMs',
    prop: 'durationMs',
    label: '耗时',
    width: 100,
    sortable: true,
    slotName: 'duration',
  },
  { key: 'ip', prop: 'ip', label: 'IP', width: 132 },
  { key: 'requestUri', prop: 'requestUri', label: '请求地址', minWidth: 190 },
  { key: 'traceId', prop: 'traceId', label: 'traceId', minWidth: 190 },
]

function loadLogs(query: ProTableQuery): Promise<ProTableResult<AuditLogView>> {
  return listAuditLogs({
    ...query,
    module: filters.module.trim() || undefined,
    username: filters.username.trim() || undefined,
    userId: filters.userId.trim() || undefined,
    success: filters.success || undefined,
    startTime: filters.dateRange[0] || undefined,
    endTime: filters.dateRange[1] || undefined,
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
  filters.module = ''
  filters.username = ''
  filters.userId = ''
  filters.success = ''
  filters.dateRange = []
  await handleSearch()
}

function refresh(): void {
  void tableRef.value?.reload()
}

const exporting = ref(false)

async function handleExport(): Promise<void> {
  if (exporting.value) return
  exporting.value = true
  try {
    const blob = await exportAuditLogs({
      page: 1,
      size: 10,
      module: filters.module.trim() || undefined,
      username: filters.username.trim() || undefined,
      userId: filters.userId.trim() || undefined,
      success: filters.success || undefined,
      startTime: filters.dateRange[0] || undefined,
      endTime: filters.dateRange[1] || undefined,
    })
    saveBlob(blob, `audit-logs-${timestampForFile()}.xlsx`)
    notifySuccess('审计日志导出已开始下载')
  } catch {
    // The http layer already shows the error toast.
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>审计日志</h1>
        <p>
          只读查询 sys_audit_log，可按模块、用户、结果与时间范围筛选；支持按当前筛选条件导出脱敏
          Excel。
        </p>
      </div>
      <el-tag type="info" effect="plain" round>只读</el-tag>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="模块">
        <el-input
          v-model="filters.module"
          placeholder="模块，如 system"
          clearable
          maxlength="64"
          data-testid="audit-module"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="用户名">
        <el-input
          v-model="filters.username"
          placeholder="操作人用户名"
          clearable
          maxlength="64"
          data-testid="audit-username"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="结果">
        <DictSelect v-model="filters.success" dict-type="log_result" placeholder="全部" />
      </el-form-item>
      <template #advanced>
        <el-form-item label="用户 ID">
          <el-input
            v-model="filters.userId"
            placeholder="操作人数字 ID"
            clearable
            maxlength="32"
            data-testid="audit-user-id"
          />
        </el-form-item>
        <el-form-item label="时间范围">
          <el-date-picker
            v-model="filters.dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="YYYY-MM-DD HH:mm:ss"
            :clearable="true"
            data-testid="audit-date-range"
          />
        </el-form-item>
      </template>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadLogs"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="audit-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'system:audit:export'"
          type="primary"
          :loading="exporting"
          data-testid="audit-export"
          @click="handleExport"
        >
          导出 Excel
        </el-button>
        <el-button data-testid="audit-refresh" @click="refresh">刷新</el-button>
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #success="{ row }">
        <DictTag dict-type="log_result" :value="row.success" />
      </template>
      <template #duration="{ row }">{{ formatDuration(row.durationMs) }}</template>
    </ProTable>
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
</style>
