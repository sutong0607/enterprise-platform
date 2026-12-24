<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import {
  activateBillingSubscription,
  cancelBillingSubscription,
  changeBillingSubscriptionPlan,
  createBillingSubscription,
  listBillingPlans,
  listBillingSubscriptions,
  renewBillingSubscription,
  reportBillingUsage,
} from '../../../api/billing'
import type { BillingPlanView, BillingSubscriptionView } from '../../../types/billing'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { formatDateTime } from '../../../utils/format'
import { formatMoney } from '../../../utils/money'
import { notifySuccess } from '../../../utils/notify'

defineOptions({ name: 'BillingSubscriptionView' })

const STATUS_LABELS: Record<string, string> = {
  PENDING: '待生效',
  ACTIVE: '生效',
  CANCELLED: '已取消',
  EXPIRED: '已过期',
}
const STATUS_TYPES: Record<string, 'info' | 'success' | 'warning' | 'danger'> = {
  PENDING: 'warning',
  ACTIVE: 'success',
  CANCELLED: 'info',
  EXPIRED: 'danger',
}

const tableRef = ref()
const keyword = ref('')
const status = ref('')
const plans = ref<BillingPlanView[]>([])

const createVisible = ref(false)
const createForm = reactive({ planId: '', startAt: '', autoRenew: false, remark: '' })
const createSaving = ref(false)

const changeVisible = ref(false)
const changeTarget = ref<BillingSubscriptionView | null>(null)
const changePlanId = ref('')

const usageVisible = ref(false)
const usageTarget = ref<BillingSubscriptionView | null>(null)
const usageForm = reactive({ metricCode: '', quantity: '1', dedupeKey: '' })
const usageSaving = ref(false)

