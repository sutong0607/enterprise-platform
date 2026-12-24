<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  createContact,
  deleteContact,
  listContacts,
  listCustomerOptions,
  updateContact,
} from '../../../api/crm'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import type {
  ContactQuery,
  ContactSavePayload,
  ContactView,
  CustomerOption,
} from '../../../types/crm'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'CrmContactView' })

const tableRef = ref()
const searching = ref(false)
const customerOptions = ref<CustomerOption[]>([])

const filters = reactive({ keyword: '', customerId: '', isPrimary: '' })

const columns: ProTableColumn[] = [
  { key: 'customerName', prop: 'customerName', label: '所属客户', minWidth: 170 },
  { key: 'contactName', prop: 'contactName', label: '联系人姓名', minWidth: 120 },
  { key: 'title', prop: 'title', label: '职位', width: 130 },
  { key: 'mobile', prop: 'mobile', label: '手机号', width: 140 },
  { key: 'email', prop: 'email', label: '邮箱', minWidth: 180 },
  { key: 'gender', label: '性别', width: 78, slotName: 'gender' },
  { key: 'isPrimary', label: '主联系人', width: 92, slotName: 'isPrimary' },
  { key: 'createdAt', label: '创建时间', width: 160, slotName: 'createdAt' },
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

function loadContacts(query: ProTableQuery): Promise<ProTableResult<ContactView>> {
  const filtersQuery: ContactQuery = {
    ...query,
    keyword: filters.keyword.trim() || undefined,
    customerId: filters.customerId || undefined,
    isPrimary: filters.isPrimary || undefined,
  }
  return listContacts(filtersQuery)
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
  filters.isPrimary = ''
  await handleSearch()
}

async function refreshContacts(): Promise<void> {
  await loadCustomers()
  await tableRef.value?.reload()
}

// ------------------------------------------------------------------ dialog

const dialogVisible = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  customerId: '',
  contactName: '',
  title: '',
  mobile: '',
  email: '',
  gender: '0',
  isPrimary: 0,
  remark: '',
})

const rules: FormRules = {
  customerId: [{ required: true, message: '请选择所属客户', trigger: 'change' }],
  contactName: [{ required: true, message: '联系人姓名不能为空', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
}

function resetForm(row?: ContactView): void {
  form.customerId = row?.customerId ?? ''
  form.contactName = row?.contactName ?? ''
  form.title = row?.title ?? ''
  form.mobile = row?.mobile ?? ''
  form.email = row?.email ?? ''
  form.gender = String(row?.gender ?? 0)
  form.isPrimary = row?.isPrimary ?? 0
  form.remark = row?.remark ?? ''
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: ContactView): void {
  editingId.value = row.id
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveContact(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: ContactSavePayload = {
      customerId: form.customerId,
      contactName: form.contactName.trim(),
      title: form.title.trim() || undefined,
      mobile: form.mobile.trim() || undefined,
      email: form.email.trim() || undefined,
      gender: Number(form.gender),
      isPrimary: form.isPrimary,
      remark: form.remark.trim() || undefined,
    }
    if (editingId.value) {
      await updateContact(editingId.value, payload)
      notifySuccess('联系人已更新')
    } else {
      await createContact(payload)
      notifySuccess('联系人已创建')
    }
    dialogVisible.value = false
    await tableRef.value?.reload()
  } catch {
    // error message shown by the http layer
  } finally {
    saving.value = false
  }
}

async function removeContact(row: ContactView): Promise<void> {
  try {
    await deleteContact(row.id)
    notifySuccess('联系人已删除')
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
        <h1>联系人</h1>
        <p>联系人挂在客户下；每个客户仅保留一个主联系人，数据范围跟随所属客户。</p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="姓名/手机/邮箱/职位"
          clearable
          maxlength="128"
          data-testid="crm-contact-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="所属客户">
        <el-select
          v-model="filters.customerId"
          placeholder="全部客户"
          clearable
          filterable
          style="width: 210px"
          data-testid="crm-contact-customer-filter"
        >
          <el-option
            v-for="item in customerOptions"
            :key="item.id"
            :label="item.customerName"
            :value="item.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="主联系人">
        <el-select v-model="filters.isPrimary" placeholder="全部" clearable style="width: 110px">
          <el-option label="是" value="1" />
          <el-option label="否" value="0" />
        </el-select>
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadContacts"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="crm-contact-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'crm:contact:create'"
          type="primary"
          data-testid="crm-contact-create"
          @click="openCreate"
        >
          新增联系人
        </el-button>
        <el-button data-testid="crm-contact-refresh" @click="refreshContacts"> 刷新 </el-button>
      </template>
      <template #gender="{ row }">
        <DictTag dict-type="gender" :value="row.gender" />
      </template>
      <template #isPrimary="{ row }">
        <el-tag v-if="row.isPrimary === 1" size="small" type="success">主联系人</el-tag>
        <span v-else>—</span>
      </template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'crm:contact:update'"
          link
          type="primary"
          data-testid="crm-contact-edit"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <ConfirmDelete
          v-auth="'crm:contact:delete'"
          title="删除联系人"
          :message="`确认删除联系人「${row.contactName}」？`"
          @confirm="removeContact(row)"
        >
          删除
        </ConfirmDelete>
      </template>
    </ProTable>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑联系人' : '新增联系人'"
      width="560px"
      data-testid="crm-contact-form-dialog"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="所属客户" prop="customerId">
          <el-select
            v-model="form.customerId"
            placeholder="请选择客户"
            filterable
            :disabled="!!editingId"
            style="width: 100%"
            data-testid="crm-contact-customer"
          >
            <el-option
              v-for="item in customerOptions"
              :key="item.id"
              :label="item.customerName"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="联系人姓名" prop="contactName">
          <el-input v-model="form.contactName" maxlength="128" data-testid="crm-contact-name" />
        </el-form-item>
        <el-form-item label="职位">
          <el-input v-model="form.title" maxlength="64" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="form.mobile" maxlength="32" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" maxlength="128" />
        </el-form-item>
        <el-form-item label="性别">
          <DictSelect v-model="form.gender" dict-type="gender" :clearable="false" />
        </el-form-item>
        <el-form-item label="主联系人">
          <el-switch v-model="form.isPrimary" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          data-testid="crm-contact-save"
          @click="saveContact"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.crm-page :deep(.pro-table) {
  margin-top: 4px;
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
