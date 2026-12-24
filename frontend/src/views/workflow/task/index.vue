<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import DictTag from '../../../components/DictTag.vue'
import FormRenderer from '../../../components/FormRenderer.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import WorkflowInstanceDetail from '../components/WorkflowInstanceDetail.vue'
import {
  addSignTask,
  approveTask,
  getInstanceDetail,
  getTaskCounts,
  listDoneTasks,
  listTodoTasks,
  rejectTask,
  transferTask,
  updateTaskFormData,
  withdrawTask,
} from '../../../api/workflow'
import { useAuthStore } from '../../../stores/auth'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type { WorkflowInstanceDetailView, WorkflowTaskView } from '../../../types/workflow'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'WorkflowTaskView' })

const auth = useAuthStore()
const tableRef = ref()
const searching = ref(false)
const tab = ref<'todo' | 'done'>('todo')
const filters = reactive({ keyword: '' })
const counts = reactive({ todo: 0, done: 0 })

const columns: ProTableColumn[] = [
  { key: 'instanceTitle', label: '流程标题', minWidth: 200, slotName: 'title' },
  { key: 'nodeName', prop: 'nodeName', label: '审批节点', width: 140 },
  { key: 'assigneeName', label: '处理人', width: 120, slotName: 'assignee' },
  { key: 'assigneeType', label: '任务来源', width: 110, slotName: 'origin' },
  { key: 'approveMode', label: '方式', width: 80, slotName: 'mode' },
  { key: 'status', label: '任务状态', width: 100, slotName: 'status' },
  { key: 'createdAt', label: '创建时间', width: 168, slotName: 'createdAt' },
  { key: 'dueAt', label: '到期时间', width: 168, slotName: 'dueAt' },
  {
    key: 'actions',
    label: '操作',
    width: 110,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

const originLabels: Record<string, string> = {
  USER: '指定人',
  ROLE: '角色',
  DEPT_LEADER: '部门负责人',
  STARTER_MANAGER: '发起人上级',
  FORM_FIELD: '表单字段',
  ADD_SIGN: '后加签',
  TRANSFER: '转交',
}

function loadTasks(query: ProTableQuery): Promise<ProTableResult<WorkflowTaskView>> {
  if (tab.value === 'todo') {
    return listTodoTasks({
      page: query.page,
      size: query.size,
      keyword: filters.keyword.trim() || undefined,
    })
  }
  return listDoneTasks({
    page: query.page,
    size: query.size,
    keyword: filters.keyword.trim() || undefined,
  })
}

async function refreshCounts(): Promise<void> {
  try {
    const value = await getTaskCounts()
    counts.todo = Number(value.todo) || 0
    counts.done = Number(value.done) || 0
  } catch {
    // The http layer already shows the error toast.
  }
}

async function handleSearch(): Promise<void> {
  searching.value = true
  try {
    await tableRef.value?.search()
    await refreshCounts()
  } finally {
    searching.value = false
  }
}

async function handleReset(): Promise<void> {
  filters.keyword = ''
  await handleSearch()
}

async function switchTab(next: 'todo' | 'done'): Promise<void> {
  if (tab.value === next) return
  tab.value = next
  await handleSearch()
}

// ------------------------------------------------------------------ detail + actions

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<WorkflowInstanceDetailView | null>(null)
const activeTask = ref<WorkflowTaskView | null>(null)

const canAct = computed(
  () =>
    detail.value?.instance.status === 'RUNNING' &&
    activeTask.value?.status === 'PENDING' &&
    activeTask.value?.assigneeId === auth.user?.id,
)
const canWithdraw = computed(
  () =>
    detail.value?.instance.status === 'RUNNING' &&
    detail.value?.instance.startedBy === auth.user?.id,
)

const editingForm = ref(false)
const savingForm = ref(false)
const taskFormModel = ref<Record<string, unknown>>({})
const taskFormRendererRef = ref<InstanceType<typeof FormRenderer> | null>(null)
const canEditForm = computed(
  () =>
    canAct.value &&
    detail.value?.formSchema?.settings?.taskEditable === true &&
    !!detail.value?.instance.formInstanceId,
)

function startEditForm(): void {
  editingForm.value = true
  taskFormModel.value = JSON.parse(JSON.stringify(detail.value?.instance.formData ?? {})) as Record<
    string,
    unknown
  >
}

function cancelEditForm(): void {
  editingForm.value = false
}

async function saveTaskForm(): Promise<void> {
  if (!activeTask.value || savingForm.value) return
  const result = taskFormRendererRef.value?.validate()
  if (!result) return
  if (!result.valid) {
    ElMessage.error(result.message)
    return
  }
  savingForm.value = true
  try {
    afterAction(await updateTaskFormData(activeTask.value.id, result.data))
    editingForm.value = false
    notifySuccess('表单已更新')
  } catch {
    // The http layer already shows the backend message.
  } finally {
    savingForm.value = false
  }
}

async function openDetail(row: WorkflowTaskView): Promise<void> {
  activeTask.value = row
  editingForm.value = false
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getInstanceDetail(row.instanceId)
    const refreshed = detail.value.tasks.find((task) => task.id === row.id)
    if (refreshed) activeTask.value = refreshed
  } catch {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

function afterAction(nextDetail: WorkflowInstanceDetailView): void {
  detail.value = nextDetail
  editingForm.value = false
  if (activeTask.value) {
    activeTask.value =
      nextDetail.tasks.find((task) => task.id === activeTask.value?.id) ?? activeTask.value
  }
  void tableRef.value?.reload()
  void refreshCounts()
}

async function promptText(title: string, label: string, initial = ''): Promise<string | null> {
  try {
    const result = (await ElMessageBox.prompt(label, title, {
      inputType: 'textarea',
      inputValue: initial,
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      inputPlaceholder: '可填写审批意见（可选）',
    })) as { value?: string }
    return String(result?.value ?? '')
  } catch {
    return null
  }
}

async function acceptApproval(): Promise<void> {
  if (!activeTask.value) return
  const comment = await promptText('通过审批', '审批意见（可选）', '同意')
  if (comment === null) return
  try {
    afterAction(await approveTask(activeTask.value.id, comment))
    notifySuccess('已通过')
  } catch {
    // The http layer already shows the error toast.
  }
}

async function rejectApproval(): Promise<void> {
  if (!activeTask.value) return
  const comment = await promptText('驳回审批', '驳回原因（可选）')
  if (comment === null) return
  try {
    afterAction(await rejectTask(activeTask.value.id, comment))
    notifySuccess('已驳回')
  } catch {
    // The http layer already shows the error toast.
  }
}

async function promptTargetUser(): Promise<string | null> {
  try {
    const result = (await ElMessageBox.prompt('请输入目标用户 ID', '选择处理人', {
      inputValue: '',
      inputPlaceholder: '目标用户数字 ID',
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      inputPattern: /^\d+$/,
      inputErrorMessage: '请输入数字用户 ID',
    })) as { value?: string }
    return String(result?.value ?? '').trim()
  } catch {
    return null
  }
}

async function transferApproval(): Promise<void> {
  if (!activeTask.value) return
  const target = await promptTargetUser()
  if (!target) return
  try {
    afterAction(await transferTask(activeTask.value.id, target, ''))
    notifySuccess('已转交')
  } catch {
    // The http layer already shows the error toast.
  }
}

async function addSignApproval(): Promise<void> {
  if (!activeTask.value) return
  const target = await promptTargetUser()
  if (!target) return
  try {
    afterAction(await addSignTask(activeTask.value.id, target, ''))
    notifySuccess('已加签（后加签，需被加签人通过）')
  } catch {
    // The http layer already shows the error toast.
  }
}

async function withdrawCurrent(): Promise<void> {
  if (!activeTask.value) return
  const comment = await promptText('撤回流程', '撤回原因（可选）')
  if (comment === null) return
  try {
    afterAction(await withdrawTask(activeTask.value.id, comment))
    notifySuccess('流程已撤回')
  } catch {
    // The http layer already shows the error toast.
  }
}

onMounted(() => {
  void refreshCounts()
})
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>待办任务</h1>
        <p>我的待办与已办审批；会签需全部通过，或签一人通过即可，支持后加签、转交、驳回与撤回。</p>
      </div>
      <div class="task-counts" data-testid="workflow-task-counts">
        <el-tag type="primary" effect="plain">待办 {{ counts.todo }}</el-tag>
        <el-tag type="info" effect="plain">已办 {{ counts.done }}</el-tag>
      </div>
    </header>

    <div class="task-tabs">
      <el-radio-group :model-value="tab" data-testid="task-tabs" @change="switchTab">
        <el-radio-button value="todo" data-testid="task-tab-todo"
          >我的待办 ({{ counts.todo }})</el-radio-button
        >
        <el-radio-button value="done" data-testid="task-tab-done"
          >我的已办 ({{ counts.done }})</el-radio-button
        >
      </el-radio-group>
    </div>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="流程标题 / 业务键 / 节点"
          clearable
          data-testid="task-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadTasks"
      row-key="id"
      data-testid="task-table"
    >
      <template #toolbar>
        <el-button data-testid="task-refresh" @click="handleSearch">刷新</el-button>
      </template>
      <template #title="{ row }">{{ row.instanceTitle ?? '—' }}</template>
      <template #assignee="{ row }">{{ row.assigneeName ?? row.assigneeId }}</template>
      <template #origin="{ row }">{{
        originLabels[row.assigneeType] ?? row.assigneeType
      }}</template>
      <template #mode="{ row }">{{ row.approveMode === 'ALL' ? '会签' : '或签' }}</template>
      <template #status="{ row }">
        <DictTag dict-type="workflow_task_status" :value="row.status" />
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #dueAt="{ row }">{{ formatDateTime(row.dueAt) }}</template>
      <template #actions="{ row }">
        <el-button
          link
          type="primary"
          :data-testid="`task-open-${row.id}`"
          @click="openDetail(row)"
        >
          {{ tab === 'todo' ? '查看/审批' : '查看' }}
        </el-button>
      </template>
    </ProTable>

    <el-drawer
      v-model="detailVisible"
      title="审批详情"
      size="760px"
      :append-to-body="false"
      destroy-on-close
      data-testid="task-detail-drawer"
    >
      <div class="task-actions">
        <template v-if="canAct">
          <el-button
            v-auth="'workflow:task:approve'"
            type="success"
            data-testid="task-approve"
            @click="acceptApproval"
          >
            通过
          </el-button>
          <el-button
            v-auth="'workflow:task:reject'"
            type="danger"
            plain
            data-testid="task-reject"
            @click="rejectApproval"
          >
            驳回
          </el-button>
          <el-button
            v-auth="'workflow:task:transfer'"
            data-testid="task-transfer"
            @click="transferApproval"
          >
            转交
          </el-button>
          <el-button
            v-auth="'workflow:task:addsign'"
            data-testid="task-addsign"
            @click="addSignApproval"
          >
            加签
          </el-button>
        </template>
        <el-button
          v-if="canEditForm && !editingForm"
          v-auth="'workflow:task:editform'"
          data-testid="task-edit-form"
          @click="startEditForm"
        >
          编辑表单
        </el-button>
        <el-button
          v-if="canWithdraw"
          v-auth="'workflow:task:withdraw'"
          type="warning"
          plain
          data-testid="task-withdraw"
          @click="withdrawCurrent"
        >
          撤回流程
        </el-button>
        <span v-if="!canAct && !canWithdraw" class="task-actions__hint">
          当前任务已处理或你不是任务处理人，仅可查看详情。
        </span>
      </div>
      <div
        v-if="editingForm && detail && detail.formSchema"
        class="task-form-edit"
        data-testid="task-form-editor"
      >
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="审批中修改表单：保存后按实例记录的 form_version 重新校验并更新表单数据"
        />
        <FormRenderer
          ref="taskFormRendererRef"
          v-model="taskFormModel"
          :schema="detail.formSchema"
          :layout="detail.formLayout"
        />
        <div class="task-form-edit__actions">
          <el-button
            type="primary"
            :loading="savingForm"
            data-testid="task-form-save"
            @click="saveTaskForm"
          >
            保存表单
          </el-button>
          <el-button :disabled="savingForm" data-testid="task-form-cancel" @click="cancelEditForm">
            取消
          </el-button>
        </div>
      </div>
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <WorkflowInstanceDetail v-else :detail="detail" :hide-form="editingForm" />
    </el-drawer>
  </div>
</template>

<style scoped>
.admin-page__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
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

.task-counts {
  display: flex;
  gap: 8px;
}

.task-tabs {
  margin-bottom: 10px;
}

.task-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.task-actions__hint {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.task-form-edit {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 14px;
}

.task-form-edit__actions {
  display: flex;
  gap: 8px;
}
</style>
