<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  assignCustomer,
  batchAssignCustomers,
  batchDeleteCustomers,
  batchTransferCustomers,
  createCustomer,
  createFollowUp,
  deleteCustomer,
  downloadImportTemplate,
  exportCustomers,
  getCustomer,
  importCustomers,
  listCustomers,
  transferCustomer,
  updateCustomer,
} from '../../../api/crm'
import { saveBlob } from '../../../utils/download'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime, textOrDash } from '../../../utils/format'
import type {
  AssignPayload,
  ContactView,
  CustomerDetailView,
  CustomerQuery,
  CustomerSavePayload,
  CustomerView,
  FollowUpSavePayload,
} from '../../../types/crm'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { useCrmOptions } from '../useCrmOptions'

defineOptions({ name: 'CrmCustomerView' })

const router = useRouter()
const tableRef = ref()
const searching = ref(false)
const exporting = ref(false)
const selection = ref<CustomerView[]>([])
const { users, depts, load: loadOptions } = useCrmOptions()

const filters = reactive({
  keyword: '',
  ownerId: '',
  customerLevel: '',
  customerSource: '',
  status: '',
  customerType: '',
  industry: '',
  deptId: '',
  createdRange: [] as string[],
  lastContactRange: [] as string[],
})

const columns: ProTableColumn[] = [
  { key: 'customerNo', prop: 'customerNo', label: '客户编号', minWidth: 150 },
  { key: 'customerName', prop: 'customerName', label: '客户名称', minWidth: 180, sortable: true },
  { key: 'customerLevel', label: '级别', width: 92, slotName: 'customerLevel' },
  { key: 'customerSource', label: '来源', width: 92, slotName: 'customerSource' },
  { key: 'industry', prop: 'industry', label: '行业', width: 110 },
  { key: 'ownerName', prop: 'ownerName', label: '负责人', width: 110 },
  { key: 'deptName', prop: 'deptName', label: '部门', width: 110 },
  { key: 'phone', prop: 'phone', label: '联系电话', width: 130 },
  { key: 'status', label: '状态', width: 82, slotName: 'status' },
  {
    key: 'lastContactAt',
    label: '最后联系',
    width: 160,
    sortable: true,
    slotName: 'lastContactAt',
  },
  { key: 'createdAt', label: '创建时间', width: 160, sortable: true, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 236,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function buildQuery(query: ProTableQuery): CustomerQuery {
  return {
    ...query,
    keyword: filters.keyword.trim() || undefined,
    ownerId: filters.ownerId || undefined,
    deptId: filters.deptId || undefined,
    customerLevel: filters.customerLevel || undefined,
    customerSource: filters.customerSource || undefined,
    customerType: filters.customerType || undefined,
    status: filters.status || undefined,
    industry: filters.industry.trim() || undefined,
    createdStart: filters.createdRange[0] || undefined,
    createdEnd: filters.createdRange[1] || undefined,
    lastContactStart: filters.lastContactRange[0] || undefined,
    lastContactEnd: filters.lastContactRange[1] || undefined,
  }
}

function loadCustomers(query: ProTableQuery): Promise<ProTableResult<CustomerView>> {
  return listCustomers(buildQuery(query))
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
  filters.ownerId = ''
  filters.customerLevel = ''
  filters.customerSource = ''
  filters.status = ''
  filters.customerType = ''
  filters.industry = ''
  filters.deptId = ''
  filters.createdRange = []
  filters.lastContactRange = []
  await handleSearch()
}

async function refresh(reset = false): Promise<void> {
  await tableRef.value?.reload(reset)
}

// ------------------------------------------------------------------ create / edit

const formVisible = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  customerNo: '',
  customerName: '',
  shortName: '',
  customerType: '1',
  industry: '',
  customerLevel: '',
  customerSource: '',
  phone: '',
  email: '',
  website: '',
  address: '',
  ownerId: '',
  deptId: '',
  status: '1',
  remark: '',
})

