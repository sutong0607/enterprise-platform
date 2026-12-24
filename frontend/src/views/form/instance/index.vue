<script setup lang="ts">
import { reactive, ref } from 'vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import FormRenderer from '../../../components/FormRenderer.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import { getFormInstance, listFormInstances } from '../../../api/form'
import { formatDateTime } from '../../../utils/format'
import type { FormInstanceDetailView, FormInstanceView } from '../../../types/form'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'FormInstanceView' })

const tableRef = ref()
const searching = ref(false)

const filters = reactive({
  formKey: '',
  businessKey: '',
  keyword: '',
  status: '',
  mine: false,
  dateRange: [] as string[],
  fieldKey: '',
  fieldOp: 'eq',
  fieldValue: '',
  fieldValue2: '',
})

const fieldOpOptions = [
  { value: 'eq', label: '等于 eq' },
  { value: 'like', label: '包含 like' },
  { value: 'between', label: '区间 between' },
]

const columns: ProTableColumn[] = [
  { key: 'formName', label: '表单', minWidth: 200, slotName: 'form' },
  { key: 'businessKey', prop: 'businessKey', label: '业务键', minWidth: 170 },
  { key: 'status', label: '状态', width: 100, slotName: 'status' },
  { key: 'createdByName', label: '提交人', width: 120, slotName: 'createdBy' },
  { key: 'wfInstanceId', label: '流程实例', width: 190, slotName: 'wf' },
  { key: 'createdAt', label: '提交时间', width: 168, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 100,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadInstances(query: ProTableQuery): Promise<ProTableResult<FormInstanceView>> {
  return listFormInstances({
    page: query.page,
    size: query.size,
    formKey: filters.formKey.trim() || undefined,
    businessKey: filters.businessKey.trim() || undefined,
    keyword: filters.keyword.trim() || undefined,
    status: filters.status || undefined,
    mine: filters.mine || undefined,
    startTime: filters.dateRange[0] || undefined,
    endTime: filters.dateRange[1] || undefined,
    fieldKey: filters.fieldKey.trim() || undefined,
    fieldOp: filters.fieldKey.trim() ? filters.fieldOp : undefined,
    fieldValue: filters.fieldKey.trim() ? filters.fieldValue.trim() || undefined : undefined,
    fieldValue2:
      filters.fieldKey.trim() && filters.fieldOp === 'between' && filters.fieldValue2.trim()
        ? filters.fieldValue2.trim()
        : undefined,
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
  filters.formKey = ''
  filters.businessKey = ''
  filters.keyword = ''
  filters.status = ''
  filters.mine = false
  filters.dateRange = []
  filters.fieldKey = ''
  filters.fieldOp = 'eq'
  filters.fieldValue = ''
  filters.fieldValue2 = ''
  await handleSearch()
}

// ------------------------------------------------------------------ detail

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<FormInstanceDetailView | null>(null)
const showJson = ref(false)

async function openDetail(row: FormInstanceView): Promise<void> {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  showJson.value = false
  try {
    detail.value = await getFormInstance(row.id)
  } catch {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>表单实例</h1>
        <p>
          表单实例随流程发起创建；按
          formKey、时间、业务键与「可索引字段」（indexed=true）筛选。详情始终按实例记录的
          form_version schema 渲染。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="表单 key">
        <el-input
          v-model="filters.formKey"
          placeholder="formKey"
          clearable
          data-testid="form-instance-filter-key"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="业务键">
        <el-input v-model="filters.businessKey" placeholder="businessKey" clearable />
      </el-form-item>
      <el-form-item label="关键字">
        <el-input v-model="filters.keyword" placeholder="表单名 / 业务键 / key" clearable />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect
          v-model="filters.status"
          dict-type="form_instance_status"
          placeholder="全部"
          clearable
        />
      </el-form-item>
      <el-form-item label="只看我的">
        <el-switch v-model="filters.mine" data-testid="form-instance-mine" />
      </el-form-item>
      <el-form-item label="提交时间">
        <el-date-picker
          v-model="filters.dateRange"
          type="datetimerange"
          value-format="YYYY-MM-DD HH:mm:ss"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="width: 380px"
        />
      </el-form-item>
      <el-form-item label="关键字段">
        <el-input
          v-model="filters.fieldKey"
          placeholder="fieldKey（indexed=true）"
          clearable
          style="width: 180px"
          data-testid="form-instance-field-key"
        />
      </el-form-item>
      <el-form-item label="条件">
        <el-select v-model="filters.fieldOp" style="width: 130px">
          <el-option
            v-for="item in fieldOpOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="值">
        <el-input
          v-model="filters.fieldValue"
          placeholder="字段筛选值"
          clearable
          style="width: 160px"
          data-testid="form-instance-field-value"
        />
      </el-form-item>
      <el-form-item v-if="filters.fieldOp === 'between'" label="到">
        <el-input
          v-model="filters.fieldValue2"
          placeholder="区间上界"
          clearable
          style="width: 160px"
          data-testid="form-instance-field-value2"
        />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadInstances"
      row-key="id"
      data-testid="form-instance-table"
    >
      <template #toolbar>
        <el-button data-testid="form-instance-refresh" @click="handleSearch">刷新</el-button>
      </template>
      <template #form="{ row }">
        <div class="instance-form">
          <strong>{{ row.formName }}</strong>
          <span class="instance-form__meta">{{ row.formKey }} · v{{ row.formVersion }}</span>
        </div>
      </template>
      <template #status="{ row }">
        <DictTag dict-type="form_instance_status" :value="row.status" />
      </template>
      <template #createdBy="{ row }">{{ row.createdByName ?? row.createdBy }}</template>
      <template #wf="{ row }">
        <span v-if="row.wfInstanceId">{{ row.wfInstanceId }}</span>
        <span v-else>—</span>
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'form:instance:detail'"
          link
          type="primary"
          :data-testid="`form-instance-open-${row.id}`"
          @click="openDetail(row)"
        >
          详情
        </el-button>
      </template>
    </ProTable>

    <el-drawer
      v-model="detailVisible"
      title="表单实例详情"
      size="760px"
      :append-to-body="false"
      destroy-on-close
      data-testid="form-instance-detail-drawer"
    >
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <div v-else-if="detail" class="instance-detail" data-testid="form-instance-detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="表单">
            {{ detail.instance.formName }} ({{ detail.instance.formKey }})
          </el-descriptions-item>
          <el-descriptions-item label="版本"
            >v{{ detail.instance.formVersion }}</el-descriptions-item
          >
          <el-descriptions-item label="业务键">{{
            detail.instance.businessKey
          }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <DictTag dict-type="form_instance_status" :value="detail.instance.status" />
          </el-descriptions-item>
          <el-descriptions-item label="提交人">
            {{ detail.instance.createdByName ?? detail.instance.createdBy }}
          </el-descriptions-item>
          <el-descriptions-item label="提交时间">
            {{ formatDateTime(detail.instance.createdAt) }}
          </el-descriptions-item>
          <el-descriptions-item label="流程实例">
            {{ detail.instance.wfInstanceId ?? '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="实例 ID">{{ detail.instance.id }}</el-descriptions-item>
        </el-descriptions>

        <h4>表单数据（按 v{{ detail.instance.formVersion }} schema 只读渲染）</h4>
        <div data-testid="form-instance-renderer">
          <FormRenderer
            :schema="detail.schema"
            :layout="detail.layout"
            :model-value="detail.instance.data ?? {}"
            readonly
          />
        </div>

        <el-button link type="primary" @click="showJson = !showJson">
          {{ showJson ? '收起原始 JSON' : '查看原始 JSON' }}
        </el-button>
        <pre v-if="showJson" class="instance-detail__json">{{
          JSON.stringify(detail.instance.data ?? {}, null, 2)
        }}</pre>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.admin-page__head {
  margin-bottom: 12px;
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

.instance-form {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.instance-form__meta {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.instance-detail {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.instance-detail h4 {
  margin: 6px 0 0;
  font-size: 14px;
}

.instance-detail__json {
  margin: 0;
  padding: 10px;
  border-radius: 4px;
  background: var(--app-code-bg, #f8fafc);
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
