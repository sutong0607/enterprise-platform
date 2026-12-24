<script setup lang="ts">
import { ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import { listBillingEvents, listBillingPayments, refundBillingPayment } from '../../../api/billing'
import type { BillingEventView, BillingPaymentView } from '../../../types/billing'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { formatDateTime } from '../../../utils/format'
import { formatMoney } from '../../../utils/money'
import { notifySuccess } from '../../../utils/notify'

defineOptions({ name: 'BillingPaymentView' })

const PAYMENT_STATUS: Record<string, string> = {
  PENDING: '待支付',
  SUCCESS: '支付成功',
  FAILED: '支付失败',
  REFUNDED: '已退款',
}
const PAYMENT_TYPES: Record<string, 'info' | 'warning' | 'success' | 'danger'> = {
  PENDING: 'warning',
  SUCCESS: 'success',
  FAILED: 'danger',
  REFUNDED: 'info',
}

const activeTab = ref<'payment' | 'event'>('payment')
const paymentTableRef = ref()
const eventTableRef = ref()
const paymentKeyword = ref('')
const paymentStatus = ref('')
const eventType = ref('')
const bizType = ref('')

const paymentColumns: ProTableColumn[] = [
  { key: 'paymentNo', prop: 'paymentNo', label: '支付单号', minWidth: 200 },
  { key: 'billId', prop: 'billId', label: '账单ID', minWidth: 160 },
  { key: 'amount', label: '金额', width: 130, slotName: 'amount' },
  { key: 'channel', prop: 'channel', label: '渠道', width: 80 },
  { key: 'status', label: '状态', width: 90, slotName: 'status' },
  { key: 'providerTxnId', label: '渠道交易号', minWidth: 170, slotName: 'providerTxnId' },
  { key: 'createdAt', label: '创建时间', width: 180, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 90,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

const eventColumns: ProTableColumn[] = [
  { key: 'eventType', prop: 'eventType', label: '事件类型', minWidth: 190 },
  { key: 'bizType', prop: 'bizType', label: '业务类型', width: 110 },
  { key: 'bizKey', prop: 'bizKey', label: '幂等键', minWidth: 240 },
  { key: 'amount', label: '金额', width: 130, slotName: 'amount' },
  { key: 'occurredAt', label: '发生时间', width: 180, slotName: 'occurredAt' },
]

function loadPayments(query: ProTableQuery): Promise<ProTableResult<BillingPaymentView>> {
  return listBillingPayments({
    page: query.page,
    size: query.size,
    keyword: paymentKeyword.value.trim() || undefined,
    status: paymentStatus.value || undefined,
  })
}

function loadEvents(query: ProTableQuery): Promise<ProTableResult<BillingEventView>> {
  return listBillingEvents({
    page: query.page,
    size: query.size,
    eventType: eventType.value || undefined,
    bizType: bizType.value || undefined,
  })
}

async function refreshPayments(): Promise<void> {
  await paymentTableRef.value?.search()
}

async function refreshEvents(): Promise<void> {
  await eventTableRef.value?.search()
}

function switchTab(tab: 'payment' | 'event'): void {
  activeTab.value = tab
  setTimeout(() => {
    if (tab === 'payment') refreshPayments()
    else refreshEvents()
  }, 0)
}

async function refund(row: BillingPaymentView): Promise<void> {
  await ElMessageBox.confirm(
    `确认对支付单「${row.paymentNo}」全额退款？账单已收金额将回退，并写入 PAYMENT_REFUNDED 资金流水。`,
    '支付退款',
    { type: 'warning', confirmButtonText: '退款', cancelButtonText: '取消' },
  )
  const refunded = await refundBillingPayment(row.id, '管理后台退款')
  notifySuccess(`已退款：${refunded.paymentNo}`)
  await refreshPayments()
}
</script>

<template>
  <div class="billing-payment-page" data-testid="billing-payment-page">
    <el-tabs v-model="activeTab" data-testid="billing-payment-tabs" @tab-change="switchTab">
      <el-tab-pane label="支付单" name="payment">
        <div class="page-toolbar">
          <div class="filters">
            <el-input
              v-model="paymentKeyword"
              placeholder="支付单号 / 渠道交易号"
              clearable
              style="width: 230px"
              data-testid="billing-payment-keyword"
              @keyup.enter="refreshPayments"
            />
            <el-select
              v-model="paymentStatus"
              placeholder="状态"
              clearable
              style="width: 130px"
              @change="refreshPayments"
            >
              <el-option label="待支付" value="PENDING" />
              <el-option label="支付成功" value="SUCCESS" />
              <el-option label="支付失败" value="FAILED" />
              <el-option label="已退款" value="REFUNDED" />
            </el-select>
            <el-button data-testid="billing-payment-search" @click="refreshPayments"
              >查询</el-button
            >
          </div>
        </div>

        <el-alert
          type="info"
          :closable="false"
          show-icon
          class="docs-hint"
          title="支付单金额与幂等键由服务端校验；支付结果只接受带 HMAC-SHA256 签名、时间戳与 nonce 的渠道回调（POST /billing/public/payment-callback），重复回调只入账一次。"
        />

        <ProTable
          ref="paymentTableRef"
          :columns="paymentColumns"
          :load="loadPayments"
          row-key="id"
          :page-sizes="[10, 20, 50]"
          data-testid="billing-payment-table"
        >
          <template #amount="{ row }">{{ row.currency }} {{ formatMoney(row.amount) }}</template>
          <template #status="{ row }">
            <el-tag :type="PAYMENT_TYPES[row.status] || 'info'" size="small">
              {{ PAYMENT_STATUS[row.status] || row.status }}
            </el-tag>
          </template>
          <template #providerTxnId="{ row }">{{ row.providerTxnId || '—' }}</template>
          <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
          <template #actions="{ row }">
            <el-button
              v-if="row.status === 'SUCCESS'"
              v-auth="'billing:payment:refund'"
              link
              type="danger"
              data-testid="billing-payment-refund"
              :data-row-id="row.id"
              @click="refund(row)"
              >退款</el-button
            >
            <span v-else class="muted">—</span>
          </template>
        </ProTable>
      </el-tab-pane>

      <el-tab-pane label="资金流水" name="event">
        <div class="page-toolbar">
          <div class="filters">
            <el-select
              v-model="eventType"
              placeholder="事件类型"
              clearable
              style="width: 220px"
              @change="refreshEvents"
              data-testid="billing-event-type-select"
            >
              <el-option label="PAYMENT_CREATED" value="PAYMENT_CREATED" />
              <el-option label="PAYMENT_SUCCEEDED" value="PAYMENT_SUCCEEDED" />
              <el-option label="PAYMENT_FAILED" value="PAYMENT_FAILED" />
              <el-option label="PAYMENT_REFUNDED" value="PAYMENT_REFUNDED" />
              <el-option label="BILL_GENERATED" value="BILL_GENERATED" />
              <el-option label="BILL_PAID" value="BILL_PAID" />
              <el-option label="INVOICE_APPLIED" value="INVOICE_APPLIED" />
              <el-option label="INVOICE_ISSUED" value="INVOICE_ISSUED" />
              <el-option label="SUBSCRIPTION_CREATED" value="SUBSCRIPTION_CREATED" />
              <el-option label="USAGE_REPORTED" value="USAGE_REPORTED" />
            </el-select>
            <el-select
              v-model="bizType"
              placeholder="业务类型"
              clearable
              style="width: 130px"
              @change="refreshEvents"
            >
              <el-option label="PAYMENT" value="PAYMENT" />
              <el-option label="BILL" value="BILL" />
              <el-option label="INVOICE" value="INVOICE" />
              <el-option label="SUBSCRIPTION" value="SUBSCRIPTION" />
              <el-option label="USAGE" value="USAGE" />
            </el-select>
            <el-button data-testid="billing-event-search" @click="refreshEvents">查询</el-button>
          </div>
        </div>

        <ProTable
          ref="eventTableRef"
          :columns="eventColumns"
          :load="loadEvents"
          row-key="id"
          :page-sizes="[10, 20, 50]"
          data-testid="billing-event-table"
        >
          <template #amount="{ row }">
            {{
              row.amount === null || row.amount === undefined
                ? '—'
                : `${row.currency || ''} ${formatMoney(row.amount)}`
            }}
          </template>
          <template #occurredAt="{ row }">{{ formatDateTime(row.occurredAt) }}</template>
        </ProTable>
      </el-tab-pane>
    </el-tabs>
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
}
</style>
