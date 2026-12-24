<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import { createTemplate, deleteTemplate, listTemplates, updateTemplate } from '../../../api/message'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type { NotificationTemplateSavePayload, NotificationTemplateView } from '../../../types/ops'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'OpsTemplateView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({ keyword: '', channel: '', status: '' })

const columns: ProTableColumn[] = [
  { key: 'templateCode', prop: 'templateCode', label: '模板编码', minWidth: 160 },
  { key: 'templateName', prop: 'templateName', label: '模板名称', minWidth: 170 },
  { key: 'channel', label: '通道', width: 100, slotName: 'channel' },
  { key: 'titleTemplate', prop: 'titleTemplate', label: '标题模板', minWidth: 190 },
  { key: 'contentTemplate', prop: 'contentTemplate', label: '内容模板', minWidth: 220 },
  { key: 'status', label: '状态', width: 88, slotName: 'status' },
  { key: 'updatedAt', label: '更新时间', width: 168, slotName: 'updatedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 140,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadTemplates(query: ProTableQuery): Promise<ProTableResult<NotificationTemplateView>> {
  return listTemplates({
    ...query,
    keyword: filters.keyword.trim() || undefined,
    channel: filters.channel || undefined,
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
  filters.channel = ''
  filters.status = ''
  await handleSearch()
}

const dialogVisible = ref(false)
const dialogTitle = ref('新增模板')
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  templateCode: '',
  templateName: '',
  channel: 'SITE',
  titleTemplate: '',
  contentTemplate: '',
  status: 1,
  remark: '',
})

const rules: FormRules = {
  templateCode: [
    { required: true, message: '模板编码不能为空', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9_-]{2,100}$/,
      message: '模板编码只能包含字母、数字、下划线和中划线（2~100 个字符）',
      trigger: 'blur',
    },
  ],
  templateName: [{ required: true, message: '模板名称不能为空', trigger: 'blur' }],
  titleTemplate: [{ required: true, message: '标题模板不能为空', trigger: 'blur' }],
  contentTemplate: [{ required: true, message: '内容模板不能为空', trigger: 'blur' }],
}

function resetForm(row?: NotificationTemplateView): void {
  form.templateCode = row?.templateCode ?? ''
  form.templateName = row?.templateName ?? ''
  form.channel = row?.channel ?? 'SITE'
  form.titleTemplate = row?.titleTemplate ?? ''
  form.contentTemplate = row?.contentTemplate ?? ''
  form.status = row?.status ?? 1
  form.remark = row?.remark ?? ''
}

function openCreate(): void {
  editingId.value = null
  dialogTitle.value = '新增模板'
  resetForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: NotificationTemplateView): void {
  editingId.value = row.id
  dialogTitle.value = '编辑模板'
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveTemplate(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: NotificationTemplateSavePayload = {
      templateCode: form.templateCode.trim(),
      templateName: form.templateName.trim(),
      channel: form.channel,
      titleTemplate: form.titleTemplate.trim(),
      contentTemplate: form.contentTemplate,
      status: form.status,
      remark: form.remark,
    }
    if (editingId.value) {
      await updateTemplate(editingId.value, payload)
      notifySuccess('模板已更新')
    } else {
      await createTemplate(payload)
      notifySuccess('模板已创建')
    }
    dialogVisible.value = false
    await tableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

async function removeTemplate(row: NotificationTemplateView): Promise<void> {
  try {
    await deleteTemplate(row.id)
    notifySuccess('模板已删除')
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
        <h1>通知模板</h1>
        <p>
          维护站内信 / 邮件 / 短信模板，标题与内容支持 <code v-pre>{{ variable }}</code> 占位符。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="模板编码 / 名称"
          clearable
          maxlength="100"
          data-testid="template-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="通道">
        <DictSelect v-model="filters.channel" dict-type="notification_channel" placeholder="全部" />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="yes_no" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadTemplates"
      row-key="id"
      data-testid="template-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'ops:template:create'"
          type="primary"
          data-testid="template-create"
          @click="openCreate"
        >
          新增模板
        </el-button>
        <el-button data-testid="template-refresh" @click="tableRef?.reload()">刷新</el-button>
      </template>
      <template #channel="{ row }">
        <DictTag dict-type="notification_channel" :value="row.channel" />
      </template>
      <template #status="{ row }">
        <DictTag dict-type="yes_no" :value="row.status" />
      </template>
      <template #updatedAt="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'ops:template:update'"
          link
          type="primary"
          :data-testid="`template-edit-${row.id}`"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <ConfirmDelete
          v-auth="'ops:template:delete'"
          link
          :data-testid="`template-delete-${row.id}`"
          :message="`确定删除模板「${row.templateCode}」吗？`"
          @confirm="removeTemplate(row)"
        />
      </template>
    </ProTable>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="680px"
      @confirm="saveTemplate"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="模板编码" prop="templateCode">
          <el-input
            v-model="form.templateCode"
            maxlength="100"
            placeholder="例如 SITE_NOTICE"
            data-testid="template-form-code"
          />
        </el-form-item>
        <el-form-item label="模板名称" prop="templateName">
          <el-input v-model="form.templateName" maxlength="128" data-testid="template-form-name" />
        </el-form-item>
        <el-form-item label="通道" prop="channel">
          <DictSelect v-model="form.channel" dict-type="notification_channel" :clearable="false" />
        </el-form-item>
        <el-form-item label="标题模板" prop="titleTemplate">
          <el-input
            v-model="form.titleTemplate"
            maxlength="255"
            placeholder="例如 【通知】 + 占位符"
            data-testid="template-form-title"
          />
        </el-form-item>
        <el-form-item label="内容模板" prop="contentTemplate">
          <el-input
            v-model="form.contentTemplate"
            type="textarea"
            :rows="4"
            maxlength="10000"
            placeholder="例如 你好 + 姓名占位符，+ 内容占位符"
            data-testid="template-form-content"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" maxlength="500" />
        </el-form-item>
      </el-form>
    </EditDialog>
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
</style>
