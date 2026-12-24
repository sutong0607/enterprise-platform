<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import { createConfig, deleteConfig, listConfigs, updateConfig } from '../../../api/system'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type { ConfigSavePayload, ConfigView } from '../../../types/system'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'SystemConfigView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({ keyword: '', isSystem: '' })

const columns: ProTableColumn[] = [
  { key: 'configKey', prop: 'configKey', label: '参数键', minWidth: 180, sortable: true },
  { key: 'configName', prop: 'configName', label: '参数名称', minWidth: 170, sortable: true },
  { key: 'configValue', prop: 'configValue', label: '参数值', minWidth: 190 },
  { key: 'isSystem', label: '系统内置', width: 96, slotName: 'isSystem' },
  { key: 'remark', prop: 'remark', label: '备注', minWidth: 150 },
  {
    key: 'updatedAt',
    prop: 'updatedAt',
    label: '更新时间',
    width: 178,
    sortable: true,
    slotName: 'updatedAt',
  },
  {
    key: 'actions',
    label: '操作',
    width: 146,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadConfigs(query: ProTableQuery): Promise<ProTableResult<ConfigView>> {
  return listConfigs({
    ...query,
    keyword: filters.keyword.trim() || undefined,
    isSystem: filters.isSystem || undefined,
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
  filters.isSystem = ''
  await handleSearch()
}

function refresh(): void {
  void tableRef.value?.reload()
}

// ---------------------------------------------------------------- create / edit

const dialogVisible = ref(false)
const dialogTitle = ref('新增参数')
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  configKey: '',
  configName: '',
  configValue: '',
  isSystem: 0,
  remark: '',
})

const rules: FormRules = {
  configKey: [
    { required: true, message: 'configKey 不能为空', trigger: 'blur' },
    { max: 128, message: 'configKey 长度不能超过 128', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9_.:-]+$/,
      message: 'configKey 只能包含字母、数字、下划线、点、冒号或短横线',
      trigger: 'blur',
    },
  ],
  configName: [
    { required: true, message: 'configName 不能为空', trigger: 'blur' },
    { max: 128, message: 'configName 长度不能超过 128', trigger: 'blur' },
  ],
  configValue: [{ max: 2000, message: 'configValue 长度不能超过 2000', trigger: 'blur' }],
  remark: [{ max: 500, message: 'remark 长度不能超过 500', trigger: 'blur' }],
}

function resetForm(row?: ConfigView): void {
  form.configKey = row?.configKey ?? ''
  form.configName = row?.configName ?? ''
  form.configValue = row?.configValue ?? ''
  form.isSystem = row?.isSystem ?? 0
  form.remark = row?.remark ?? ''
}

function openCreate(): void {
  editingId.value = null
  dialogTitle.value = '新增参数'
  resetForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: ConfigView): void {
  editingId.value = row.id
  dialogTitle.value = '编辑参数'
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveConfig(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: ConfigSavePayload = {
      configKey: form.configKey.trim(),
      configName: form.configName.trim(),
      configValue: form.configValue,
      isSystem: form.isSystem,
      remark: form.remark,
    }
    if (editingId.value) {
      await updateConfig(editingId.value, payload)
      notifySuccess('参数已更新')
    } else {
      await createConfig(payload)
      notifySuccess('参数已创建')
    }
    dialogVisible.value = false
    await tableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

async function removeConfig(row: ConfigView): Promise<void> {
  try {
    await deleteConfig(row.id)
    notifySuccess('参数已删除')
    await tableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message.
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>参数配置</h1>
        <p>维护租户级系统参数（sys_config），支持关键字、系统内置筛选与后端分页排序。</p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="参数键 / 参数名称"
          clearable
          maxlength="128"
          data-testid="config-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="系统内置">
        <DictSelect v-model="filters.isSystem" dict-type="yes_no" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadConfigs"
      row-key="id"
      data-testid="config-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'system:config:create'"
          type="primary"
          data-testid="config-create"
          @click="openCreate"
        >
          新增参数
        </el-button>
        <el-button data-testid="config-refresh" @click="refresh">刷新</el-button>
      </template>

      <template #isSystem="{ row }">
        <DictTag dict-type="yes_no" :value="row.isSystem" />
      </template>
      <template #updatedAt="{ row }">
        {{ formatDateTime(row.updatedAt) }}
      </template>
      <template #actions="{ row }">
        <el-button
          v-auth="'system:config:update'"
          link
          type="primary"
          :data-testid="`config-edit-${row.id}`"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <ConfirmDelete
          v-auth="'system:config:delete'"
          link
          :data-testid="`config-delete-${row.id}`"
          :message="`确定删除参数「${row.configKey}」吗？删除后不可恢复。`"
          @confirm="removeConfig(row)"
        />
      </template>
    </ProTable>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      @confirm="saveConfig"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="参数键" prop="configKey">
          <el-input
            v-model="form.configKey"
            maxlength="128"
            placeholder="例如 app.site.name"
            data-testid="config-form-key"
          />
        </el-form-item>
        <el-form-item label="参数名称" prop="configName">
          <el-input
            v-model="form.configName"
            maxlength="128"
            placeholder="请输入参数名称"
            data-testid="config-form-name"
          />
        </el-form-item>
        <el-form-item label="参数值" prop="configValue">
          <el-input
            v-model="form.configValue"
            type="textarea"
            :rows="3"
            maxlength="2000"
            show-word-limit
            placeholder="请输入参数值"
            data-testid="config-form-value"
          />
        </el-form-item>
        <el-form-item label="系统内置" prop="isSystem">
          <el-switch v-model="form.isSystem" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            placeholder="可选备注"
            data-testid="config-form-remark"
          />
        </el-form-item>
      </el-form>
    </EditDialog>
  </div>
</template>

<style scoped>
.admin-page {
  display: grid;
  gap: 0;
}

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
