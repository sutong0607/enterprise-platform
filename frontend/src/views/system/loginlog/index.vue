<script setup lang="ts">
import { reactive, ref } from 'vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import { exportLoginLogs, listLoginLogs } from '../../../api/system'
import { saveBlob, timestampForFile } from '../../../utils/download'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type { LoginLogView } from '../../../types/system'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'SystemLoginLogView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({
  username: '',
  success: '',
  loginType: '',
  dateRange: [] as string[],
})

const columns: ProTableColumn[] = [
  {
    key: 'createdAt',
    prop: 'createdAt',
    label: '登录时间',
    width: 175,
    sortable: true,
    slotName: 'createdAt',
  },
  { key: 'username', prop: 'username', label: '用户名', width: 160, sortable: true },
  { key: 'userId', prop: 'userId', label: '用户 ID', width: 178 },
  { key: 'loginType', prop: 'loginType', label: '登录方式', width: 110 },
  { key: 'success', label: '结果', width: 84, slotName: 'success' },
  { key: 'message', prop: 'message', label: '提示信息', minWidth: 180 },
  { key: 'ip', prop: 'ip', label: 'IP', width: 132 },
  { key: 'userAgent', prop: 'userAgent', label: 'User-Agent', minWidth: 200 },
]

function loadLogs(query: ProTableQuery): Promise<ProTableResult<LoginLogView>> {
  return listLoginLogs({
    ...query,
    username: filters.username.trim() || undefined,
    success: filters.success || undefined,
    loginType: filters.loginType.trim() || undefined,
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
  filters.username = ''
  filters.success = ''
  filters.loginType = ''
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
    const blob = await exportLoginLogs({
      page: 1,
      size: 10,
      username: filters.username.trim() || undefined,
      success: filters.success || undefined,
      loginType: filters.loginType || undefined,
      startTime: filters.dateRange[0] || undefined,
      endTime: filters.dateRange[1] || undefined,
    })
    saveBlob(blob, `login-logs-${timestampForFile()}.xlsx`)
    notifySuccess('登录日志导出已开始下载')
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
        <h1>登录日志</h1>
        <p>
          只读查询 sys_login_log，可按用户名、结果、方式与时间范围筛选；支持按当前筛选条件导出脱敏
          Excel。
        </p>
      </div>
      <el-tag type="info" effect="plain" round>只读</el-tag>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="用户名">
        <el-input
          v-model="filters.username"
          placeholder="登录用户名"
          clearable
          maxlength="64"
          data-testid="loginlog-username"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="结果">
        <DictSelect v-model="filters.success" dict-type="log_result" placeholder="全部" />
      </el-form-item>
      <template #advanced>
        <el-form-item label="登录方式">
          <el-input
            v-model="filters.loginType"
            placeholder="如 PASSWORD"
            clearable
            maxlength="32"
            data-testid="loginlog-type"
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
            data-testid="loginlog-date-range"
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
      data-testid="loginlog-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'system:loginlog:export'"
          type="primary"
          :loading="exporting"
          data-testid="loginlog-export"
          @click="handleExport"
        >
          导出 Excel
        </el-button>
        <el-button data-testid="loginlog-refresh" @click="refresh">刷新</el-button>
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #success="{ row }">
        <DictTag dict-type="log_result" :value="row.success" />
      </template>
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
