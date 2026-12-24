<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import {
  createBillingPlan,
  deleteBillingPlan,
  listBillingPlans,
  updateBillingPlan,
} from '../../../api/billing'
import type {
  BillingPlanQuotaSave,
  BillingPlanSavePayload,
  BillingPlanView,
} from '../../../types/billing'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { formatDateTime } from '../../../utils/format'
import { formatMoney } from '../../../utils/money'
import { notifySuccess } from '../../../utils/notify'

defineOptions({ name: 'BillingPlanView' })

const tableRef = ref()
const keyword = ref('')
const status = ref('')
const saving = ref(false)
const dialogVisible = ref(false)
const editingId = ref<string | null>(null)

const form = reactive<{
  planCode: string
  planName: string
  description: string
  billingCycle: 'MONTH' | 'YEAR'
  price: string
  currency: string
  overagePolicy: 'REJECT' | 'OVERAGE'
  status: 'ENABLED' | 'DISABLED'
  quotas: BillingPlanQuotaSave[]
}>({
  planCode: '',
  planName: '',
  description: '',
  billingCycle: 'MONTH',
  price: '0.0000',
  currency: 'CNY',
  overagePolicy: 'REJECT',
  status: 'ENABLED',
  quotas: [],
})

const columns: ProTableColumn[] = [
  { key: 'planCode', prop: 'planCode', label: '套餐编码', minWidth: 140 },
  { key: 'planName', prop: 'planName', label: '套餐名称', minWidth: 150 },
  { key: 'billingCycle', label: '周期', width: 80, slotName: 'billingCycle' },
  { key: 'price', label: '周期价格', width: 140, slotName: 'price' },
  { key: 'overagePolicy', label: '超配额策略', width: 110, slotName: 'overagePolicy' },
  { key: 'planVersion', prop: 'planVersion', label: '版本', width: 70 },
  { key: 'status', label: '状态', width: 90, slotName: 'status' },
  { key: 'updatedAt', label: '更新时间', width: 180, slotName: 'updatedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 170,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadPlans(query: ProTableQuery): Promise<ProTableResult<BillingPlanView>> {
  return listBillingPlans({
    page: query.page,
    size: query.size,
    keyword: keyword.value.trim() || undefined,
    status: status.value || undefined,
  })
}

async function refresh(): Promise<void> {
  await tableRef.value?.search()
}

function emptyQuota(): BillingPlanQuotaSave {
  return { metricCode: '', metricName: '', includedQuota: '0.0000', overageUnitPrice: '0.0000' }
}

function resetForm(): void {
  form.planCode = ''
  form.planName = ''
  form.description = ''
  form.billingCycle = 'MONTH'
  form.price = '0.0000'
  form.currency = 'CNY'
  form.overagePolicy = 'REJECT'
  form.status = 'ENABLED'
  form.quotas = []
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  form.quotas = [emptyQuota()]
  dialogVisible.value = true
}

function openEdit(row: BillingPlanView): void {
  editingId.value = row.id
  form.planCode = row.planCode
  form.planName = row.planName
  form.description = row.description ?? ''
  form.billingCycle = row.billingCycle === 'YEAR' ? 'YEAR' : 'MONTH'
  form.price = String(row.price)
  form.currency = row.currency
  form.overagePolicy = row.overagePolicy === 'OVERAGE' ? 'OVERAGE' : 'REJECT'
  form.status = row.status === 'DISABLED' ? 'DISABLED' : 'ENABLED'
  form.quotas = (row.quotas ?? []).map((q) => ({
    metricCode: q.metricCode,
    metricName: q.metricName,
    includedQuota: String(q.includedQuota),
    overageUnitPrice: String(q.overageUnitPrice),
    sortNo: q.sortNo,
  }))
  dialogVisible.value = true
}

function addQuota(): void {
  form.quotas.push(emptyQuota())
}

function removeQuota(index: number): void {
  form.quotas.splice(index, 1)
}

function trimmed(value: string): string {
  return value.trim()
}

async function submitPlan(): Promise<void> {
  const planCode = trimmed(form.planCode)
  const planName = trimmed(form.planName)
  if (!planCode || !planName) {
    ElMessage.warning('请填写套餐编码与套餐名称')
    return
  }
  const quotas: BillingPlanQuotaSave[] = []
  for (const quota of form.quotas) {
    const metricCode = trimmed(quota.metricCode)
    const metricName = trimmed(quota.metricName)
    if (!metricCode && !metricName) continue
    if (!metricCode || !metricName) {
      ElMessage.warning('配额项的指标编码与指标名称都必须填写')
      return
    }
    quotas.push({
      metricCode,
      metricName,
      includedQuota: String(quota.includedQuota || '0'),
      overageUnitPrice: String(quota.overageUnitPrice || '0'),
      sortNo: quotas.length,
    })
  }
  const payload: BillingPlanSavePayload = {
    planCode,
    planName,
    description: trimmed(form.description) || null,
    billingCycle: form.billingCycle,
    price: String(form.price || '0'),
    currency: form.currency.trim() || 'CNY',
    overagePolicy: form.overagePolicy,
    status: form.status,
    quotas,
  }
  saving.value = true
  try {
    if (editingId.value) {
      await updateBillingPlan(editingId.value, payload)
      notifySuccess('套餐已更新（套餐版本 +1，已有订阅仍保留旧快照）')
    } else {
      await createBillingPlan(payload)
      notifySuccess('套餐已创建')
    }
    dialogVisible.value = false
    await refresh()
  } finally {
    saving.value = false
  }
}

async function removePlan(row: BillingPlanView): Promise<void> {
  await ElMessageBox.confirm(
    `确认删除套餐「${row.planName}」？存在待生效/生效中的订阅时后端会拒绝。`,
    '删除套餐',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  )
  await deleteBillingPlan(row.id)
  notifySuccess('套餐已删除')
  await refresh()
}
</script>

<template>
  <div class="billing-plan-page" data-testid="billing-plan-page">
    <div class="page-toolbar">
      <div class="filters">
        <el-input
          v-model="keyword"
          placeholder="套餐编码 / 名称"
          clearable
          style="width: 220px"
          data-testid="billing-plan-keyword"
          @keyup.enter="refresh"
        />
        <el-select
          v-model="status"
          placeholder="状态"
          clearable
          style="width: 120px"
          @change="refresh"
        >
          <el-option label="启用" value="ENABLED" />
          <el-option label="停用" value="DISABLED" />
        </el-select>
        <el-button data-testid="billing-plan-search" @click="refresh">查询</el-button>
      </div>
      <el-button
        v-auth="'billing:plan:create'"
        type="primary"
        data-testid="billing-plan-create"
        @click="openCreate"
      >
        新建套餐
      </el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="docs-hint"
      title="金额与配额均为 DECIMAL(18,4)，由服务端 BigDecimal 计算（HALF_UP 4 位）。修改套餐会提升版本号，已开通订阅保留套餐版本与配额快照。"
    />

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadPlans"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="billing-plan-table"
    >
      <template #billingCycle="{ row }">
        {{ row.billingCycle === 'YEAR' ? '按年' : '按月' }}
      </template>
      <template #price="{ row }"> {{ row.currency }} {{ formatMoney(row.price) }} </template>
      <template #overagePolicy="{ row }">
        <el-tag :type="row.overagePolicy === 'OVERAGE' ? 'warning' : 'info'" size="small">
          {{ row.overagePolicy === 'OVERAGE' ? '超额计费' : '拒绝超额' }}
        </el-tag>
      </template>
      <template #status="{ row }">
        <el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'" size="small">
          {{ row.status === 'ENABLED' ? '启用' : '停用' }}
        </el-tag>
      </template>
      <template #updatedAt="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'billing:plan:update'"
          link
          type="primary"
          data-testid="billing-plan-edit"
          :data-row-id="row && row.id"
          @click="openEdit(row)"
          >编辑</el-button
        >
        <el-button
          v-auth="'billing:plan:delete'"
          link
          type="danger"
          data-testid="billing-plan-delete"
          :data-row-id="row && row.id"
          @click="removePlan(row)"
          >删除</el-button
        >
      </template>
    </ProTable>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑套餐' : '新建套餐'"
      width="780px"
      data-testid="billing-plan-dialog"
    >
      <el-form label-width="110px" @submit.prevent>
        <el-form-item label="套餐编码" required>
          <el-input
            v-model="form.planCode"
            maxlength="64"
            placeholder="如：BASIC"
            data-testid="billing-plan-code-input"
          />
        </el-form-item>
        <el-form-item label="套餐名称" required>
          <el-input
            v-model="form.planName"
            maxlength="128"
            placeholder="如：基础套餐"
            data-testid="billing-plan-name-input"
          />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
        <el-form-item label="计费周期" required>
          <el-radio-group v-model="form.billingCycle" data-testid="billing-plan-cycle-input">
            <el-radio value="MONTH">按月</el-radio>
            <el-radio value="YEAR">按年</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="周期价格" required>
          <el-input
            v-model="form.price"
            placeholder="如 99.9900"
            data-testid="billing-plan-price-input"
          >
            <template #append>{{ form.currency }}</template>
          </el-input>
        </el-form-item>
        <el-form-item label="币种">
          <el-input v-model="form.currency" maxlength="8" style="width: 140px" />
        </el-form-item>
        <el-form-item label="超配额策略">
          <el-select
            v-model="form.overagePolicy"
            style="width: 200px"
            data-testid="billing-plan-policy-input"
          >
            <el-option label="拒绝超额（REJECT）" value="REJECT" />
            <el-option label="超额计费（OVERAGE）" value="OVERAGE" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width: 160px">
            <el-option label="启用" value="ENABLED" />
            <el-option label="停用" value="DISABLED" />
          </el-select>
        </el-form-item>
        <el-form-item label="配额项">
          <div class="quota-list">
            <div v-for="(quota, index) in form.quotas" :key="index" class="quota-row">
              <el-input
                v-model="quota.metricCode"
                placeholder="指标编码，如 api_calls"
                data-testid="billing-plan-quota-code"
              />
              <el-input
                v-model="quota.metricName"
                placeholder="指标名称"
                data-testid="billing-plan-quota-name"
              />
              <el-input
                v-model="quota.includedQuota"
                placeholder="包含配额"
                data-testid="billing-plan-quota-included"
              />
              <el-input
                v-model="quota.overageUnitPrice"
                placeholder="超额单价"
                data-testid="billing-plan-quota-unit"
              />
              <el-button
                link
                type="danger"
                data-testid="billing-plan-quota-remove"
                @click="removeQuota(index)"
              >
                移除
              </el-button>
            </div>
            <el-button link type="primary" data-testid="billing-plan-add-quota" @click="addQuota">
              + 添加配额项
            </el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          data-testid="billing-plan-submit"
          @click="submitPlan"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.filters {
  display: flex;
  gap: 8px;
  align-items: center;
}
.docs-hint {
  margin-bottom: 12px;
}
.quota-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.quota-row {
  display: grid;
  grid-template-columns: 1.1fr 1.1fr 0.9fr 0.9fr auto;
  gap: 6px;
  align-items: center;
}
</style>
