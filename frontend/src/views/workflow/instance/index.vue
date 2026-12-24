<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import { ElMessage, ElMessageBox } from 'element-plus'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import FormRenderer from '../../../components/FormRenderer.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import WorkflowInstanceDetail from '../components/WorkflowInstanceDetail.vue'
import { getFormDefinition, listFormDefinitions } from '../../../api/form'
import {
  getInstanceDetail,
  listDefinitions,
  listInstances,
  startInstance,
  withdrawInstance,
} from '../../../api/workflow'
import { useAuthStore } from '../../../stores/auth'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type {
  WorkflowDefinitionView,
  WorkflowInstanceDetailView,
  WorkflowInstanceView,
} from '../../../types/workflow'
import type { FormDefinitionView, FormLayoutModel, FormSchemaModel } from '../../../types/form'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'WorkflowInstanceView' })

const auth = useAuthStore()
const tableRef = ref()
const searching = ref(false)
const filters = reactive({
  status: '',
  defKey: '',
  keyword: '',
  mine: false,
  dateRange: [] as string[],
})

const columns: ProTableColumn[] = [
  { key: 'title', label: '流程标题', minWidth: 200, slotName: 'title' },
  { key: 'defKey', label: '流程定义', width: 160, slotName: 'def' },
  { key: 'businessKey', prop: 'businessKey', label: '业务键', minWidth: 170 },
  { key: 'status', label: '状态', width: 96, slotName: 'status' },
  { key: 'currentNodeName', label: '当前节点', width: 130, slotName: 'currentNode' },
  { key: 'startedByName', label: '发起人', width: 110, slotName: 'startedBy' },
  { key: 'startedAt', label: '发起时间', width: 168, slotName: 'startedAt' },
  { key: 'endedAt', label: '结束时间', width: 168, slotName: 'endedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 150,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadInstances(query: ProTableQuery): Promise<ProTableResult<WorkflowInstanceView>> {
  return listInstances({
    page: query.page,
    size: query.size,
    status: filters.status || undefined,
    defKey: filters.defKey.trim() || undefined,
    keyword: filters.keyword.trim() || undefined,
    mine: filters.mine || undefined,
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
  filters.status = ''
  filters.defKey = ''
  filters.keyword = ''
  filters.mine = false
  filters.dateRange = []
  await handleSearch()
}

// ------------------------------------------------------------------ start dialog

const startVisible = ref(false)
const starting = ref(false)
const startFormRef = ref<FormInstance>()
const activeDefinitions = ref<WorkflowDefinitionView[]>([])
const startForm = reactive({
  defKey: '',
  title: '',
  businessKey: '',
  businessType: '',
  formKey: '',
  formDataText: '{}',
  variablesText: '{}',
})
const startRules: FormRules = {
  defKey: [{ required: true, message: '请选择或输入流程定义 key', trigger: 'change' }],
  businessKey: [{ required: true, message: 'businessKey 不能为空', trigger: 'blur' }],
}

const activeForms = ref<FormDefinitionView[]>([])
const startFormSchema = ref<FormSchemaModel | null>(null)
const startFormLayout = ref<FormLayoutModel | null>(null)
const startFormModel = ref<Record<string, unknown>>({})
const startFormRendererRef = ref<InstanceType<typeof FormRenderer> | null>(null)
const startFormLoading = ref(false)

async function loadActiveDefinitions(): Promise<void> {
  try {
    const result = await listDefinitions({ page: 1, size: 100, status: 'ACTIVE' })
    activeDefinitions.value = result.list ?? []
  } catch {
    activeDefinitions.value = []
  }
  try {
    const forms = await listFormDefinitions({ page: 1, size: 100, status: 'ACTIVE' })
    activeForms.value = forms.list ?? []
  } catch {
    activeForms.value = []
  }
}

async function onStartFormChange(formKey?: string): Promise<void> {
  startFormSchema.value = null
  startFormLayout.value = null
  startFormModel.value = {}
  if (!formKey) return
  const form = activeForms.value.find((item) => item.formKey === formKey)
  if (!form) return
  startFormLoading.value = true
  try {
    const detail = await getFormDefinition(form.id)
    startFormSchema.value = detail.schema
    startFormLayout.value = detail.layout
  } catch {
    startFormSchema.value = null
    startFormLayout.value = null
  } finally {
    startFormLoading.value = false
  }
}

function openStart(): void {
  startForm.defKey = ''
  startForm.title = ''
  startForm.businessKey = ''
  startForm.businessType = ''
  startForm.formKey = ''
  startForm.formDataText = '{}'
  startForm.variablesText = '{}'
  startFormSchema.value = null
  startFormLayout.value = null
  startFormModel.value = {}
  startVisible.value = true
  void loadActiveDefinitions()
  void nextTick(() => startFormRef.value?.clearValidate())
}

function parseJsonObject(text: string, label: string): Record<string, unknown> | null {
  const value = text.trim()
  if (!value) return {}
  try {
    const parsed: unknown = JSON.parse(value)
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      ElMessage.error(`${label} 必须是 JSON 对象`)
      return null
    }
    return parsed as Record<string, unknown>
  } catch {
    ElMessage.error(`${label} 不是合法 JSON`)
    return null
  }
}

async function submitStart(): Promise<void> {
  if (starting.value || !startFormRef.value) return
  const valid = await startFormRef.value.validate().catch(() => false)
  if (!valid) return
  let formData: Record<string, unknown> | null
  if (startForm.formKey) {
    const result = startFormRendererRef.value?.validate()
    if (!result) {
      ElMessage.error('表单尚未渲染完成，请稍后重试')
      return
    }
    if (!result.valid) {
      ElMessage.error(result.message)
      return
    }
    formData = result.data
  } else {
    formData = parseJsonObject(startForm.formDataText, '表单数据')
    if (formData === null) return
  }
  const variables = parseJsonObject(startForm.variablesText, '流程变量')
  if (variables === null) return
  starting.value = true
  try {
    const detail = await startInstance({
      defKey: startForm.defKey.trim(),
      businessKey: startForm.businessKey.trim(),
      title: startForm.title.trim() || undefined,
      businessType: startForm.businessType.trim() || undefined,
      formKey: startForm.formKey || undefined,
      formData,
      variables,
    })
    startVisible.value = false
    notifySuccess('流程已发起')
    await tableRef.value?.search()
    openDetailById(detail.instance.id, detail)
  } catch {
    // The http layer already shows the backend message.
  } finally {
    starting.value = false
  }
}

// ------------------------------------------------------------------ detail / withdraw

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<WorkflowInstanceDetailView | null>(null)

const canWithdraw = computed(
  () =>
    detail.value?.instance.status === 'RUNNING' &&
    detail.value?.instance.startedBy === auth.user?.id,
)

async function openDetail(row: WorkflowInstanceView): Promise<void> {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getInstanceDetail(row.id)
  } finally {
    detailLoading.value = false
  }
}

function openDetailById(id: string, initial?: WorkflowInstanceDetailView): void {
  detailVisible.value = true
  if (initial) {
    detail.value = initial
    detailLoading.value = false
    return
  }
  detailLoading.value = true
  void getInstanceDetail(id)
    .then((value) => {
      detail.value = value
    })
    .catch(() => {
      detailVisible.value = false
    })
    .finally(() => {
      detailLoading.value = false
    })
}

async function withdrawCurrent(): Promise<void> {
  const instance = detail.value?.instance
  if (!instance) return
  let comment: string
  try {
    const result = (await ElMessageBox.prompt('撤回原因（可选）', '撤回流程', {
      inputType: 'textarea',
      inputValue: '',
      confirmButtonText: '撤回',
      cancelButtonText: '取消',
    })) as { value?: string }
    comment = String(result?.value ?? '')
  } catch {
    return
  }
  try {
    detail.value = await withdrawInstance(instance.id, comment)
    notifySuccess('流程已撤回')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

onMounted(() => {
  // Nothing else: ProTable loads the first page automatically.
})
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>流程实例</h1>
        <p>
          查看流程实例状态、当前节点与流转时间线；发起 ACTIVE 流程定义，可配置表单数据与流程变量。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="workflow_status" placeholder="全部" />
      </el-form-item>
      <el-form-item label="定义 key">
        <el-input
          v-model="filters.defKey"
          placeholder="例如 leave"
          clearable
          data-testid="instance-def-key"
        />
      </el-form-item>
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="流程标题 / 业务键"
          clearable
          data-testid="instance-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="我发起的">
        <el-checkbox v-model="filters.mine" data-testid="instance-mine">仅看我发起的</el-checkbox>
      </el-form-item>
      <template #advanced>
        <el-form-item label="发起时间">
          <el-date-picker
            v-model="filters.dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="YYYY-MM-DD HH:mm:ss"
            data-testid="instance-date-range"
          />
        </el-form-item>
      </template>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadInstances"
      row-key="id"
      data-testid="instance-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'workflow:instance:start'"
          type="primary"
          data-testid="instance-start"
          @click="openStart"
        >
          发起流程
        </el-button>
        <el-button data-testid="instance-refresh" @click="handleSearch">刷新</el-button>
      </template>
      <template #title="{ row }">{{ row.title }}</template>
      <template #def="{ row }"
        >{{ row.defKey }} <span class="instance-muted">v{{ row.defVersion }}</span></template
      >
      <template #status="{ row }">
        <DictTag dict-type="workflow_status" :value="row.status" />
      </template>
      <template #currentNode="{ row }">{{ row.currentNodeName ?? '—' }}</template>
      <template #startedBy="{ row }">{{ row.startedByName ?? row.startedBy }}</template>
      <template #startedAt="{ row }">{{ formatDateTime(row.startedAt) }}</template>
      <template #endedAt="{ row }">{{ formatDateTime(row.endedAt) }}</template>
      <template #actions="{ row }">
        <el-button
          link
          type="primary"
          :data-testid="`instance-open-${row.id}`"
          @click="openDetail(row)"
        >
          查看详情
        </el-button>
      </template>
    </ProTable>

    <EditDialog
      v-model="startVisible"
      title="发起流程"
      :submitting="starting"
      width="860px"
      confirm-text="发起"
      @confirm="submitStart"
    >
      <el-form ref="startFormRef" :model="startForm" :rules="startRules" label-width="100px">
        <el-form-item label="流程定义" prop="defKey">
          <el-select
            v-model="startForm.defKey"
            filterable
            allow-create
            placeholder="选择或输入 ACTIVE 定义的 defKey"
            data-testid="start-def-key"
            style="width: 100%"
          >
            <el-option
              v-for="def in activeDefinitions"
              :key="def.id"
              :label="`${def.defName}（${def.defKey} v${def.defVersion}）`"
              :value="def.defKey"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="流程标题">
          <el-input
            v-model="startForm.title"
            maxlength="255"
            placeholder="默认使用定义名称"
            data-testid="start-title"
          />
        </el-form-item>
        <el-form-item label="businessKey" prop="businessKey">
          <el-input
            v-model="startForm.businessKey"
            maxlength="128"
            placeholder="业务唯一键（同 defKey 幂等）"
            data-testid="start-business-key"
          />
        </el-form-item>
        <el-form-item label="业务类型">
          <el-input v-model="startForm.businessType" maxlength="64" placeholder="例如 LEAVE" />
        </el-form-item>
        <el-form-item label="绑定表单">
          <el-select
            v-model="startForm.formKey"
            clearable
            filterable
            placeholder="可选：选择 ACTIVE 表单，按 schema 动态渲染"
            style="width: 100%"
            data-testid="start-form-key"
            @change="onStartFormChange"
          >
            <el-option
              v-for="form in activeForms"
              :key="form.id"
              :label="`${form.formName}（${form.formKey} v${form.formVersion}）`"
              :value="form.formKey"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="startForm.formKey" label="表单内容">
          <div v-loading="startFormLoading" style="width: 100%" data-testid="start-form-renderer">
            <FormRenderer
              v-if="startFormSchema"
              ref="startFormRendererRef"
              v-model="startFormModel"
              :schema="startFormSchema"
              :layout="startFormLayout"
            />
            <el-empty v-else :image-size="50" description="表单加载中…" />
          </div>
        </el-form-item>
        <el-form-item v-else label="表单数据">
          <el-input
            v-model="startForm.formDataText"
            type="textarea"
            :rows="4"
            data-testid="start-form-data"
            placeholder='JSON 对象，例如 {"amount": 5000}'
          />
        </el-form-item>
        <el-form-item label="流程变量">
          <el-input
            v-model="startForm.variablesText"
            type="textarea"
            :rows="3"
            data-testid="start-variables"
            placeholder="JSON 对象，参与条件网关表达式；同名时变量覆盖表单字段"
          />
        </el-form-item>
      </el-form>
    </EditDialog>

    <el-drawer
      v-model="detailVisible"
      title="流程详情"
      size="780px"
      :append-to-body="false"
      destroy-on-close
      data-testid="instance-detail-drawer"
    >
      <div class="instance-actions">
        <el-button
          v-if="canWithdraw"
          v-auth="'workflow:instance:cancel'"
          type="warning"
          plain
          data-testid="instance-withdraw"
          @click="withdrawCurrent"
        >
          撤回流程
        </el-button>
      </div>
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <WorkflowInstanceDetail v-else :detail="detail" />
    </el-drawer>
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

.instance-muted {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.instance-actions {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;
}
</style>
