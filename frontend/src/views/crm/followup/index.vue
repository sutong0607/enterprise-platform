<script setup lang="ts">
import { nextTick, reactive, ref, watch } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  createFollowUp,
  deleteFollowUp,
  listContacts,
  listCustomerOptions,
  listFollowUps,
  updateFollowUp,
} from '../../../api/crm'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime, textOrDash } from '../../../utils/format'
import type {
  ContactView,
  CustomerOption,
  FollowUpQuery,
  FollowUpSavePayload,
  FollowUpView,
} from '../../../types/crm'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'CrmFollowUpView' })

const tableRef = ref()
const searching = ref(false)
const customerOptions = ref<CustomerOption[]>([])
const contactOptions = ref<ContactView[]>([])

const filters = reactive({
  keyword: '',
  customerId: '',
  followType: '',
  createdRange: [] as string[],
})

const columns: ProTableColumn[] = [
  { key: 'customerName', prop: 'customerName', label: '客户', minWidth: 160 },
  { key: 'followType', label: '方式', width: 82, slotName: 'followType' },
  { key: 'content', prop: 'content', label: '跟进内容', minWidth: 260 },
  { key: 'followUserName', prop: 'followUserName', label: '跟进人', width: 110 },
  { key: 'result', prop: 'result', label: '跟进结果', minWidth: 150 },
  { key: 'nextFollowAt', label: '下次跟进', width: 160, slotName: 'nextFollowAt' },
  { key: 'createdAt', label: '跟进时间', width: 160, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 130,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

async function loadCustomers(): Promise<void> {
  try {
    customerOptions.value = await listCustomerOptions()
  } catch {
    customerOptions.value = []
  }
}

function loadFollowUps(query: ProTableQuery): Promise<ProTableResult<FollowUpView>> {
  const params: FollowUpQuery = {
    ...query,
    keyword: filters.keyword.trim() || undefined,
    customerId: filters.customerId || undefined,
    followType: filters.followType || undefined,
    createdStart: filters.createdRange[0] || undefined,
    createdEnd: filters.createdRange[1] || undefined,
  }
  return listFollowUps(params)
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
  filters.customerId = ''
  filters.followType = ''
  filters.createdRange = []
  await handleSearch()
}

// ------------------------------------------------------------------ dialog

const dialogVisible = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  customerId: '',
  contactId: '',
  followType: 'PHONE',
  content: '',
  nextFollowAt: '',
  result: '',
})

const rules: FormRules = {
  customerId: [{ required: true, message: '请选择客户', trigger: 'change' }],
  content: [{ required: true, message: '跟进内容不能为空', trigger: 'blur' }],
}

async function loadContactsFor(customerId: string): Promise<void> {
  if (!customerId) {
    contactOptions.value = []
    return
  }
  try {
    const page = await listContacts({ customerId, page: 1, size: 100 })
    contactOptions.value = page.list
  } catch {
    contactOptions.value = []
  }
}

watch(
  () => form.customerId,
  (value) => {
    if (dialogVisible.value && !editingId.value) {
      form.contactId = ''
      void loadContactsFor(value)
    }
  },
)

function resetForm(row?: FollowUpView): void {
  form.customerId = row?.customerId ?? ''
  form.contactId = row?.contactId && row.contactId !== '0' ? row.contactId : ''
  form.followType = row?.followType ?? 'PHONE'
  form.content = row?.content ?? ''
  form.nextFollowAt = row?.nextFollowAt ?? ''
  form.result = row?.result ?? ''
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  contactOptions.value = []
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: FollowUpView): void {
  editingId.value = row.id
  resetForm(row)
  contactOptions.value = []
  dialogVisible.value = true
  void loadContactsFor(row.customerId)
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveFollowUp(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: FollowUpSavePayload = {
      customerId: form.customerId,
      contactId: form.contactId || undefined,
      followType: form.followType || undefined,
      content: form.content.trim(),
      nextFollowAt: form.nextFollowAt || undefined,
      result: form.result.trim() || undefined,
    }
    if (editingId.value) {
      await updateFollowUp(editingId.value, payload)
      notifySuccess('跟进记录已更新')
    } else {
      await createFollowUp(payload)
      notifySuccess('跟进记录已创建')
    }
    dialogVisible.value = false
    await tableRef.value?.reload()
  } catch {
    // error toast shown by http layer
  } finally {
    saving.value = false
  }
}

