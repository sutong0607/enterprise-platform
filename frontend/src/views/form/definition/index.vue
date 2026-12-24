<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import FormDesigner from './FormDesigner.vue'
import {
  createFormDefinition,
  deleteFormDefinition,
  disableFormDefinition,
  getFormDefinition,
  listFormDefinitions,
  publishFormDefinition,
  updateFormDefinition,
} from '../../../api/form'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type { FormDefinitionView, FormDesignerModel } from '../../../types/form'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'FormDefinitionView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({ formKey: '', keyword: '', status: '' })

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
  { key: 'formKey', prop: 'formKey', label: '表单 key', minWidth: 150 },
  { key: 'formName', prop: 'formName', label: '名称', minWidth: 170 },
  { key: 'formVersion', prop: 'formVersion', label: '版本', width: 70 },
  { key: 'status', label: '状态', width: 110, slotName: 'status' },
  { key: 'remark', prop: 'remark', label: '备注', minWidth: 180 },
  { key: 'updatedAt', label: '更新时间', width: 168, slotName: 'updatedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 360,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadDefinitions(query: ProTableQuery): Promise<ProTableResult<FormDefinitionView>> {
  return listFormDefinitions({
    page: query.page,
    size: query.size,
    formKey: filters.formKey.trim() || undefined,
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
  filters.formKey = ''
  filters.keyword = ''
  filters.status = ''
  await handleSearch()
}

// ------------------------------------------------------------------ designer dialog

const designerVisible = ref(false)
const designerLoading = ref(false)
const designerSaving = ref(false)
const editingId = ref<string | null>(null)
const formKeyLocked = ref(false)
const designerModel = ref<FormDesignerModel>(emptyDesignerModel())

function emptyDesignerModel(): FormDesignerModel {
  return {
    formKey: '',
    formName: '',
    remark: '',
    schema: { fields: [], validators: [], linkage: [], settings: {} },
    layout: { columns: 2, groups: [], spans: {} },
  }
}

function openCreate(): void {
  editingId.value = null
  formKeyLocked.value = false
  designerModel.value = emptyDesignerModel()
  designerVisible.value = true
}

function modelFromView(view: FormDefinitionView, remark?: string): FormDesignerModel {
  return {
    formKey: view.formKey,
    formName: view.formName,
    remark: remark ?? view.remark ?? '',
    schema: view.schema ?? { fields: [], validators: [], linkage: [], settings: {} },
    layout: view.layout ?? { columns: 2, groups: [], spans: {} },
  }
}

async function loadForEdit(row: FormDefinitionView, forNewVersion: boolean): Promise<void> {
  designerLoading.value = true
  try {
    const detail = await getFormDefinition(row.id)
    editingId.value = forNewVersion ? null : row.id
    formKeyLocked.value = true
    designerModel.value = modelFromView(detail, forNewVersion ? '' : undefined)
    designerVisible.value = true
  } catch {
    // The http layer already shows the backend message.
  } finally {
    designerLoading.value = false
  }
}

function openEdit(row: FormDefinitionView): void {
  void loadForEdit(row, false)
}

function createVersion(row: FormDefinitionView): void {
  void loadForEdit(row, true)
}

async function saveDesigner(payload: FormDesignerModel, publishAfter: boolean): Promise<void> {
  if (designerSaving.value) return
  const formKey = payload.formKey.trim()
  const formName = payload.formName.trim()
  if (!formKey || !formName) {
    ElMessage.warning('请填写表单 key 和表单名称')
    return
  }
  designerSaving.value = true
  try {
    const body = {
      formKey,
      formName,
      schema: payload.schema,
      layout: payload.layout,
      remark: payload.remark,
    }
    const saved = editingId.value
      ? await updateFormDefinition(editingId.value, body)
      : await createFormDefinition(body)
    if (publishAfter) await publishFormDefinition(saved.id)
    notifySuccess(publishAfter ? `已保存并发布 v${saved.formVersion}` : '草稿已保存')
    designerVisible.value = false
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  } finally {
    designerSaving.value = false
  }
}

function handleDesignerSave(payload: FormDesignerModel): void {
  void saveDesigner(payload, false)
}

function handleDesignerPublish(payload: FormDesignerModel): void {
  void saveDesigner(payload, true)
}

// ------------------------------------------------------------------ row actions

async function publishRow(row: FormDefinitionView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `发布表单「${row.formName}」v${row.formVersion} 后该版本不可修改；同 key 的旧 ACTIVE 将被归档。确定发布吗？`,
      '发布表单',
      { type: 'warning', confirmButtonText: '发布', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await publishFormDefinition(row.id)
    notifySuccess('已发布')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function disableRow(row: FormDefinitionView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `停用后不再能按该版本发起新的流程；历史实例仍按其记录的版本渲染。确定停用「${row.formName}」v${row.formVersion} 吗？`,
      '停用表单',
      { type: 'warning', confirmButtonText: '停用', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await disableFormDefinition(row.id)
    notifySuccess('已停用')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function removeRow(row: FormDefinitionView): Promise<void> {
  try {
    await deleteFormDefinition(row.id)
    notifySuccess('已删除草稿')
    await tableRef.value?.reload()
  } catch {
    // The http layer already shows the backend message.
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>表单定义</h1>
        <p>
          版本化 JSON Schema 表单：DRAFT 可编辑，发布后不可变；同 formKey 仅一个
          ACTIVE。字段类型、校验、联动与布局均在设计器中配置。
        </p>
      </div>
      <el-button
        v-auth="'form:definition:create'"
        type="primary"
        data-testid="form-definition-create"
        @click="openCreate"
      >
        新增表单
      </el-button>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="表单 key">
        <el-input
          v-model="filters.formKey"
          placeholder="formKey"
          clearable
          data-testid="form-definition-filter-key"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="名称 / key"
          clearable
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filters.status" placeholder="全部" clearable style="width: 170px">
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
      data-testid="form-definition-table"
    >
      <template #toolbar>
        <el-button data-testid="form-definition-refresh" @click="handleSearch">刷新</el-button>
      </template>
      <template #status="{ row }">
        <el-tag :type="statusTagType[row.status] ?? 'info'" size="small">{{ row.status }}</el-tag>
      </template>
      <template #updatedAt="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      <template #actions="{ row }">
        <template v-if="row.status === 'DRAFT'">
          <el-button
            v-auth="'form:definition:update'"
            link
            type="primary"
            :data-testid="`form-definition-edit-${row.id}`"
            @click="openEdit(row)"
          >
            编辑设计
          </el-button>
          <el-button
            v-auth="'form:definition:publish'"
            link
            type="success"
            :data-testid="`form-definition-publish-${row.id}`"
            @click="publishRow(row)"
          >
            发布
          </el-button>
          <ConfirmDelete
            v-auth="'form:definition:delete'"
            link
            :data-testid="`form-definition-delete-${row.id}`"
            :message="`确定删除草稿表单「${row.formName}」v${row.formVersion} 吗？`"
            @confirm="removeRow(row)"
          />
        </template>
        <template v-else>
          <el-button
            v-auth="'form:definition:create'"
            link
            type="primary"
            :data-testid="`form-definition-version-${row.id}`"
            @click="createVersion(row)"
          >
            新建版本
          </el-button>
          <el-button
            v-if="row.status === 'ACTIVE'"
            v-auth="'form:definition:publish'"
            link
            type="warning"
            :data-testid="`form-definition-disable-${row.id}`"
            @click="disableRow(row)"
          >
            停用
          </el-button>
        </template>
      </template>
    </ProTable>

    <el-dialog
      v-model="designerVisible"
      :title="editingId ? '编辑表单定义（DRAFT）' : '新增表单定义 / 新建版本'"
      width="96%"
      top="3vh"
      :close-on-click-modal="false"
      destroy-on-close
      data-testid="form-definition-designer-dialog"
    >
      <FormDesigner
        v-model="designerModel"
        :saving="designerSaving"
        :form-key-locked="formKeyLocked"
        @save="handleDesignerSave"
        @publish="handleDesignerPublish"
      />
      <template #footer>
        <el-button @click="designerVisible = false">取消</el-button>
      </template>
    </el-dialog>

    <div v-if="designerLoading" class="designer-loading">正在加载表单定义…</div>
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

.designer-loading {
  margin-top: 8px;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
}
</style>
