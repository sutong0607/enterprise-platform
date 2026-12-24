<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import WorkflowDesigner from './WorkflowDesigner.vue'
import {
  createDefinition,
  deleteDefinition,
  disableDefinition,
  getDefinition,
  listDefinitions,
  publishDefinition,
  updateDefinition,
} from '../../../api/workflow'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type { WorkflowDefinitionModel, WorkflowDefinitionView } from '../../../types/workflow'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'WorkflowDefinitionView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({ keyword: '', status: '' })

const statusOptions = [
  { value: 'DRAFT', label: '草稿 DRAFT' },
  { value: 'ACTIVE', label: '已发布 ACTIVE' },
  { value: 'ARCHIVED', label: '已归档 ARCHIVED' },
]

const statusTagType: Record<string, 'info' | 'success' | 'warning'> = {
  DRAFT: 'info',
  ACTIVE: 'success',
  ARCHIVED: 'warning',
}

const columns: ProTableColumn[] = [
  { key: 'defKey', prop: 'defKey', label: '流程 key', minWidth: 150 },
  { key: 'defName', prop: 'defName', label: '名称', minWidth: 170 },
  { key: 'defVersion', prop: 'defVersion', label: '版本', width: 70 },
  { key: 'status', label: '状态', width: 110, slotName: 'status' },
  { key: 'remark', prop: 'remark', label: '备注', minWidth: 180 },
  { key: 'updatedAt', label: '更新时间', width: 168, slotName: 'updatedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 320,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadDefinitions(query: ProTableQuery): Promise<ProTableResult<WorkflowDefinitionView>> {
  return listDefinitions({
    page: query.page,
    size: query.size,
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

// ------------------------------------------------------------------ designer dialog

function blankDefinition(): WorkflowDefinitionModel {
  return {
    nodes: [
      { key: 'start', name: '发起', type: 'START' },
      { key: 'end', name: '结束', type: 'END' },
    ],
    edges: [{ from: 'start', to: 'end' }],
    settings: { rejectPolicy: 'TO_STARTER' },
  }
}

const designerVisible = ref(false)
const designerLoading = ref(false)
const designerSaving = ref(false)
const designerRef = ref<InstanceType<typeof WorkflowDesigner> | null>(null)
const designerInitial = ref<WorkflowDefinitionModel>(blankDefinition())
const editingId = ref<string | null>(null)
const headerForm = reactive({ defKey: '', defName: '', remark: '' })

function openCreate(): void {
  editingId.value = null
  headerForm.defKey = ''
  headerForm.defName = ''
  headerForm.remark = ''
  designerInitial.value = blankDefinition()
  designerVisible.value = true
}

async function openEdit(row: WorkflowDefinitionView): Promise<void> {
  if (row.status !== 'DRAFT') return
  designerLoading.value = true
  try {
    const detail = await getDefinition(row.id)
    editingId.value = detail.id
    headerForm.defKey = detail.defKey
    headerForm.defName = detail.defName
    headerForm.remark = detail.remark ?? ''
    designerInitial.value = detail.definition ?? blankDefinition()
    designerVisible.value = true
  } catch {
    // The http layer already shows the backend message.
  } finally {
    designerLoading.value = false
  }
}

function designerDefinition(): WorkflowDefinitionModel | null {
  return designerRef.value?.getDefinition() ?? null
}

async function saveDesigner(publish: boolean): Promise<void> {
  if (designerSaving.value) return
  const defKey = headerForm.defKey.trim()
  const defName = headerForm.defName.trim()
  if (!defKey || !/^[A-Za-z0-9_-]{1,64}$/.test(defKey)) {
    ElMessage.error('defKey 只能包含字母、数字、下划线和中划线（1~64 位）')
    return
  }
  if (!defName) {
    ElMessage.error('流程名称不能为空')
    return
  }
  const definition = designerDefinition()
  if (!definition) {
    ElMessage.error('设计器尚未准备好')
    return
  }
  designerSaving.value = true
  try {
    const payload = { defKey, defName, definition, remark: headerForm.remark || undefined }
    const saved = editingId.value
      ? await updateDefinition(editingId.value, payload)
      : await createDefinition(payload)
    if (publish) {
      await publishDefinition(saved.id)
      notifySuccess('流程已保存并发布')
    } else {
      notifySuccess('草稿已保存')
    }
    designerVisible.value = false
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message (e.g. validation failure).
  } finally {
    designerSaving.value = false
  }
}

async function createVersion(row: WorkflowDefinitionView): Promise<void> {
  designerLoading.value = true
  try {
    const detail = await getDefinition(row.id)
    await createDefinition({
      defKey: detail.defKey,
      defName: detail.defName,
      definition: detail.definition ?? blankDefinition(),
      remark: detail.remark ?? undefined,
    })
    notifySuccess('已创建新草稿版本')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  } finally {
    designerLoading.value = false
  }
}

async function publishRow(row: WorkflowDefinitionView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `发布流程「${row.defName}」v${row.defVersion} 后定义不可修改；同 key 的旧 ACTIVE 将被归档。确定发布吗？`,
      '发布流程定义',
      { type: 'warning', confirmButtonText: '发布', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await publishDefinition(row.id)
    notifySuccess('流程定义已发布')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function disableRow(row: WorkflowDefinitionView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `停用后新实例无法再发起「${row.defName}」，已有实例继续按原版本运行。确定停用吗？`,
      '停用流程定义',
      {
        type: 'warning',
        confirmButtonText: '停用',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }
  try {
    await disableDefinition(row.id)
    notifySuccess('流程定义已停用')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function removeRow(row: WorkflowDefinitionView): Promise<void> {
  try {
    await deleteDefinition(row.id)
    notifySuccess('草稿已删除')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

function onDesignerClosed(): void {
  void nextTick(() => {
    designerInitial.value = blankDefinition()
    editingId.value = null
  })
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>流程定义</h1>
        <p>
          版本化流程定义：DRAFT 可编辑，发布后不可变；同 key 只允许一个 ACTIVE。节点支持开始 / 审批
          / 条件网关 / 结束， 审批人规则支持指定人、角色、部门负责人、发起人上级与表单字段。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="defKey / 名称"
          clearable
          data-testid="definition-keyword"
        />
      </el-form-item>
      <el-form-item label="状态">
        <el-select
          v-model="filters.status"
          placeholder="全部"
          clearable
          data-testid="definition-status"
        >
          <el-option
            v-for="item in statusOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadDefinitions"
      row-key="id"
      data-testid="definition-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'workflow:definition:create'"
          type="primary"
          data-testid="definition-create"
          @click="openCreate"
        >
          新增流程
        </el-button>
        <el-button data-testid="definition-refresh" @click="handleSearch">刷新</el-button>
      </template>
      <template #status="{ row }">
        <el-tag :type="statusTagType[row.status] ?? 'info'" size="small">{{ row.status }}</el-tag>
      </template>
      <template #updatedAt="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      <template #actions="{ row }">
        <template v-if="row.status === 'DRAFT'">
          <el-button
            v-auth="'workflow:definition:update'"
            link
            type="primary"
            :data-testid="`definition-edit-${row.id}`"
            @click="openEdit(row)"
          >
            编辑设计
          </el-button>
          <el-button
            v-auth="'workflow:definition:publish'"
            link
            type="success"
            :data-testid="`definition-publish-${row.id}`"
            @click="publishRow(row)"
          >
            发布
          </el-button>
          <ConfirmDelete
            v-auth="'workflow:definition:delete'"
            link
            :data-testid="`definition-delete-${row.id}`"
            :message="`确定删除草稿流程「${row.defName}」v${row.defVersion} 吗？`"
            @confirm="removeRow(row)"
          />
        </template>
        <template v-else>
          <el-button
            v-auth="'workflow:definition:create'"
            link
            type="primary"
            :data-testid="`definition-version-${row.id}`"
            @click="createVersion(row)"
          >
            新建版本
          </el-button>
          <el-button
            v-if="row.status === 'ACTIVE'"
            v-auth="'workflow:definition:publish'"
            link
            type="warning"
            :data-testid="`definition-disable-${row.id}`"
            @click="disableRow(row)"
          >
            停用
          </el-button>
        </template>
      </template>
    </ProTable>

    <el-dialog
      v-model="designerVisible"
      :title="editingId ? '编辑流程定义（DRAFT）' : '新增流程定义'"
      width="94%"
      top="3vh"
      :close-on-click-modal="false"
      destroy-on-close
      data-testid="definition-designer-dialog"
      @closed="onDesignerClosed"
    >
      <div class="designer-head">
        <el-form :inline="true" size="small">
          <el-form-item label="defKey">
            <el-input
              v-model="headerForm.defKey"
              :disabled="!!editingId"
              maxlength="64"
              placeholder="例如 leave"
              data-testid="designer-def-key"
            />
          </el-form-item>
          <el-form-item label="流程名称">
            <el-input
              v-model="headerForm.defName"
              maxlength="128"
              placeholder="例如 请假审批"
              data-testid="designer-def-name"
            />
          </el-form-item>
          <el-form-item label="备注">
            <el-input
              v-model="headerForm.remark"
              maxlength="500"
              placeholder="可选"
              style="width: 260px"
            />
          </el-form-item>
        </el-form>
      </div>

      <WorkflowDesigner ref="designerRef" :initial="designerInitial" />

      <template #footer>
        <el-button @click="designerVisible = false">取消</el-button>
        <el-button
          :loading="designerSaving"
          data-testid="designer-save-draft"
          @click="saveDesigner(false)"
        >
          保存草稿
        </el-button>
        <el-button
          type="primary"
          :loading="designerSaving"
          data-testid="designer-save-publish"
          @click="saveDesigner(true)"
        >
          保存并发布
        </el-button>
      </template>
    </el-dialog>

    <div v-if="designerLoading" class="designer-loading">正在加载流程定义…</div>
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

.designer-head {
  margin-bottom: 6px;
}

.designer-loading {
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
}
</style>
