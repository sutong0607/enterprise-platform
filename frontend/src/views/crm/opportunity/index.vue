<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  createOpportunity,
  deleteOpportunity,
  getOpportunity,
  listCustomerOptions,
  listOpportunities,
  moveOpportunityStage,
  submitOpportunityApproval,
  updateOpportunity,
} from '../../../api/crm'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime, textOrDash } from '../../../utils/format'
import type {
  ApprovalSubmitPayload,
  CustomerOption,
  OpportunityDetailView,
  OpportunityQuery,
  OpportunitySavePayload,
  OpportunityView,
  StageMovePayload,
} from '../../../types/crm'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { useCrmOptions } from '../useCrmOptions'

defineOptions({ name: 'CrmOpportunityView' })

const router = useRouter()
const tableRef = ref()
const searching = ref(false)
const customerOptions = ref<CustomerOption[]>([])
const { users, depts, load: loadOptions } = useCrmOptions()

const filters = reactive({
  keyword: '',
  stage: '',
  status: '',
  ownerId: '',
  deptId: '',
  customerId: '',
  expectedRange: [] as string[],
  amountMin: '',
  amountMax: '',
  createdRange: [] as string[],
})

const columns: ProTableColumn[] = [
  { key: 'opportunityNo', prop: 'opportunityNo', label: '商机编号', minWidth: 160 },
  { key: 'opportunityName', prop: 'opportunityName', label: '商机名称', minWidth: 190 },
  { key: 'customerName', prop: 'customerName', label: '客户', minWidth: 150 },
  { key: 'stage', label: '阶段', width: 110, slotName: 'stage' },
  { key: 'amount', label: '预计金额', width: 130, sortable: true, slotName: 'amount' },
  { key: 'winRate', label: '赢单率', width: 90, slotName: 'winRate' },
  {
    key: 'expectedCloseAt',
    label: '预计成交',
    width: 160,
    sortable: true,
    slotName: 'expectedCloseAt',
  },
  { key: 'ownerName', prop: 'ownerName', label: '负责人', width: 110 },
  { key: 'status', label: '状态', width: 92, slotName: 'status' },
  { key: 'approvalStatus', label: '审批状态', width: 108, slotName: 'approvalStatus' },
  {
    key: 'actions',
    label: '操作',
    width: 300,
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

function buildQuery(query: ProTableQuery): OpportunityQuery {
  return {
    ...query,
    keyword: filters.keyword.trim() || undefined,
    stage: filters.stage || undefined,
    status: filters.status || undefined,
    ownerId: filters.ownerId || undefined,
    deptId: filters.deptId || undefined,
    customerId: filters.customerId || undefined,
    expectedCloseStart: filters.expectedRange[0] || undefined,
    expectedCloseEnd: filters.expectedRange[1] || undefined,
    amountMin: filters.amountMin.trim() || undefined,
    amountMax: filters.amountMax.trim() || undefined,
    createdStart: filters.createdRange[0] || undefined,
    createdEnd: filters.createdRange[1] || undefined,
  }
}

function loadOpportunities(query: ProTableQuery): Promise<ProTableResult<OpportunityView>> {
  return listOpportunities(buildQuery(query))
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
  filters.stage = ''
  filters.status = ''
  filters.ownerId = ''
  filters.deptId = ''
  filters.customerId = ''
  filters.expectedRange = []
  filters.amountMin = ''
  filters.amountMax = ''
  filters.createdRange = []
  await handleSearch()
}

function displayAmount(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '—'
  const numberValue = Number(value)
  if (!Number.isFinite(numberValue)) return String(value)
  return numberValue.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

// ------------------------------------------------------------------ create / edit

const formVisible = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  customerId: '',
  opportunityName: '',
  opportunityNo: '',
  ownerId: '',
  stage: 'LEAD',
  amount: '',
  currency: 'CNY',
  winRate: '',
  expectedCloseAt: '',
  description: '',
  nextFollowAt: '',
  discountRate: '',
  contractNo: '',
  contractAmount: '',
})

const rules: FormRules = {
  customerId: [{ required: true, message: '请选择客户', trigger: 'change' }],
  opportunityName: [{ required: true, message: '商机名称不能为空', trigger: 'blur' }],
  amount: [
    {
      validator: (_rule, value, callback) => {
        if (value !== '' && value !== null && value !== undefined && Number(value) < 0) {
          callback(new Error('预计金额不能为负数'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
}

function resetForm(row?: OpportunityView): void {
  form.customerId = row?.customerId ?? ''
  form.opportunityName = row?.opportunityName ?? ''
  form.opportunityNo = row?.opportunityNo ?? ''
  form.ownerId = row?.ownerId ?? ''
  form.stage = row?.stage ?? 'LEAD'
  form.amount = row?.amount !== undefined && row?.amount !== null ? String(row.amount) : ''
  form.currency = row?.currency ?? 'CNY'
  form.winRate = row?.winRate !== undefined && row?.winRate !== null ? String(row.winRate) : ''
  form.expectedCloseAt = row?.expectedCloseAt ?? ''
  form.description = row?.description ?? ''
  form.nextFollowAt = row?.nextFollowAt ?? ''
  form.discountRate =
    row?.discountRate !== null && row?.discountRate !== undefined ? String(row.discountRate) : ''
  form.contractNo = row?.contractNo ?? ''
  form.contractAmount =
    row?.contractAmount !== null && row?.contractAmount !== undefined
      ? String(row.contractAmount)
      : ''
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  formVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: OpportunityView): void {
  editingId.value = row.id
  resetForm(row)
  formVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function buildSavePayload(): OpportunitySavePayload {
  const payload: OpportunitySavePayload = {
    customerId: form.customerId,
    opportunityName: form.opportunityName.trim(),
    opportunityNo: form.opportunityNo.trim() || undefined,
    ownerId: form.ownerId || undefined,
    amount: form.amount === '' ? 0 : Number(form.amount),
    currency: form.currency.trim() || 'CNY',
    description: form.description.trim() || undefined,
  }
  if (!editingId.value) {
    payload.stage = form.stage || 'LEAD'
  }
  if (form.winRate !== '') payload.winRate = Number(form.winRate)
  if (form.expectedCloseAt) payload.expectedCloseAt = form.expectedCloseAt
  if (form.nextFollowAt) payload.nextFollowAt = form.nextFollowAt
  if (form.discountRate !== '') payload.discountRate = Number(form.discountRate)
  if (form.contractNo.trim()) payload.contractNo = form.contractNo.trim()
  if (form.contractAmount !== '') payload.contractAmount = Number(form.contractAmount)
  return payload
}

async function saveOpportunity(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (editingId.value) {
      await updateOpportunity(editingId.value, buildSavePayload())
      notifySuccess('商机已更新')
    } else {
      await createOpportunity(buildSavePayload())
      notifySuccess('商机已创建')
    }
    formVisible.value = false
    await tableRef.value?.reload(!editingId.value)
  } catch {
    // handled by http layer
  } finally {
    saving.value = false
  }
}

async function removeOpportunity(row: OpportunityView): Promise<void> {
  try {
    await deleteOpportunity(row.id)
    notifySuccess('商机已删除')
    await tableRef.value?.reload()
  } catch {
    // handled by http layer
  }
}

// ------------------------------------------------------------------ stage move

const stageVisible = ref(false)
const stageSaving = ref(false)
const stageTarget = ref<OpportunityView | null>(null)
const stageForm = reactive({ stage: '', winRate: '', remark: '' })

function openStage(row: OpportunityView): void {
  stageTarget.value = row
  stageForm.stage = row.stage
  stageForm.winRate = ''
  stageForm.remark = ''
  stageVisible.value = true
}

async function submitStage(): Promise<void> {
  if (!stageTarget.value || stageSaving.value) return
  if (!stageForm.stage) {
    ElMessage.warning('请选择目标阶段')
    return
  }
  stageSaving.value = true
  try {
    const payload: StageMovePayload = { stage: stageForm.stage }
    if (stageForm.remark.trim()) payload.remark = stageForm.remark.trim()
    if (stageForm.winRate !== '') payload.winRate = Number(stageForm.winRate)
    await moveOpportunityStage(stageTarget.value.id, payload)
    notifySuccess('商机阶段已更新')
    stageVisible.value = false
    await tableRef.value?.reload()
    if (detailVisible.value && detail.value?.opportunity.id === stageTarget.value.id) {
      await loadDetail(stageTarget.value.id)
    }
  } catch {
    // handled by http layer
  } finally {
    stageSaving.value = false
  }
}

// ------------------------------------------------------------------ approval

const approvalVisible = ref(false)
const approvalSaving = ref(false)
const approvalTarget = ref<OpportunityView | null>(null)
const approvalForm = reactive({
  defKey: '',
  formKey: '',
  formVersion: '',
  discountRate: '',
  contractNo: '',
  contractAmount: '',
  remark: '',
  formDataJson: '',
})

function openApproval(row: OpportunityView): void {
  approvalTarget.value = row
  approvalForm.defKey = ''
  approvalForm.formKey = ''
  approvalForm.formVersion = ''
  approvalForm.discountRate = row.discountRate !== null ? String(row.discountRate) : ''
  approvalForm.contractNo = row.contractNo ?? ''
  approvalForm.contractAmount = row.contractAmount !== null ? String(row.contractAmount) : ''
  approvalForm.remark = ''
  approvalForm.formDataJson = ''
  approvalVisible.value = true
}

async function submitApproval(): Promise<void> {
  if (!approvalTarget.value || approvalSaving.value) return
  if (!approvalForm.defKey.trim()) {
    ElMessage.warning('defKey 不能为空')
    return
  }
  if (!approvalForm.formKey.trim()) {
    ElMessage.warning('formKey 不能为空')
    return
  }
  let extra: Record<string, unknown> | undefined
  if (approvalForm.formDataJson.trim()) {
    try {
      const parsed: unknown = JSON.parse(approvalForm.formDataJson)
      if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
        throw new Error('not object')
      }
      extra = parsed as Record<string, unknown>
    } catch {
      ElMessage.error('附加表单字段必须是 JSON 对象')
      return
    }
  }
  approvalSaving.value = true
  try {
    const payload: ApprovalSubmitPayload = {
      defKey: approvalForm.defKey.trim(),
      formKey: approvalForm.formKey.trim(),
      remark: approvalForm.remark.trim() || undefined,
      formData: extra,
    }
    if (approvalForm.formVersion !== '') payload.formVersion = Number(approvalForm.formVersion)
    if (approvalForm.discountRate !== '') payload.discountRate = Number(approvalForm.discountRate)
    if (approvalForm.contractNo.trim()) payload.contractNo = approvalForm.contractNo.trim()
    if (approvalForm.contractAmount !== '') {
      payload.contractAmount = Number(approvalForm.contractAmount)
    }
    await submitOpportunityApproval(approvalTarget.value.id, payload)
    notifySuccess('审批已发起，可在审批待办中处理')
    approvalVisible.value = false
    await tableRef.value?.reload()
    if (detailVisible.value && detail.value?.opportunity.id === approvalTarget.value.id) {
      await loadDetail(approvalTarget.value.id)
    }
  } catch {
    // handled by http layer
  } finally {
    approvalSaving.value = false
  }
}

// ------------------------------------------------------------------ detail drawer

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<OpportunityDetailView | null>(null)

async function loadDetail(id: string): Promise<void> {
  detailLoading.value = true
  try {
    detail.value = await getOpportunity(id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

async function openDetail(row: OpportunityView): Promise<void> {
  detailVisible.value = true
  await loadDetail(row.id)
}

void loadOptions()
void loadCustomers()
</script>

<template>
  <div class="admin-page crm-page">
    <header class="admin-page__head">
      <div>
        <h1>商机管理</h1>
        <p>商机 CRUD、高级筛选、阶段流转与看板；合同/折扣审批通过工作流 + 表单引擎发起。</p>
      </div>
      <el-button
        type="primary"
        plain
        data-testid="crm-opportunity-board-link"
        @click="router.push('/crm/opportunity-board')"
      >
        商机看板
      </el-button>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="商机名称 / 编号"
          clearable
          maxlength="128"
          data-testid="crm-opportunity-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="阶段">
        <DictSelect v-model="filters.stage" dict-type="crm_opportunity_stage" placeholder="全部" />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect
          v-model="filters.status"
          dict-type="crm_opportunity_status"
          placeholder="全部"
        />
      </el-form-item>
      <el-form-item label="负责人">
        <el-select
          v-model="filters.ownerId"
          placeholder="全部"
          clearable
          filterable
          style="width: 150px"
          data-testid="crm-opportunity-owner"
        >
          <el-option v-for="user in users" :key="user.id" :label="user.name" :value="user.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="客户">
        <el-select
          v-model="filters.customerId"
          placeholder="全部客户"
          clearable
          filterable
          style="width: 200px"
        >
          <el-option
            v-for="item in customerOptions"
            :key="item.id"
            :label="item.customerName"
            :value="item.id"
          />
        </el-select>
      </el-form-item>
      <template #advanced>
        <el-form-item label="预计成交">
          <el-date-picker
            v-model="filters.expectedRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            value-format="YYYY-MM-DD"
          />
        </el-form-item>
        <el-form-item label="金额区间">
          <el-input v-model="filters.amountMin" placeholder="最小" style="width: 100px" />
          <span class="crm-range-sep">-</span>
          <el-input v-model="filters.amountMax" placeholder="最大" style="width: 100px" />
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
      </template>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadOpportunities"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="crm-opportunity-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'crm:opportunity:create'"
          type="primary"
          data-testid="crm-opportunity-create"
          @click="openCreate"
        >
          新增商机
        </el-button>
        <el-button data-testid="crm-opportunity-refresh" @click="tableRef?.reload()"
          >刷新</el-button
        >
      </template>
      <template #stage="{ row }">
        <DictTag dict-type="crm_opportunity_stage" :value="row.stage" />
      </template>
      <template #amount="{ row }">{{ displayAmount(row.amount) }}</template>
      <template #winRate="{ row }">{{ row.winRate }}%</template>
      <template #expectedCloseAt="{ row }">{{ formatDateTime(row.expectedCloseAt) }}</template>
      <template #status="{ row }">
        <DictTag dict-type="crm_opportunity_status" :value="row.status" />
      </template>
      <template #approvalStatus="{ row }">
        <DictTag
          v-if="row.approvalStatus"
          dict-type="workflow_status"
          :value="row.approvalStatus"
        />
        <span v-else>—</span>
      </template>
      <template #actions="{ row }">
        <el-button
          link
          type="primary"
          data-testid="crm-opportunity-detail"
          @click="openDetail(row)"
        >
          详情
        </el-button>
        <el-button
          v-auth="'crm:opportunity:update'"
          link
          type="primary"
          data-testid="crm-opportunity-edit"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <el-button
          v-auth="'crm:opportunity:stage'"
          link
          type="primary"
          data-testid="crm-opportunity-stage"
          @click="openStage(row)"
        >
          阶段
        </el-button>
        <el-button
          v-auth="'crm:opportunity:approval'"
          link
          type="primary"
          data-testid="crm-opportunity-approval"
          @click="openApproval(row)"
        >
          审批
        </el-button>
        <ConfirmDelete
          v-auth="'crm:opportunity:delete'"
          title="删除商机"
          :message="`确认删除商机「${row.opportunityName}」？`"
          @confirm="removeOpportunity(row)"
        >
          删除
        </ConfirmDelete>
      </template>
    </ProTable>

    <!-- create/edit -->
    <el-dialog
      v-model="formVisible"
      :title="editingId ? '编辑商机' : '新增商机'"
      width="720px"
      data-testid="crm-opportunity-form-dialog"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="客户" prop="customerId">
              <el-select
                v-model="form.customerId"
                placeholder="请选择客户"
                filterable
                :disabled="!!editingId"
                style="width: 100%"
                data-testid="crm-opportunity-customer"
              >
                <el-option
                  v-for="item in customerOptions"
                  :key="item.id"
                  :label="item.customerName"
                  :value="item.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="商机名称" prop="opportunityName">
              <el-input
                v-model="form.opportunityName"
                maxlength="255"
                data-testid="crm-opportunity-name"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="商机编号">
              <el-input v-model="form.opportunityNo" maxlength="64" placeholder="留空自动生成" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="负责人">
              <el-select
                v-model="form.ownerId"
                placeholder="默认客户负责人"
                clearable
                filterable
                style="width: 100%"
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
            <el-form-item label="阶段">
              <DictSelect
                v-model="form.stage"
                dict-type="crm_opportunity_stage"
                :clearable="false"
                :disabled="!!editingId"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="预计金额" prop="amount">
              <el-input
                v-model="form.amount"
                placeholder="0.00"
                data-testid="crm-opportunity-amount"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="币种">
              <el-input v-model="form.currency" maxlength="3" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="赢单概率">
              <el-input v-model="form.winRate" placeholder="0-100，留空按阶段默认" maxlength="3" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="预计成交">
              <el-date-picker
                v-model="form.expectedCloseAt"
                type="datetime"
                placeholder="可选"
                value-format="YYYY-MM-DD HH:mm:ss"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="下次跟进">
              <el-date-picker
                v-model="form.nextFollowAt"
                type="datetime"
                placeholder="可选"
                value-format="YYYY-MM-DD HH:mm:ss"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="折扣率%">
              <el-input v-model="form.discountRate" maxlength="6" placeholder="0-100" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="合同编号">
              <el-input v-model="form.contractNo" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="合同金额">
              <el-input v-model="form.contractAmount" placeholder="0.00" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="描述">
              <el-input v-model="form.description" type="textarea" :rows="2" maxlength="5000" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          data-testid="crm-opportunity-save"
          @click="saveOpportunity"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <!-- stage move -->
    <el-dialog
      v-model="stageVisible"
      title="商机阶段流转"
      width="480px"
      data-testid="crm-stage-dialog"
    >
      <el-form label-width="92px">
        <el-form-item label="当前阶段">
          <DictTag
            v-if="stageTarget"
            dict-type="crm_opportunity_stage"
            :value="stageTarget.stage"
          />
          <span v-if="stageTarget" class="crm-stage-name">{{ stageTarget.opportunityName }}</span>
        </el-form-item>
        <el-form-item label="目标阶段">
          <DictSelect
            v-model="stageForm.stage"
            dict-type="crm_opportunity_stage"
            :clearable="false"
          />
        </el-form-item>
        <el-form-item label="赢单概率">
          <el-input v-model="stageForm.winRate" placeholder="留空按阶段默认" maxlength="3" />
        </el-form-item>
        <el-form-item label="流转说明">
          <el-input v-model="stageForm.remark" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
        <p class="crm-hint">
          流转到 WON/LOST 后状态自动同步且不可再变更阶段；每次流转写入阶段日志。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="stageVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="stageSaving"
          data-testid="crm-stage-submit"
          @click="submitStage"
        >
          确认流转
        </el-button>
      </template>
    </el-dialog>

    <!-- approval -->
    <el-dialog
      v-model="approvalVisible"
      title="发起合同 / 折扣审批"
      width="620px"
      data-testid="crm-approval-dialog"
    >
      <el-form label-width="110px">
        <el-form-item label="流程 defKey">
          <el-input
            v-model="approvalForm.defKey"
            placeholder="如 s10_contract_flow"
            maxlength="64"
            data-testid="crm-approval-defkey"
          />
        </el-form-item>
        <el-form-item label="表单 formKey">
          <el-input
            v-model="approvalForm.formKey"
            placeholder="如 s10_contract"
            maxlength="64"
            data-testid="crm-approval-formkey"
          />
        </el-form-item>
        <el-form-item label="表单版本">
          <el-input
            v-model="approvalForm.formVersion"
            placeholder="留空使用当前 ACTIVE 版本"
            maxlength="8"
          />
        </el-form-item>
        <el-form-item label="折扣率%">
          <el-input
            v-model="approvalForm.discountRate"
            placeholder="0-100"
            maxlength="6"
            data-testid="crm-approval-discount"
          />
        </el-form-item>
        <el-form-item label="合同编号">
          <el-input
            v-model="approvalForm.contractNo"
            maxlength="64"
            data-testid="crm-approval-contract-no"
          />
        </el-form-item>
        <el-form-item label="合同金额">
          <el-input
            v-model="approvalForm.contractAmount"
            placeholder="0.00"
            data-testid="crm-approval-contract-amount"
          />
        </el-form-item>
        <el-form-item label="申请说明">
          <el-input v-model="approvalForm.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
        <el-form-item label="附加表单字段">
          <el-input
            v-model="approvalForm.formDataJson"
            type="textarea"
            :rows="2"
            placeholder='可选 JSON，如 {"approverId":"1"}（用于 FORM_FIELD 审批人）'
            data-testid="crm-approval-formdata"
          />
        </el-form-item>
        <p class="crm-hint">
          通过工作流引擎以 formKey + businessKey
          发起；表单必填/规则由表单引擎校验，审批通过后回写审批状态。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="approvalVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="approvalSaving"
          data-testid="crm-approval-submit"
          @click="submitApproval"
        >
          发起审批
        </el-button>
      </template>
    </el-dialog>

    <!-- detail -->
    <el-drawer
      v-model="detailVisible"
      title="商机详情"
      size="62%"
      data-testid="crm-opportunity-detail-drawer"
    >
      <div v-loading="detailLoading" class="crm-detail">
        <template v-if="detail">
          <el-descriptions :column="2" border>
            <el-descriptions-item label="商机名称">{{
              detail.opportunity.opportunityName
            }}</el-descriptions-item>
            <el-descriptions-item label="商机编号">{{
              detail.opportunity.opportunityNo
            }}</el-descriptions-item>
            <el-descriptions-item label="客户">{{
              textOrDash(detail.opportunity.customerName)
            }}</el-descriptions-item>
            <el-descriptions-item label="负责人"
              >{{ textOrDash(detail.opportunity.ownerName) }} ·
              {{ textOrDash(detail.opportunity.deptName) }}</el-descriptions-item
            >
            <el-descriptions-item label="阶段">
              <DictTag dict-type="crm_opportunity_stage" :value="detail.opportunity.stage" />
            </el-descriptions-item>
            <el-descriptions-item label="状态">
              <DictTag dict-type="crm_opportunity_status" :value="detail.opportunity.status" />
            </el-descriptions-item>
            <el-descriptions-item label="预计金额"
              >{{ displayAmount(detail.opportunity.amount) }}
              {{ detail.opportunity.currency }}</el-descriptions-item
            >
            <el-descriptions-item label="赢单概率"
              >{{ detail.opportunity.winRate }}%</el-descriptions-item
            >
            <el-descriptions-item label="预计成交">{{
              formatDateTime(detail.opportunity.expectedCloseAt)
            }}</el-descriptions-item>
            <el-descriptions-item label="下次跟进">{{
              formatDateTime(detail.opportunity.nextFollowAt)
            }}</el-descriptions-item>
            <el-descriptions-item label="审批状态">
              <DictTag
                v-if="detail.opportunity.approvalStatus"
                dict-type="workflow_status"
                :value="detail.opportunity.approvalStatus"
              />
              <span v-else>—</span>
            </el-descriptions-item>
            <el-descriptions-item label="折扣率"
              >{{ textOrDash(detail.opportunity.discountRate) }}%</el-descriptions-item
            >
            <el-descriptions-item label="合同编号">{{
              textOrDash(detail.opportunity.contractNo)
            }}</el-descriptions-item>
            <el-descriptions-item label="合同金额">{{
              displayAmount(detail.opportunity.contractAmount)
            }}</el-descriptions-item>
            <el-descriptions-item label="描述" :span="2">{{
              textOrDash(detail.opportunity.description)
            }}</el-descriptions-item>
          </el-descriptions>

          <h3 class="crm-section-title">阶段流转记录（{{ detail.stageLogs.length }}）</h3>
          <el-timeline v-if="detail.stageLogs.length > 0" data-testid="crm-opportunity-stage-logs">
            <el-timeline-item
              v-for="log in detail.stageLogs"
              :key="log.id"
              :timestamp="formatDateTime(log.createdAt)"
              placement="top"
            >
              <DictTag dict-type="crm_opportunity_stage" :value="log.fromStage" />
              →
              <DictTag dict-type="crm_opportunity_stage" :value="log.toStage" />
              <span class="crm-log-operator">{{ textOrDash(log.operatorName) }}</span>
              <p v-if="log.remark" class="crm-log-remark">{{ log.remark }}</p>
            </el-timeline-item>
          </el-timeline>
          <el-empty v-else description="暂无阶段流转记录" :image-size="60" />

          <h3 class="crm-section-title">审批记录（{{ detail.approvals.length }}）</h3>
          <el-table
            :data="detail.approvals"
            size="small"
            border
            data-testid="crm-opportunity-approvals"
          >
            <el-table-column prop="defKey" label="流程" width="140" />
            <el-table-column prop="formKey" label="表单" width="120" />
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <DictTag dict-type="workflow_status" :value="row.status" />
              </template>
            </el-table-column>
            <el-table-column prop="discountRate" label="折扣%" width="80" />
            <el-table-column prop="contractNo" label="合同编号" width="130" />
            <el-table-column label="发起时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column prop="remark" label="说明" min-width="140" />
          </el-table>

          <h3 class="crm-section-title">跟进记录（最近 {{ detail.followUps.length }} 条）</h3>
          <el-timeline v-if="detail.followUps.length > 0">
            <el-timeline-item
              v-for="item in detail.followUps"
              :key="item.id"
              :timestamp="formatDateTime(item.createdAt)"
              placement="top"
            >
              <div class="crm-followup-line">
                <DictTag dict-type="crm_follow_type" :value="item.followType" />
                <span>{{ textOrDash(item.followUserName) }}</span>
              </div>
              <p class="crm-followup-content">{{ item.content }}</p>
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

.crm-range-sep {
  margin: 0 6px;
  color: var(--app-text-muted, #64748b);
}

.crm-hint {
  margin: 6px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  line-height: 1.6;
}

.crm-stage-name {
  margin-left: 8px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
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

.crm-log-operator {
  margin-left: 8px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.crm-log-remark {
  margin: 4px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.crm-followup-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.crm-followup-content {
  margin: 6px 0 0;
  line-height: 1.6;
  white-space: pre-wrap;
}
</style>