async function removeFollowUp(row: FollowUpView): Promise<void> {
  try {
    await deleteFollowUp(row.id)
    notifySuccess('跟进记录已删除')
    await tableRef.value?.reload()
  } catch {
    // handled by http layer
  }
}

void loadCustomers()
</script>

<template>
  <div class="admin-page crm-page">
    <header class="admin-page__head">
      <div>
        <h1>跟进记录</h1>
        <p>跟进记录 CRUD；新增跟进会同步客户的最后联系时间，并可按客户在详情中查看倒序时间线。</p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="跟进内容 / 结果"
          clearable
          maxlength="128"
          data-testid="crm-followup-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="客户">
        <el-select
          v-model="filters.customerId"
          placeholder="全部客户"
          clearable
          filterable
          style="width: 210px"
          data-testid="crm-followup-customer-filter"
        >
          <el-option
            v-for="item in customerOptions"
            :key="item.id"
            :label="item.customerName"
            :value="item.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="跟进方式">
        <DictSelect v-model="filters.followType" dict-type="crm_follow_type" placeholder="全部" />
      </el-form-item>
      <el-form-item label="跟进时间">
        <el-date-picker
          v-model="filters.createdRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
        />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadFollowUps"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="crm-followup-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'crm:followup:create'"
          type="primary"
          data-testid="crm-followup-create"
          @click="openCreate"
        >
          新增跟进
        </el-button>
        <el-button data-testid="crm-followup-refresh" @click="tableRef?.reload()">刷新</el-button>
      </template>
      <template #followType="{ row }">
        <DictTag dict-type="crm_follow_type" :value="row.followType" />
      </template>
      <template #nextFollowAt="{ row }">{{ formatDateTime(row.nextFollowAt) }}</template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'crm:followup:update'"
          link
          type="primary"
          data-testid="crm-followup-edit"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <ConfirmDelete
          v-auth="'crm:followup:delete'"
          title="删除跟进记录"
          :message="`确认删除这条跟进记录（${textOrDash(row.customerName)}）？`"
          @confirm="removeFollowUp(row)"
        >
          删除
        </ConfirmDelete>
      </template>
    </ProTable>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑跟进记录' : '新增跟进记录'"
      width="620px"
      data-testid="crm-followup-form-dialog"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="客户" prop="customerId">
          <el-select
            v-model="form.customerId"
            placeholder="请选择客户"
            filterable
            :disabled="!!editingId"
            style="width: 100%"
            data-testid="crm-followup-customer"
          >
            <el-option
              v-for="item in customerOptions"
              :key="item.id"
              :label="item.customerName"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="联系人">
          <el-select
            v-model="form.contactId"
            placeholder="可选"
            clearable
            filterable
            style="width: 100%"
          >
            <el-option
              v-for="contact in contactOptions"
              :key="contact.id"
              :label="contact.contactName"
              :value="contact.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="跟进方式">
          <DictSelect v-model="form.followType" dict-type="crm_follow_type" :clearable="false" />
        </el-form-item>
        <el-form-item label="跟进内容" prop="content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="4"
            maxlength="5000"
            data-testid="crm-followup-content"
          />
        </el-form-item>
        <el-form-item label="下次跟进">
          <el-date-picker
            v-model="form.nextFollowAt"
            type="datetime"
            placeholder="可选"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="跟进结果">
          <el-input v-model="form.result" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          data-testid="crm-followup-save"
          @click="saveFollowUp"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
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
