<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  createDictData,
  createDictType,
  deleteDictData,
  deleteDictType,
  listDictData,
  listDictTypes,
  updateDictData,
  updateDictType,
} from '../../../api/system'
import { useDictStore } from '../../../stores/dict'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type {
  DictDataQuery,
  DictDataSavePayload,
  DictDataView,
  DictTypeQuery,
  DictTypeSavePayload,
  DictTypeView,
} from '../../../types/system'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'SystemDictView' })

const dictStore = useDictStore()
const typeTableRef = ref()
const dataTableRef = ref()
const searchingTypes = ref(false)
const searchingData = ref(false)
const selectedType = ref<DictTypeView | null>(null)
const selectedTypeCode = computed(() => selectedType.value?.dictType ?? '')

// ---------------------------------------------------------------- dictionary types

const typeFilters = reactive({ keyword: '', status: '' })

const typeColumns: ProTableColumn[] = [
  { key: 'dictName', prop: 'dictName', label: '字典名称', minWidth: 150, sortable: true },
  { key: 'dictType', prop: 'dictType', label: '字典类型编码', minWidth: 170, sortable: true },
  { key: 'status', prop: 'status', label: '状态', width: 88, sortable: true, slotName: 'status' },
  { key: 'remark', prop: 'remark', label: '备注', minWidth: 140 },
  {
    key: 'updatedAt',
    prop: 'updatedAt',
    label: '更新时间',
    width: 176,
    sortable: true,
    slotName: 'updatedAt',
  },
  {
    key: 'actions',
    label: '操作',
    width: 242,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadTypes(query: ProTableQuery): Promise<ProTableResult<DictTypeView>> {
  const params: DictTypeQuery = {
    ...query,
    keyword: typeFilters.keyword.trim() || undefined,
    status: typeFilters.status || undefined,
  }
  return listDictTypes(params)
}

async function handleTypeSearch(): Promise<void> {
  searchingTypes.value = true
  try {
    await typeTableRef.value?.search()
  } finally {
    searchingTypes.value = false
  }
}

async function handleTypeReset(): Promise<void> {
  typeFilters.keyword = ''
  typeFilters.status = ''
  await handleTypeSearch()
}

function selectType(row: DictTypeView): void {
  selectedType.value = row
}

// ---------------------------------------------------------------- type dialog

const typeDialogVisible = ref(false)
const typeDialogTitle = ref('新增字典类型')
const typeEditingId = ref<string | null>(null)
const typeSaving = ref(false)
const typeFormRef = ref<FormInstance>()
const typeForm = reactive({ dictName: '', dictType: '', status: '1', remark: '' })

const typeRules: FormRules = {
  dictName: [
    { required: true, whitespace: true, message: 'dictName 不能为空', trigger: 'blur' },
    { max: 128, message: 'dictName 长度不能超过 128', trigger: 'blur' },
  ],
  dictType: [
    { required: true, whitespace: true, message: 'dictType 不能为空', trigger: 'blur' },
    { max: 100, message: 'dictType 长度不能超过 100', trigger: 'blur' },
    {
      pattern: /^[A-Za-z][A-Za-z0-9_]*$/,
      message: 'dictType 只能包含字母、数字、下划线且以字母开头',
      trigger: 'blur',
    },
  ],
  remark: [{ max: 500, message: 'remark 长度不能超过 500', trigger: 'blur' }],
}

function resetTypeForm(row?: DictTypeView): void {
  typeForm.dictName = row?.dictName ?? ''
  typeForm.dictType = row?.dictType ?? ''
  typeForm.status = String(row?.status ?? 1)
  typeForm.remark = row?.remark ?? ''
}

function openTypeCreate(): void {
  typeEditingId.value = null
  typeDialogTitle.value = '新增字典类型'
  resetTypeForm()
  typeDialogVisible.value = true
  void nextTick(() => typeFormRef.value?.clearValidate())
}

function openTypeEdit(row: DictTypeView): void {
  typeEditingId.value = row.id
  typeDialogTitle.value = '编辑字典类型'
  resetTypeForm(row)
  typeDialogVisible.value = true
  void nextTick(() => typeFormRef.value?.clearValidate())
}

async function saveType(): Promise<void> {
  if (typeSaving.value || !typeFormRef.value) return
  const valid = await typeFormRef.value.validate().catch(() => false)
  if (!valid) return
  typeSaving.value = true
  try {
    const payload: DictTypeSavePayload = {
      dictName: typeForm.dictName.trim(),
      dictType: typeForm.dictType.trim(),
      status: Number(typeForm.status),
      remark: typeForm.remark.trim(),
    }
    if (typeEditingId.value) {
      const updated = await updateDictType(typeEditingId.value, payload)
      notifySuccess('字典类型已更新')
      if (selectedType.value && selectedType.value.id === updated.id) selectedType.value = updated
    } else {
      await createDictType(payload)
      notifySuccess('字典类型已创建')
    }
    typeDialogVisible.value = false
    dictStore.invalidate()
    await typeTableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    typeSaving.value = false
  }
}

async function removeType(row: DictTypeView): Promise<void> {
  try {
    await deleteDictType(row.id)
    notifySuccess('字典类型已删除')
    if (selectedType.value && selectedType.value.id === row.id) selectedType.value = null
    dictStore.invalidate()
    await typeTableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message (e.g. data exists guard).
  }
}

// ---------------------------------------------------------------- dictionary data

const dataFilters = reactive({ keyword: '', status: '' })

const dataColumns: ProTableColumn[] = [
  { key: 'dictLabel', prop: 'dictLabel', label: '字典标签', minWidth: 140, sortable: true },
  { key: 'dictValue', prop: 'dictValue', label: '字典值', minWidth: 120, sortable: true },
  { key: 'sortNo', prop: 'sortNo', label: '排序', width: 78, sortable: true },
  { key: 'status', prop: 'status', label: '状态', width: 88, sortable: true, slotName: 'status' },
  { key: 'isDefault', label: '默认', width: 78, slotName: 'isDefault' },
  { key: 'remark', prop: 'remark', label: '备注', minWidth: 140 },
  {
    key: 'actions',
    label: '操作',
    width: 146,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadData(query: ProTableQuery): Promise<ProTableResult<DictDataView>> {
  const dictType = selectedTypeCode.value
  if (!dictType) return Promise.resolve({ list: [], total: 0 })
  const params: DictDataQuery = {
    ...query,
    dictType,
    keyword: dataFilters.keyword.trim() || undefined,
    status: dataFilters.status || undefined,
  }
  return listDictData(params)
}

async function handleDataSearch(): Promise<void> {
  searchingData.value = true
  try {
    await dataTableRef.value?.search()
  } finally {
    searchingData.value = false
  }
}

async function handleDataReset(): Promise<void> {
  dataFilters.keyword = ''
  dataFilters.status = ''
  await handleDataSearch()
}

// ---------------------------------------------------------------- data dialog

const dataDialogVisible = ref(false)
const dataDialogTitle = ref('新增字典项')
const dataEditingId = ref<string | null>(null)
const dataSaving = ref(false)
const dataFormRef = ref<FormInstance>()
const dataForm = reactive({
  dictType: '',
  dictLabel: '',
  dictValue: '',
  cssClass: '',
  listClass: '',
  isDefault: '0',
  sortNo: 0,
  status: '1',
  remark: '',
})

const dataRules: FormRules = {
  dictLabel: [
    { required: true, whitespace: true, message: 'dictLabel 不能为空', trigger: 'blur' },
    { max: 128, message: 'dictLabel 长度不能超过 128', trigger: 'blur' },
  ],
  dictValue: [
    { required: true, whitespace: true, message: 'dictValue 不能为空', trigger: 'blur' },
    { max: 128, message: 'dictValue 长度不能超过 128', trigger: 'blur' },
  ],
  cssClass: [{ max: 64, message: 'cssClass 长度不能超过 64', trigger: 'blur' }],
  listClass: [{ max: 64, message: 'listClass 长度不能超过 64', trigger: 'blur' }],
  remark: [{ max: 500, message: 'remark 长度不能超过 500', trigger: 'blur' }],
}

function resetDataForm(row?: DictDataView): void {
  dataForm.dictType = row?.dictType ?? selectedTypeCode.value
  dataForm.dictLabel = row?.dictLabel ?? ''
  dataForm.dictValue = row?.dictValue ?? ''
  dataForm.cssClass = row?.cssClass ?? ''
  dataForm.listClass = row?.listClass ?? ''
  dataForm.isDefault = String(row?.isDefault ?? 0)
  dataForm.sortNo = row?.sortNo ?? 0
  dataForm.status = String(row?.status ?? 1)
  dataForm.remark = row?.remark ?? ''
}

function openDataCreate(): void {
  if (!selectedType.value) return
  dataEditingId.value = null
  dataDialogTitle.value = '新增字典项'
  resetDataForm()
  dataDialogVisible.value = true
  void nextTick(() => dataFormRef.value?.clearValidate())
}

function openDataEdit(row: DictDataView): void {
  dataEditingId.value = row.id
  dataDialogTitle.value = '编辑字典项'
  resetDataForm(row)
  dataDialogVisible.value = true
  void nextTick(() => dataFormRef.value?.clearValidate())
}

async function saveData(): Promise<void> {
  if (dataSaving.value || !dataFormRef.value || !selectedType.value) return
  const valid = await dataFormRef.value.validate().catch(() => false)
  if (!valid) return
  dataSaving.value = true
  try {
    const payload: DictDataSavePayload = {
      dictType: dataForm.dictType,
      dictLabel: dataForm.dictLabel.trim(),
      dictValue: dataForm.dictValue.trim(),
      cssClass: dataForm.cssClass.trim(),
      listClass: dataForm.listClass.trim(),
      isDefault: Number(dataForm.isDefault),
      sortNo: dataForm.sortNo,
      status: Number(dataForm.status),
      remark: dataForm.remark.trim(),
    }
    if (dataEditingId.value) {
      await updateDictData(dataEditingId.value, payload)
      notifySuccess('字典项已更新')
    } else {
      await createDictData(payload)
      notifySuccess('字典项已创建')
    }
    dataDialogVisible.value = false
    dictStore.invalidate(dataForm.dictType)
    await dataTableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    dataSaving.value = false
  }
}

async function removeData(row: DictDataView): Promise<void> {
  try {
    await deleteDictData(row.id)
    notifySuccess('字典项已删除')
    dictStore.invalidate(row.dictType)
    await dataTableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message.
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>字典管理</h1>
        <p>
          两级维护：字典类型（system:dict:*）与字典项（system:dictdata:*）；字典项改动会失效前端字典缓存，下拉与标签立即使用接口数据。
        </p>
      </div>
    </header>

    <SearchForm :loading="searchingTypes" @search="handleTypeSearch" @reset="handleTypeReset">
      <el-form-item label="关键字">
        <el-input
          v-model="typeFilters.keyword"
          placeholder="字典名称 / 类型编码"
          clearable
          maxlength="100"
          data-testid="dict-type-keyword"
          @keyup.enter="handleTypeSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="typeFilters.status" dict-type="user_status" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="typeTableRef"
      :columns="typeColumns"
      :load="loadTypes"
      row-key="id"
      data-testid="dict-type-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'system:dict:create'"
          type="primary"
          data-testid="dict-type-create"
          @click="openTypeCreate"
        >
          新增字典类型
        </el-button>
        <el-button data-testid="dict-type-refresh" @click="typeTableRef?.reload()">刷新</el-button>
      </template>

      <template #status="{ row }">
        <DictTag dict-type="user_status" :value="row.status" />
      </template>
      <template #updatedAt="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      <template #actions="{ row }">
        <el-button
          link
          type="primary"
          :data-testid="`dict-items-${row.dictType}`"
          @click="selectType(row)"
        >
          字典项
        </el-button>
        <el-button
          v-auth="'system:dict:update'"
          link
          type="primary"
          :data-testid="`dict-type-edit-${row.id}`"
          @click="openTypeEdit(row)"
        >
          编辑
        </el-button>
        <ConfirmDelete
          v-auth="'system:dict:delete'"
          link
          :data-testid="`dict-type-delete-${row.id}`"
          :message="`确定删除字典类型「${row.dictName}」吗？存在字典项时后端会拒绝删除。`"
          @confirm="removeType(row)"
        />
      </template>
    </ProTable>

    <section v-if="selectedType" class="dict-data">
      <header class="dict-data__head">
        <div>
          <h2>字典项 · {{ selectedType.dictName }}</h2>
          <p>
            类型编码 <code>{{ selectedType.dictType }}</code>；仅启用状态的字典项会进入下拉选项。
          </p>
        </div>
        <el-button data-testid="dict-selected-close" @click="selectedType = null">收起</el-button>
      </header>

      <SearchForm :loading="searchingData" @search="handleDataSearch" @reset="handleDataReset">
        <el-form-item label="关键字">
          <el-input
            v-model="dataFilters.keyword"
            placeholder="标签 / 字典值"
            clearable
            maxlength="100"
            data-testid="dict-data-keyword"
            @keyup.enter="handleDataSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <DictSelect v-model="dataFilters.status" dict-type="user_status" placeholder="全部" />
        </el-form-item>
      </SearchForm>

      <ProTable
        :key="selectedType.dictType"
        ref="dataTableRef"
        :columns="dataColumns"
        :load="loadData"
        row-key="id"
        data-testid="dict-data-table"
      >
        <template #toolbar>
          <el-button
            v-auth="'system:dictdata:create'"
            type="primary"
            data-testid="dict-data-create"
            @click="openDataCreate"
          >
            新增字典项
          </el-button>
          <el-button data-testid="dict-data-refresh" @click="dataTableRef?.reload()"
            >刷新</el-button
          >
        </template>

        <template #status="{ row }">
          <DictTag dict-type="user_status" :value="row.status" />
        </template>
        <template #isDefault="{ row }">
          <DictTag dict-type="yes_no" :value="row.isDefault" />
        </template>
        <template #actions="{ row }">
          <el-button
            v-auth="'system:dictdata:update'"
            link
            type="primary"
            :data-testid="`dict-data-edit-${row.id}`"
            @click="openDataEdit(row)"
          >
            编辑
          </el-button>
          <ConfirmDelete
            v-auth="'system:dictdata:delete'"
            link
            :data-testid="`dict-data-delete-${row.id}`"
            :message="`确定删除字典项「${row.dictLabel}」吗？`"
            @confirm="removeData(row)"
          />
        </template>
      </ProTable>
    </section>

    <section v-else class="dict-hint">
      <el-empty
        description="请在上方字典类型列表点击「字典项」查看并维护对应字典数据"
        :image-size="72"
      />
    </section>

    <EditDialog
      v-model="typeDialogVisible"
      :title="typeDialogTitle"
      :submitting="typeSaving"
      width="560px"
      @confirm="saveType"
    >
      <el-form ref="typeFormRef" :model="typeForm" :rules="typeRules" label-width="96px">
        <el-form-item label="字典名称" prop="dictName">
          <el-input
            v-model="typeForm.dictName"
            maxlength="128"
            placeholder="请输入字典名称"
            data-testid="dict-type-form-name"
          />
        </el-form-item>
        <el-form-item label="类型编码" prop="dictType">
          <el-input
            v-model="typeForm.dictType"
            maxlength="100"
            placeholder="小写字母开头，如 user_status"
            data-testid="dict-type-form-code"
          />
        </el-form-item>
        <el-form-item label="状态">
          <DictSelect v-model="typeForm.status" dict-type="user_status" :clearable="false" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="typeForm.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            data-testid="dict-type-form-remark"
          />
        </el-form-item>
      </el-form>
    </EditDialog>

    <EditDialog
      v-model="dataDialogVisible"
      :title="dataDialogTitle"
      :submitting="dataSaving"
      width="600px"
      @confirm="saveData"
    >
      <el-form ref="dataFormRef" :model="dataForm" :rules="dataRules" label-width="96px">
        <el-form-item label="所属类型">
          <el-tag>{{ dataForm.dictType }}</el-tag>
        </el-form-item>
        <el-form-item label="字典标签" prop="dictLabel">
          <el-input
            v-model="dataForm.dictLabel"
            maxlength="128"
            placeholder="展示文案，如 启用"
            data-testid="dict-data-form-label"
          />
        </el-form-item>
        <el-form-item label="字典值" prop="dictValue">
          <el-input
            v-model="dataForm.dictValue"
            maxlength="128"
            placeholder="存储值，如 1"
            data-testid="dict-data-form-value"
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number
            v-model="dataForm.sortNo"
            :min="0"
            :max="99999"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="默认">
          <DictSelect v-model="dataForm.isDefault" dict-type="yes_no" :clearable="false" />
        </el-form-item>
        <el-form-item label="状态">
          <DictSelect v-model="dataForm.status" dict-type="user_status" :clearable="false" />
        </el-form-item>
        <el-form-item label="标签样式" prop="listClass">
          <el-input
            v-model="dataForm.listClass"
            maxlength="64"
            placeholder="可选：primary / success / warning / danger / info"
            data-testid="dict-data-form-list-class"
          />
        </el-form-item>
        <el-form-item label="CSS 类" prop="cssClass">
          <el-input v-model="dataForm.cssClass" maxlength="64" placeholder="可选" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="dataForm.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            data-testid="dict-data-form-remark"
          />
        </el-form-item>
      </el-form>
    </EditDialog>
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

.dict-data {
  margin-top: 24px;
  padding-top: 18px;
  border-top: 1px dashed var(--app-border, #cbd5e1);
}

.dict-data__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 14px;
}

.dict-data__head h2 {
  margin: 0;
  color: var(--app-text, #0f172a);
  font-size: 18px;
}

.dict-data__head p {
  margin: 6px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.dict-data__head code {
  padding: 1px 5px;
  border-radius: 4px;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.dict-hint {
  margin-top: 16px;
  padding: 12px 16px;
  border: 1px dashed var(--app-border, #e2e8f0);
  border-radius: 14px;
  background: var(--app-card, #fff);
}
</style>