const rules: FormRules = {
  customerName: [
    { required: true, message: '客户名称不能为空', trigger: 'blur' },
    { max: 255, message: '客户名称不能超过 255 个字符', trigger: 'blur' },
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
}

function resetForm(row?: CustomerView): void {
  form.customerNo = row?.customerNo ?? ''
  form.customerName = row?.customerName ?? ''
  form.shortName = row?.shortName ?? ''
  form.customerType = String(row?.customerType ?? 1)
  form.industry = row?.industry ?? ''
  form.customerLevel = row?.customerLevel ?? ''
  form.customerSource = row?.customerSource ?? ''
  form.phone = row?.phone ?? ''
  form.email = row?.email ?? ''
  form.website = row?.website ?? ''
  form.address = row?.address ?? ''
  form.ownerId = row?.ownerId ?? ''
  form.deptId = row?.deptId ?? ''
  form.status = String(row?.status ?? 1)
  form.remark = row?.remark ?? ''
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  formVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: CustomerView): void {
  editingId.value = row.id
  resetForm(row)
  formVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function buildSavePayload(): CustomerSavePayload {
  const payload: CustomerSavePayload = {
    customerNo: form.customerNo.trim() || undefined,
    customerName: form.customerName.trim(),
    shortName: form.shortName.trim() || undefined,
    customerType: form.customerType ? Number(form.customerType) : undefined,
    industry: form.industry.trim() || undefined,
    customerLevel: form.customerLevel || undefined,
    customerSource: form.customerSource || undefined,
    phone: form.phone.trim() || undefined,
    email: form.email.trim() || undefined,
    website: form.website.trim() || undefined,
    address: form.address.trim() || undefined,
    status: form.status === '' ? undefined : Number(form.status),
    remark: form.remark.trim() || undefined,
  }
  if (!editingId.value) {
    payload.ownerId = form.ownerId || undefined
    payload.deptId = form.deptId || undefined
  }
  return payload
}

async function saveCustomer(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (editingId.value) {
      await updateCustomer(editingId.value, buildSavePayload())
      notifySuccess('客户已更新')
    } else {
      await createCustomer(buildSavePayload())
      notifySuccess('客户已创建')
    }
    formVisible.value = false
    await refresh(!editingId.value)
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

async function removeCustomer(row: CustomerView): Promise<void> {
  try {
    await deleteCustomer(row.id)
    notifySuccess('客户已删除')
    await tableRef.value?.reload()
  } catch {
    // error toast handled by http layer
  }
}

// ------------------------------------------------------------------ assign / transfer

const assignVisible = ref(false)
const assignSaving = ref(false)
const assignMode = ref<'ASSIGN' | 'TRANSFER'>('ASSIGN')
const assignForm = reactive({ ownerId: '', deptId: '', reason: '' })
const assignTargetIds = ref<string[]>([])
const assignBatch = ref(false)

function openAssign(row: CustomerView, mode: 'ASSIGN' | 'TRANSFER' = 'ASSIGN'): void {
  assignBatch.value = false
  assignTargetIds.value = [row.id]
  assignMode.value = mode
  assignForm.ownerId = row.ownerId ?? ''
  // Default to the new owner's department; an explicit department can still be chosen.
  assignForm.deptId = ''
  assignForm.reason = ''
  assignVisible.value = true
}

function openBatchTransfer(mode: 'ASSIGN' | 'TRANSFER'): void {
  if (selection.value.length === 0) {
    ElMessage.warning('请先勾选客户')
    return
  }
  assignBatch.value = true
  assignTargetIds.value = selection.value.map((item) => item.id)
  assignMode.value = mode
  assignForm.ownerId = ''
  assignForm.deptId = ''
  assignForm.reason = ''
  assignVisible.value = true
}

async function submitAssign(): Promise<void> {
  if (assignSaving.value) return
  if (!assignForm.ownerId) {
    ElMessage.warning('请选择新的负责人')
    return
  }
  assignSaving.value = true
  try {
    const payload: AssignPayload = {
      ownerId: assignForm.ownerId,
      deptId: assignForm.deptId || undefined,
      reason: assignForm.reason.trim() || undefined,
    }
    if (assignBatch.value) {
      const batchPayload = { ...payload, ids: assignTargetIds.value }
      const result =
        assignMode.value === 'TRANSFER'
          ? await batchTransferCustomers(batchPayload)
          : await batchAssignCustomers(batchPayload)
      notifySuccess(`已处理 ${result.successCount} 条，失败 ${result.failures.length} 条`)
      tableRef.value?.clearSelection()
    } else {
      const id = assignTargetIds.value[0]
      if (assignMode.value === 'TRANSFER') await transferCustomer(id, payload)
      else await assignCustomer(id, payload)
      notifySuccess(assignMode.value === 'TRANSFER' ? '客户已转移' : '客户已分配')
    }
    assignVisible.value = false
    await refresh()
    if (detailVisible.value && detail.value) await openDetailById(detail.value.customer.id)
  } catch {
    // error toast handled by http layer
  } finally {
    assignSaving.value = false
  }
}

async function removeBatch(): Promise<void> {
  if (selection.value.length === 0) {
    ElMessage.warning('请先勾选客户')
    return
  }
  try {
    await ElMessageBox.confirm(`确认删除选中的 ${selection.value.length} 个客户？`, '批量删除', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    const result = await batchDeleteCustomers(selection.value.map((item) => item.id))
    notifySuccess(`已删除 ${result.successCount} 条，失败 ${result.failures.length} 条`)
    tableRef.value?.clearSelection()
    await refresh()
  } catch {
    // handled by http layer
  }
}

// ------------------------------------------------------------------ import / export

const importVisible = ref(false)
const importFile = ref<File | null>(null)
const importing = ref(false)

function openImport(): void {
  importFile.value = null
  importVisible.value = true
}

async function downloadTemplate(): Promise<void> {
  try {
    const blob = await downloadImportTemplate()
    saveBlob(blob, 'crm-customer-import-template.xlsx')
    notifySuccess('导入模板已开始下载')
  } catch {
    // handled by http layer
  }
}

function onImportFileChange(event: Event): void {
  const target = event.target as HTMLInputElement
  importFile.value = target.files && target.files.length > 0 ? target.files[0] : null
}

async function submitImport(): Promise<void> {
  if (!importFile.value) {
    ElMessage.warning('请选择 .xlsx 文件')
    return
  }
  importing.value = true
  try {
    const job = await importCustomers(importFile.value)
    importVisible.value = false
    notifySuccess('导入任务已创建，正在后台处理')
    await router.push({ path: '/crm/job', query: { jobId: job.id } })
  } catch {
    // handled by http layer
  } finally {
    importing.value = false
  }
}

async function handleExport(): Promise<void> {
  if (exporting.value) return
  exporting.value = true
  try {
    const job = await exportCustomers(buildQuery({ page: 1, size: 10 }))
    notifySuccess('导出任务已创建，正在后台处理')
    await router.push({ path: '/crm/job', query: { jobId: job.id } })
  } catch {
    // handled by http layer
  } finally {
    exporting.value = false
  }
}

// ------------------------------------------------------------------ detail drawer

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<CustomerDetailView | null>(null)
const quickContent = ref('')
const quickFollowType = ref('PHONE')
const quickContactId = ref('')
const quickNextFollowAt = ref('')
const quickSaving = ref(false)

async function openDetailById(id: string): Promise<void> {
  detailLoading.value = true
  try {
    detail.value = await getCustomer(id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

async function openDetail(row: CustomerView): Promise<void> {
  detailVisible.value = true
  quickContent.value = ''
  quickFollowType.value = 'PHONE'
  quickContactId.value = ''
  quickNextFollowAt.value = ''
  await openDetailById(row.id)
}

async function submitQuickFollowUp(): Promise<void> {
  if (!detail.value) return
  const content = quickContent.value.trim()
  if (!content) {
    ElMessage.warning('请填写跟进内容')
    return
  }
  quickSaving.value = true
  try {
    const payload: FollowUpSavePayload = {
      customerId: detail.value.customer.id,
      content,
      followType: quickFollowType.value,
      contactId: quickContactId.value || undefined,
      nextFollowAt: quickNextFollowAt.value || undefined,
    }
    await createFollowUp(payload)
    notifySuccess('跟进记录已添加')
    quickContent.value = ''
    quickNextFollowAt.value = ''
    await openDetailById(detail.value.customer.id)
    await tableRef.value?.reload()
  } catch {
    // handled by http layer
  } finally {
    quickSaving.value = false
  }
}

function contactLabel(contact: ContactView): string {
  return contact.title ? `${contact.contactName}（${contact.title}）` : contact.contactName
}

function transferTypeLabel(type: string): string {
  return type === 'TRANSFER' ? '转移' : '分配'
}

void loadOptions()
</script>

<template>
  <div class="admin-page crm-page">
    <header class="admin-page__head">
      <div>
        <h1>客户管理</h1>
        <p>客户 CRUD、分配/转移、批量操作、导入导出与跟进时间线；列表按当前用户数据范围过滤。</p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="名称/编号/简称/电话"
          clearable
          maxlength="128"
          data-testid="crm-customer-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="负责人">
        <el-select
          v-model="filters.ownerId"
          placeholder="全部"
          clearable
          filterable
          style="width: 150px"
          data-testid="crm-customer-owner-filter"
        >
          <el-option v-for="user in users" :key="user.id" :label="user.name" :value="user.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="级别">
        <DictSelect
          v-model="filters.customerLevel"
          dict-type="crm_customer_level"
          placeholder="全部"
        />
      </el-form-item>
      <el-form-item label="来源">
        <DictSelect
          v-model="filters.customerSource"
          dict-type="crm_customer_source"
          placeholder="全部"
        />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="crm_customer_status" placeholder="全部" />
      </el-form-item>
      <template #advanced>
        <el-form-item label="类型">
          <DictSelect
            v-model="filters.customerType"
            dict-type="crm_customer_type"
            placeholder="全部"
          />
        </el-form-item>
        <el-form-item label="行业">
          <el-input
            v-model="filters.industry"
            placeholder="行业，如 软件"
            clearable
            maxlength="64"
          />
        </el-form-item>
        <el-form-item label="部门">
          <el-select
            v-model="filters.deptId"
            placeholder="全部"
            clearable
            filterable
            style="width: 150px"
          >
            <el-option v-for="dept in depts" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="创建时间">
          <el-date-picker
            v-model="filters.createdRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            value-format="YYYY-MM-DD"
          />
        </el-form-item>
        <el-form-item label="最后联系">
          <el-date-picker
            v-model="filters.lastContactRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            value-format="YYYY-MM-DD"
          />
        </el-form-item>
      </template>
    </SearchForm>

    <ProTable
      ref="tableRef"
      v-model:selection="selection"
      :columns="columns"
      :load="loadCustomers"
      row-key="id"
      selectable
      :page-sizes="[10, 20, 50]"
      data-testid="crm-customer-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'crm:customer:create'"
          type="primary"
          data-testid="crm-customer-create"
          @click="openCreate"
        >
          新增客户
        </el-button>
        <el-button
          v-auth="'crm:customer:assign'"
          :disabled="selection.length === 0"
          data-testid="crm-customer-batch-assign"
          @click="openBatchTransfer('ASSIGN')"
        >
          批量分配
        </el-button>
        <el-button
          v-auth="'crm:customer:transfer'"
          :disabled="selection.length === 0"
          data-testid="crm-customer-batch-transfer"
          @click="openBatchTransfer('TRANSFER')"
        >
          批量转移
        </el-button>
        <el-button
          v-auth="'crm:customer:delete'"
          :disabled="selection.length === 0"
          data-testid="crm-customer-batch-delete"
          @click="removeBatch"
        >
          批量删除
        </el-button>
        <el-button
          v-auth="'crm:customer:import'"
          data-testid="crm-customer-import"
          @click="openImport"
        >
          导入
        </el-button>
        <el-button
          v-auth="'crm:customer:export'"
          :loading="exporting"
          data-testid="crm-customer-export"
          @click="handleExport"
        >
          导出
        </el-button>
        <el-button data-testid="crm-customer-refresh" @click="refresh()">刷新</el-button>
      </template>
      <template #customerLevel="{ row }">
        <DictTag dict-type="crm_customer_level" :value="row.customerLevel" />
      </template>
      <template #customerSource="{ row }">
        <DictTag dict-type="crm_customer_source" :value="row.customerSource" />
      </template>
      <template #status="{ row }">
        <DictTag dict-type="crm_customer_status" :value="row.status" />
      </template>
      <template #lastContactAt="{ row }">{{ formatDateTime(row.lastContactAt) }}</template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button link type="primary" data-testid="crm-customer-detail" @click="openDetail(row)">
          详情
        </el-button>
        <el-button
          v-auth="'crm:customer:update'"
          link
          type="primary"
          data-testid="crm-customer-edit"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <el-button
          v-auth="'crm:customer:assign'"
          link
          type="primary"
          data-testid="crm-customer-assign"
          @click="openAssign(row, 'ASSIGN')"
        >
          分配
        </el-button>
        <ConfirmDelete
          v-auth="'crm:customer:delete'"
          title="删除客户"
          :message="`确认删除客户「${row.customerName}」？`"
          @confirm="removeCustomer(row)"
        >
          删除
        </ConfirmDelete>
      </template>
    </ProTable>

    <!-- create/edit dialog -->
    <el-dialog
      v-model="formVisible"
      :title="editingId ? '编辑客户' : '新增客户'"
      width="680px"
      data-testid="crm-customer-form-dialog"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="客户名称" prop="customerName">
              <el-input
                v-model="form.customerName"
                maxlength="255"
                data-testid="crm-customer-name"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="客户编号">
              <el-input v-model="form.customerNo" maxlength="64" placeholder="留空自动生成" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="客户简称">
              <el-input v-model="form.shortName" maxlength="128" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="客户类型">
              <DictSelect
                v-model="form.customerType"
                dict-type="crm_customer_type"
                :clearable="false"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="客户级别">
              <DictSelect v-model="form.customerLevel" dict-type="crm_customer_level" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="客户来源">
              <DictSelect v-model="form.customerSource" dict-type="crm_customer_source" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="所属行业">
              <el-input v-model="form.industry" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <DictSelect
                v-model="form.status"
                dict-type="crm_customer_status"
                :clearable="false"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="负责人">
              <el-select
                v-model="form.ownerId"
                placeholder="默认当前用户"
                clearable
                filterable
                :disabled="!!editingId"
                style="width: 100%"
                data-testid="crm-customer-owner"
              >
                <el-option
                  v-for="user in users"
                  :key="user.id"
                  :label="user.name"
                  :value="user.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="归属部门">
              <el-select
                v-model="form.deptId"
                placeholder="默认负责人部门"
                clearable
                filterable
                :disabled="!!editingId"
                style="width: 100%"
              >
                <el-option
                  v-for="dept in depts"
                  :key="dept.id"
                  :label="dept.name"
                  :value="dept.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话">
              <el-input v-model="form.phone" maxlength="32" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="邮箱" prop="email">
              <el-input v-model="form.email" maxlength="128" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="网站">
              <el-input v-model="form.website" maxlength="255" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="联系地址">
              <el-input v-model="form.address" maxlength="500" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="备注">
              <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="1000" />
            </el-form-item>
          </el-col>
        </el-row>
        <p v-if="editingId" class="crm-hint">
          负责人与归属部门请通过「分配 / 转移」修改，历史会记录在客户详情中。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          data-testid="crm-customer-save"
          @click="saveCustomer"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <!-- assign / transfer dialog -->
    <el-dialog
      v-model="assignVisible"
      :title="assignMode === 'TRANSFER' ? '客户转移' : '客户分配'"
      width="520px"
      data-testid="crm-customer-assign-dialog"
    >
      <el-form label-width="92px">
        <el-form-item label="操作类型">
          <el-radio-group v-model="assignMode">
            <el-radio value="ASSIGN">分配</el-radio>
            <el-radio value="TRANSFER">转移</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="目标负责人">
          <el-select
            v-model="assignForm.ownerId"
            placeholder="请选择负责人"
            filterable
            style="width: 100%"
            data-testid="crm-customer-assign-owner"
          >
            <el-option
              v-for="user in users"
              :key="user.id"
              :label="`${user.name}${user.deptId ? ' · 部门' + user.deptId : ''}`"
              :value="user.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="目标部门">
          <el-select
            v-model="assignForm.deptId"
            placeholder="默认负责人所属部门"
            clearable
            filterable
            style="width: 100%"
          >
            <el-option v-for="dept in depts" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="原因">
          <el-input v-model="assignForm.reason" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
        <p class="crm-hint">
          {{
            assignBatch ? `批量操作：已选 ${assignTargetIds.length} 个客户` : '单条操作'
          }}；每次分配/转移都会写入历史记录。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="assignVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="assignSaving"
          data-testid="crm-customer-assign-submit"
          @click="submitAssign"
        >
          确认{{ assignMode === 'TRANSFER' ? '转移' : '分配' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- import dialog -->
    <el-dialog
      v-model="importVisible"
      title="导入客户"
      width="520px"
      data-testid="crm-customer-import-dialog"
    >
      <p class="crm-hint">
        请先下载模板，按模板填写后上传 .xlsx（5MB
        以内）。导入异步执行，可在「任务中心」查看进度与逐行错误明细。
      </p>
      <el-button data-testid="crm-import-template" @click="downloadTemplate"
        >下载导入模板</el-button
      >
      <div class="crm-import-file">
        <input
          type="file"
          accept=".xlsx"
          data-testid="crm-import-file"
          @change="onImportFileChange"
        />
      </div>
      <template #footer>
        <el-button @click="importVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="importing"
          :disabled="!importFile"
          data-testid="crm-import-submit"
          @click="submitImport"
        >
          开始导入
        </el-button>
      </template>
    </el-dialog>

    <!-- detail drawer -->
    <el-drawer
      v-model="detailVisible"
      title="客户详情"
      size="65%"
      data-testid="crm-customer-detail-drawer"
    >
      <div v-loading="detailLoading" class="crm-detail">
        <template v-if="detail">
          <el-descriptions :column="2" border data-testid="crm-customer-detail-basic">
            <el-descriptions-item label="客户名称">{{
              detail.customer.customerName
            }}</el-descriptions-item>
            <el-descriptions-item label="客户编号">{{
              detail.customer.customerNo
            }}</el-descriptions-item>
            <el-descriptions-item label="级别">
              <DictTag dict-type="crm_customer_level" :value="detail.customer.customerLevel" />
            </el-descriptions-item>
            <el-descriptions-item label="来源">
              <DictTag dict-type="crm_customer_source" :value="detail.customer.customerSource" />
            </el-descriptions-item>
            <el-descriptions-item label="负责人">{{
              textOrDash(detail.customer.ownerName)
            }}</el-descriptions-item>
            <el-descriptions-item label="部门">{{
              textOrDash(detail.customer.deptName)
            }}</el-descriptions-item>
            <el-descriptions-item label="联系电话">{{
              textOrDash(detail.customer.phone)
            }}</el-descriptions-item>
            <el-descriptions-item label="邮箱">{{
              textOrDash(detail.customer.email)
            }}</el-descriptions-item>
            <el-descriptions-item label="行业">{{
              textOrDash(detail.customer.industry)
            }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <DictTag dict-type="crm_customer_status" :value="detail.customer.status" />
            </el-descriptions-item>
            <el-descriptions-item label="最后联系">{{
              formatDateTime(detail.customer.lastContactAt)
            }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{
              formatDateTime(detail.customer.createdAt)
            }}</el-descriptions-item>
            <el-descriptions-item label="地址" :span="2">{{
              textOrDash(detail.customer.address)
            }}</el-descriptions-item>
            <el-descriptions-item label="备注" :span="2">{{
              textOrDash(detail.customer.remark)
            }}</el-descriptions-item>
          </el-descriptions>

          <h3 class="crm-section-title">联系人（{{ detail.contacts.length }}）</h3>
          <el-table
            :data="detail.contacts"
            size="small"
            border
            data-testid="crm-customer-detail-contacts"
          >
            <el-table-column prop="contactName" label="姓名" width="120" />
            <el-table-column prop="title" label="职位" width="120" />
            <el-table-column prop="mobile" label="手机" width="140" />
            <el-table-column prop="email" label="邮箱" min-width="160" />
            <el-table-column label="主联系人" width="90">
              <template #default="{ row }">
                <el-tag v-if="row.isPrimary === 1" size="small" type="success">主</el-tag>
                <span v-else>—</span>
              </template>
            </el-table-column>
          </el-table>

          <h3 class="crm-section-title">商机（{{ detail.opportunities.length }}）</h3>
          <el-table
            :data="detail.opportunities"
            size="small"
            border
            data-testid="crm-customer-detail-opportunities"
          >
            <el-table-column prop="opportunityName" label="商机名称" min-width="180" />
            <el-table-column label="阶段" width="110">
              <template #default="{ row }">
                <DictTag dict-type="crm_opportunity_stage" :value="row.stage" />
              </template>
            </el-table-column>
            <el-table-column prop="amount" label="金额" width="120" />
            <el-table-column prop="ownerName" label="负责人" width="110" />
          </el-table>

          <h3 class="crm-section-title">分配 / 转移记录（{{ detail.transfers.length }}）</h3>
          <el-table
            :data="detail.transfers"
            size="small"
            border
            data-testid="crm-customer-detail-transfers"
          >
            <el-table-column label="类型" width="80">
              <template #default="{ row }">{{ transferTypeLabel(row.transferType) }}</template>
            </el-table-column>
            <el-table-column prop="fromOwnerName" label="原负责人" width="110" />
            <el-table-column prop="toOwnerName" label="新负责人" width="110" />
            <el-table-column prop="fromDeptName" label="原部门" width="100" />
            <el-table-column prop="toDeptName" label="新部门" width="100" />
            <el-table-column prop="reason" label="原因" min-width="140" />
            <el-table-column label="时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
          </el-table>

          <h3 class="crm-section-title">跟进时间线（最近 {{ detail.followUps.length }} 条）</h3>
          <div class="crm-quick-followup">
            <el-input
              v-model="quickContent"
              type="textarea"
              :rows="2"
              placeholder="新增跟进：记录本次沟通内容…"
              maxlength="5000"
              data-testid="crm-quick-followup-content"
            />
            <div class="crm-quick-followup__row">
              <DictSelect
                v-model="quickFollowType"
                dict-type="crm_follow_type"
                :clearable="false"
              />
              <el-select
                v-model="quickContactId"
                placeholder="关联联系人（可选）"
                clearable
                style="width: 190px"
              >
                <el-option
                  v-for="contact in detail.contacts"
                  :key="contact.id"
                  :label="contactLabel(contact)"
                  :value="contact.id"
                />
              </el-select>
              <el-date-picker
                v-model="quickNextFollowAt"
                type="datetime"
                placeholder="下次跟进时间"
                value-format="YYYY-MM-DD HH:mm:ss"
              />
              <el-button
                v-auth="'crm:followup:create'"
                type="primary"
                :loading="quickSaving"
                data-testid="crm-quick-followup-submit"
                @click="submitQuickFollowUp"
              >
                添加跟进
              </el-button>
            </div>
          </div>
          <el-timeline v-if="detail.followUps.length > 0" data-testid="crm-customer-timeline">
            <el-timeline-item
              v-for="item in detail.followUps"
              :key="item.id"
              :timestamp="formatDateTime(item.createdAt)"
              placement="top"
            >
              <div class="crm-timeline-item">
                <DictTag dict-type="crm_follow_type" :value="item.followType" />
                <span class="crm-timeline-item__user">{{ textOrDash(item.followUserName) }}</span>
              </div>
              <p class="crm-timeline-item__content">{{ item.content }}</p>
              <p v-if="item.result" class="crm-timeline-item__meta">结果：{{ item.result }}</p>
              <p v-if="item.nextFollowAt" class="crm-timeline-item__meta">
                下次跟进：{{ formatDateTime(item.nextFollowAt) }}
              </p>
            </el-timeline-item>
          </el-timeline>
          <el-empty v-else description="暂无跟进记录" :image-size="60" />
        </template>
        <el-empty v-else description="暂无数据" />
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.crm-page :deep(.pro-table) {
  margin-top: 4px;
}

.crm-hint {
  margin: 6px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  line-height: 1.6;
}

.crm-import-file {
  margin-top: 14px;
  padding: 14px;
  border: 1px dashed var(--app-border, #cbd5e1);
  border-radius: 10px;
}

.crm-detail {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 200px;
}

.crm-section-title {
  margin: 16px 0 8px;
  font-size: 14px;
  font-weight: 600;
}

.crm-quick-followup {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  margin-bottom: 12px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 10px;
  background: var(--app-card, #fff);
}

.crm-quick-followup__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.crm-timeline-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.crm-timeline-item__user {
  color: var(--app-text-muted, #64748b);
}

.crm-timeline-item__content {
  margin: 6px 0 0;
  line-height: 1.6;
  white-space: pre-wrap;
}

.crm-timeline-item__meta {
  margin: 4px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}
</style>