const columns: ProTableColumn[] = [
  { key: 'subscriptionNo', prop: 'subscriptionNo', label: '订阅编号', minWidth: 200 },
  { key: 'planName', label: '套餐', minWidth: 140, slotName: 'planName' },
  { key: 'status', label: '状态', width: 90, slotName: 'status' },
  { key: 'period', label: '有效期', width: 300, slotName: 'period' },
  { key: 'price', label: '价格', width: 130, slotName: 'price' },
  { key: 'quotas', label: '配额使用', minWidth: 230, slotName: 'quotas' },
  {
    key: 'actions',
    label: '操作',
    width: 290,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadSubscriptions(query: ProTableQuery): Promise<ProTableResult<BillingSubscriptionView>> {
  return listBillingSubscriptions({
    page: query.page,
    size: query.size,
    keyword: keyword.value.trim() || undefined,
    status: status.value || undefined,
  })
}

async function refresh(): Promise<void> {
  await tableRef.value?.search()
}

async function loadPlans(): Promise<void> {
  const result = await listBillingPlans({ page: 1, size: 100, status: 'ENABLED' })
  plans.value = result.list
}

async function openCreate(): Promise<void> {
  await loadPlans()
  createForm.planId = ''
  createForm.startAt = ''
  createForm.autoRenew = false
  createForm.remark = ''
  createVisible.value = true
}

async function submitCreate(): Promise<void> {
  if (!createForm.planId) {
    ElMessage.warning('请选择套餐')
    return
  }
  createSaving.value = true
  try {
    const created = await createBillingSubscription({
      planId: createForm.planId,
      startAt: createForm.startAt.trim() || undefined,
      autoRenew: createForm.autoRenew,
      remark: createForm.remark.trim() || undefined,
    })
    notifySuccess(created.status === 'PENDING' ? '订阅已创建（待生效）' : '订阅已开通')
    createVisible.value = false
    await refresh()
  } finally {
    createSaving.value = false
  }
}

async function activate(row: BillingSubscriptionView): Promise<void> {
  await activateBillingSubscription(row.id)
  notifySuccess('订阅已激活')
  await refresh()
}

async function renew(row: BillingSubscriptionView): Promise<void> {
  await ElMessageBox.confirm(
    `确认续费订阅「${row.subscriptionNo}」？到期时间将顺延一个计费周期。`,
    '续费订阅',
    { type: 'warning', confirmButtonText: '续费', cancelButtonText: '取消' },
  )
  const renewed = await renewBillingSubscription(row.id)
  notifySuccess(`已续费，新到期时间：${formatDateTime(renewed.endAt)}`)
  await refresh()
}

async function cancel(row: BillingSubscriptionView): Promise<void> {
  await ElMessageBox.confirm(`确认取消订阅「${row.subscriptionNo}」？`, '取消订阅', {
    type: 'warning',
    confirmButtonText: '取消订阅',
    cancelButtonText: '返回',
  })
  await cancelBillingSubscription(row.id, '管理后台取消')
  notifySuccess('订阅已取消')
  await refresh()
}

async function openChange(row: BillingSubscriptionView): Promise<void> {
  await loadPlans()
  changeTarget.value = row
  changePlanId.value = row.planId
  changeVisible.value = true
}

async function submitChange(): Promise<void> {
  if (!changeTarget.value || !changePlanId.value) {
    ElMessage.warning('请选择目标套餐')
    return
  }
  const changed = await changeBillingSubscriptionPlan(changeTarget.value.id, changePlanId.value)
  notifySuccess(`套餐已变更：${changed.planName}（版本 ${changed.planVersion}）`)
  changeVisible.value = false
  await refresh()
}

function openUsage(row: BillingSubscriptionView): void {
  usageTarget.value = row
  usageForm.metricCode = row.quotas[0]?.metricCode ?? ''
  usageForm.quantity = '1'
  usageForm.dedupeKey = ''
  usageVisible.value = true
}

async function submitUsage(): Promise<void> {
  const target = usageTarget.value
  if (!target) return
  if (!usageForm.metricCode) {
    ElMessage.warning('请选择计量指标')
    return
  }
  const quantity = Number(usageForm.quantity)
  if (!Number.isFinite(quantity) || quantity <= 0) {
    ElMessage.warning('用量必须大于 0')
    return
  }
  usageSaving.value = true
  try {
    const result = await reportBillingUsage({
      subscriptionId: target.id,
      metricCode: usageForm.metricCode,
      quantity: usageForm.quantity,
      source: 'API',
      dedupeKey: usageForm.dedupeKey.trim() || undefined,
    })
    notifySuccess(
      result.duplicate
        ? '幂等重复上报，本次未重复计量'
        : `用量已上报：${result.usage.metricName} +${formatMoney(result.usage.quantity)}`,
    )
    usageVisible.value = false
    await refresh()
  } finally {
    usageSaving.value = false
  }
}

function hasQuotaOver(row: BillingSubscriptionView): boolean {
  return row.quotas.some((q) => Number(q.usedQuota) > Number(q.includedQuota))
}

function quotaText(row: BillingSubscriptionView): string {
  return row.quotas
    .map((q) => `${q.metricName} ${formatMoney(q.usedQuota, 0)}/${formatMoney(q.includedQuota, 0)}`)
    .join(' · ')
}
</script>

<template>
  <div class="billing-subscription-page" data-testid="billing-subscription-page">
    <div class="page-toolbar">
      <div class="filters">
        <el-input
          v-model="keyword"
          placeholder="订阅编号 / 套餐名称"
          clearable
          style="width: 220px"
          data-testid="billing-subscription-keyword"
          @keyup.enter="refresh"
        />
        <el-select
          v-model="status"
          placeholder="状态"
          clearable
          style="width: 130px"
          @change="refresh"
        >
          <el-option label="待生效" value="PENDING" />
          <el-option label="生效" value="ACTIVE" />
          <el-option label="已取消" value="CANCELLED" />
          <el-option label="已过期" value="EXPIRED" />
        </el-select>
        <el-button data-testid="billing-subscription-search" @click="refresh">查询</el-button>
      </div>
      <el-button
        v-auth="'billing:subscription:create'"
        type="primary"
        data-testid="billing-subscription-create"
        @click="openCreate"
      >
        开通订阅
      </el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="docs-hint"
      title="状态机：待生效 → 生效 → 已取消 / 已过期。同一租户仅允许一个待生效/生效中的订阅。配额用尽时按套餐策略 REJECT（拒绝上报）或 OVERAGE（超额计费）。"
    />

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadSubscriptions"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="billing-subscription-table"
    >
      <template #planName="{ row }">
        {{ row.planName }} <el-tag size="small" type="info">v{{ row.planVersion }}</el-tag>
      </template>
      <template #status="{ row }">
        <el-tag :type="STATUS_TYPES[row.status] || 'info'" size="small">
          {{ STATUS_LABELS[row.status] || row.status }}
        </el-tag>
      </template>
      <template #period="{ row }">
        <div>{{ formatDateTime(row.startAt) }}</div>
        <div class="muted">→ {{ formatDateTime(row.endAt) }}</div>
      </template>
      <template #price="{ row }">{{ row.currency }} {{ formatMoney(row.price) }}</template>
      <template #quotas="{ row }">
        <div :class="{ over: hasQuotaOver(row) }">
          {{ row.quotas.length ? quotaText(row) : '无配额项' }}
        </div>
      </template>
      <template #actions="{ row }">
        <el-button
          v-if="row.status === 'PENDING'"
          v-auth="'billing:subscription:update'"
          link
          type="success"
          data-testid="billing-subscription-activate"
          :data-row-id="row.id"
          @click="activate(row)"
          >激活</el-button
        >
        <el-button
          v-if="row.status === 'ACTIVE'"
          v-auth="'billing:subscription:update'"
          link
          type="primary"
          data-testid="billing-subscription-renew"
          :data-row-id="row.id"
          @click="renew(row)"
          >续费</el-button
        >
        <el-button
          v-if="row.status === 'PENDING' || row.status === 'ACTIVE'"
          v-auth="'billing:subscription:update'"
          link
          type="primary"
          data-testid="billing-subscription-change"
          :data-row-id="row.id"
          @click="openChange(row)"
          >变更</el-button
        >
        <el-button
          v-if="row.status === 'ACTIVE'"
          v-auth="'billing:usage:report'"
          link
          type="primary"
          data-testid="billing-subscription-usage"
          :data-row-id="row.id"
          @click="openUsage(row)"
          >上报用量</el-button
        >
        <el-button
          v-if="row.status === 'PENDING' || row.status === 'ACTIVE'"
          v-auth="'billing:subscription:update'"
          link
          type="danger"
          data-testid="billing-subscription-cancel"
          :data-row-id="row.id"
          @click="cancel(row)"
          >取消</el-button
        >
      </template>
    </ProTable>

    <el-dialog
      v-model="createVisible"
      title="开通订阅"
      width="520px"
      data-testid="billing-subscription-dialog"
    >
      <el-form label-width="100px" @submit.prevent>
        <el-form-item label="套餐" required>
          <el-select
            v-model="createForm.planId"
            placeholder="选择启用中的套餐"
            style="width: 100%"
            data-testid="billing-subscription-plan-select"
          >
            <el-option
              v-for="plan in plans"
              :key="plan.id"
              :label="`${plan.planName}（${plan.planCode}）`"
              :value="plan.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="生效时间">
          <el-input
            v-model="createForm.startAt"
            placeholder="留空=立即生效；格式 yyyy-MM-ddTHH:mm:ss"
            data-testid="billing-subscription-start-input"
          />
        </el-form-item>
        <el-form-item label="自动续费">
          <el-switch v-model="createForm.autoRenew" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="createSaving"
          data-testid="billing-subscription-submit"
          @click="submitCreate"
          >确认开通</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="changeVisible"
      title="变更套餐"
      width="520px"
      data-testid="billing-subscription-change-dialog"
    >
      <p class="muted">
        变更后采用目标套餐的新版本快照并重置配额用量；到期时间按新计费周期从订阅开始时间起算。
      </p>
      <el-select
        v-model="changePlanId"
        placeholder="选择目标套餐"
        style="width: 100%"
        data-testid="billing-subscription-change-select"
      >
        <el-option
          v-for="plan in plans"
          :key="plan.id"
          :label="`${plan.planName}（${plan.planCode}）`"
          :value="plan.id"
        />
      </el-select>
      <template #footer>
        <el-button @click="changeVisible = false">取消</el-button>
        <el-button
          type="primary"
          data-testid="billing-subscription-change-submit"
          @click="submitChange"
          >确认变更</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="usageVisible"
      title="上报用量"
      width="520px"
      data-testid="billing-usage-dialog"
    >
      <el-form label-width="100px" @submit.prevent>
        <el-form-item label="订阅">{{ usageTarget?.subscriptionNo }}</el-form-item>
        <el-form-item label="计量指标" required>
          <el-select
            v-model="usageForm.metricCode"
            style="width: 100%"
            data-testid="billing-usage-metric-select"
          >
            <el-option
              v-for="quota in usageTarget?.quotas || []"
              :key="quota.metricCode"
              :label="`${quota.metricName}（已用 ${formatMoney(quota.usedQuota, 0)} / 配额 ${formatMoney(quota.includedQuota, 0)}）`"
              :value="quota.metricCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="本次用量" required>
          <el-input
            v-model="usageForm.quantity"
            placeholder="如 5 或 1.5000"
            data-testid="billing-usage-quantity-input"
          />
        </el-form-item>
        <el-form-item label="幂等键">
          <el-input
            v-model="usageForm.dedupeKey"
            placeholder="留空自动生成；相同键只计量一次"
            data-testid="billing-usage-dedupe-input"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="usageVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="usageSaving"
          data-testid="billing-usage-submit"
          @click="submitUsage"
          >上报</el-button
        >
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
.muted {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.over {
  color: var(--el-color-danger);
}
</style>
