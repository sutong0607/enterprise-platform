<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import {
  applyBillingInvoice,
  cancelBillingInvoice,
  createBillingPayment,
  generateBillingBill,
  getBillingBillDownloadUrl,
  getBillingInvoiceDownloadUrl,
  issueBillingInvoice,
  listBillingBills,
  listBillingInvoices,
  rejectBillingInvoice,
} from '../../../api/billing'
import type { BillingBillView, BillingInvoiceView } from '../../../types/billing'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'
import { formatDateTime } from '../../../utils/format'
import { formatMoney } from '../../../utils/money'
import { notifySuccess } from '../../../utils/notify'

defineOptions({ name: 'BillingBillView' })

const BILL_STATUS: Record<string, string> = { ISSUED: '已出账', PAID: '已支付', VOID: '已作废' }
const BILL_TYPES: Record<string, 'warning' | 'success' | 'info' | 'danger'> = {
  ISSUED: 'warning',
  PAID: 'success',
  VOID: 'info',
}
const INVOICE_STATUS: Record<string, string> = {
  APPLIED: '已申请',
  ISSUED: '已开具',
  REJECTED: '已驳回',
  CANCELLED: '已撤销',
}
const INVOICE_TYPES: Record<string, 'warning' | 'success' | 'danger' | 'info'> = {
  APPLIED: 'warning',
  ISSUED: 'success',
  REJECTED: 'danger',
  CANCELLED: 'info',
}

const activeTab = ref<'bill' | 'invoice'>('bill')
const billTableRef = ref()
const invoiceTableRef = ref()
const billKeyword = ref('')
const billStatus = ref('')
const invoiceKeyword = ref('')
const invoiceStatus = ref('')

const generateVisible = ref(false)
const generateForm = reactive({ subscriptionId: '', periodStart: '' })
const generateSaving = ref(false)

const detailVisible = ref(false)
const detailBill = ref<BillingBillView | null>(null)

const invoiceVisible = ref(false)
const invoiceTarget = ref<BillingBillView | null>(null)
const invoiceForm = reactive({ title: '', taxNo: '', email: '' })
const invoiceSaving = ref(false)

const paymentVisible = ref(false)
const paymentTarget = ref<BillingBillView | null>(null)
const paymentForm = reactive({ amount: '', idempotencyKey: '', channel: 'MOCK' })
const paymentSaving = ref(false)

const billColumns: ProTableColumn[] = [
  { key: 'billNo', prop: 'billNo', label: '账单号', minWidth: 200 },
  { key: 'planName', prop: 'planName', label: '套餐', minWidth: 130 },
  { key: 'period', label: '账期', width: 290, slotName: 'period' },
  { key: 'totalAmount', label: '应收', width: 130, slotName: 'totalAmount' },
  { key: 'paidAmount', label: '已收', width: 130, slotName: 'paidAmount' },
  { key: 'status', label: '状态', width: 90, slotName: 'status' },
  {
    key: 'actions',
    label: '操作',
    width: 350,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

const invoiceColumns: ProTableColumn[] = [
  { key: 'invoiceNo', prop: 'invoiceNo', label: '发票号', minWidth: 200 },
  { key: 'title', prop: 'title', label: '抬头', minWidth: 150 },
  { key: 'amount', label: '金额', width: 140, slotName: 'amount' },
  { key: 'status', label: '状态', width: 90, slotName: 'status' },
  { key: 'appliedAt', label: '申请时间', width: 180, slotName: 'appliedAt' },
  { key: 'issuedAt', label: '开具时间', width: 180, slotName: 'issuedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 260,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadBills(query: ProTableQuery): Promise<ProTableResult<BillingBillView>> {
  return listBillingBills({
    page: query.page,
    size: query.size,
    keyword: billKeyword.value.trim() || undefined,
    status: billStatus.value || undefined,
  })
}

function loadInvoices(query: ProTableQuery): Promise<ProTableResult<BillingInvoiceView>> {
  return listBillingInvoices({
    page: query.page,
    size: query.size,
    keyword: invoiceKeyword.value.trim() || undefined,
    status: invoiceStatus.value || undefined,
  })
}

async function refreshBills(): Promise<void> {
  await billTableRef.value?.search()
}

async function refreshInvoices(): Promise<void> {
  await invoiceTableRef.value?.search()
}

function switchTab(tab: 'bill' | 'invoice'): void {
  activeTab.value = tab
  setTimeout(() => {
    if (tab === 'bill') refreshBills()
    else refreshInvoices()
  }, 0)
}

function openGenerate(): void {
  generateForm.subscriptionId = ''
  generateForm.periodStart = ''
  generateVisible.value = true
}

async function submitGenerate(): Promise<void> {
  generateSaving.value = true
  try {
    const bill = await generateBillingBill({
      subscriptionId: generateForm.subscriptionId.trim() || undefined,
      periodStart: generateForm.periodStart.trim() || undefined,
    })
    notifySuccess(
      `账单已生成：${bill.billNo}，应收 ${bill.currency} ${formatMoney(bill.totalAmount)}`,
    )
    generateVisible.value = false
    await refreshBills()
  } finally {
    generateSaving.value = false
  }
}

function openDetail(row: BillingBillView): void {
  detailBill.value = row
  detailVisible.value = true
}

function openInvoice(row: BillingBillView): void {
  invoiceTarget.value = row
  invoiceForm.title = ''
  invoiceForm.taxNo = ''
  invoiceForm.email = ''
  invoiceVisible.value = true
}

async function submitInvoice(): Promise<void> {
  if (!invoiceTarget.value) return
  if (!invoiceForm.title.trim()) {
    ElMessage.warning('请填写发票抬头')
    return
  }
  invoiceSaving.value = true
  try {
    await applyBillingInvoice({
      billId: invoiceTarget.value.id,
      title: invoiceForm.title.trim(),
      taxNo: invoiceForm.taxNo.trim() || undefined,
      email: invoiceForm.email.trim() || undefined,
    })
    notifySuccess('发票申请已提交')
    invoiceVisible.value = false
    switchTab('invoice')
  } finally {
    invoiceSaving.value = false
  }
}

function openPayment(row: BillingBillView): void {
  paymentTarget.value = row
  paymentForm.amount = String(row.outstandingAmount)
  paymentForm.idempotencyKey = `pay-${row.billNo}`
  paymentForm.channel = 'MOCK'
  paymentVisible.value = true
}

async function submitPayment(): Promise<void> {
  if (!paymentTarget.value) return
  paymentSaving.value = true
  try {
    const payment = await createBillingPayment({
      billId: paymentTarget.value.id,
      amount: paymentForm.amount.trim() || undefined,
      channel: paymentForm.channel.trim() || 'MOCK',
      idempotencyKey: paymentForm.idempotencyKey.trim() || undefined,
    })
    notifySuccess(`支付单已创建：${payment.paymentNo}（${payment.status}）`)
    paymentVisible.value = false
  } finally {
    paymentSaving.value = false
  }
}

function openSigned(url: string): void {
  window.open(url, '_blank')
}

async function downloadBill(row: BillingBillView): Promise<void> {
  const signed = await getBillingBillDownloadUrl(row.id)
  openSigned(signed.url)
  notifySuccess('已生成账单下载链接（短时效签名 URL）')
}

async function issueInvoice(row: BillingInvoiceView): Promise<void> {
  const issued = await issueBillingInvoice(row.id)
  notifySuccess(`发票已开具：${issued.invoiceNo}`)
  await refreshInvoices()
}

async function rejectInvoice(row: BillingInvoiceView): Promise<void> {
  await ElMessageBox.confirm(`确认驳回发票「${row.invoiceNo}」？`, '驳回发票', {
    type: 'warning',
    confirmButtonText: '驳回',
    cancelButtonText: '取消',
  })
  await rejectBillingInvoice(row.id, '管理后台驳回')
  notifySuccess('发票已驳回')
  await refreshInvoices()
}

async function cancelInvoice(row: BillingInvoiceView): Promise<void> {
  await ElMessageBox.confirm(`确认撤销发票申请「${row.invoiceNo}」？`, '撤销发票', {
    type: 'warning',
    confirmButtonText: '撤销',
    cancelButtonText: '取消',
  })
  await cancelBillingInvoice(row.id, '申请方撤销')
  notifySuccess('发票申请已撤销')
  await refreshInvoices()
}

async function downloadInvoice(row: BillingInvoiceView): Promise<void> {
  const signed = await getBillingInvoiceDownloadUrl(row.id)
  openSigned(signed.url)
  notifySuccess('已生成发票 PDF 下载链接（短时效签名 URL）')
}
</script>

<template>
  <div class="billing-bill-page" data-testid="billing-bill-page">
    <el-tabs v-model="activeTab" data-testid="billing-bill-tabs" @tab-change="switchTab">
      <el-tab-pane label="账单" name="bill">
        <div class="page-toolbar">
          <div class="filters">
            <el-input
              v-model="billKeyword"
              placeholder="账单号 / 套餐名称"
              clearable
              style="width: 220px"
              data-testid="billing-bill-keyword"
              @keyup.enter="refreshBills"
            />
            <el-select
              v-model="billStatus"
              placeholder="状态"
              clearable
              style="width: 130px"
              @change="refreshBills"
            >
              <el-option label="已出账" value="ISSUED" />
              <el-option label="已支付" value="PAID" />
              <el-option label="已作废" value="VOID" />
            </el-select>
            <el-button data-testid="billing-bill-search" @click="refreshBills">查询</el-button>
          </div>
          <el-button
            v-auth="'billing:bill:generate'"
            type="primary"
            data-testid="billing-bill-generate"
            @click="openGenerate"
          >
            生成账单
          </el-button>
        </div>

        <el-alert
          type="info"
          :closable="false"
          show-icon
          class="docs-hint"
          title="账单金额 = 套餐基础费 + Σ(用量 − 包含配额) × 超额单价，全程 DECIMAL(18,4) / BigDecimal HALF_UP 4 位；同一订阅同一账期只生成一张账单。"
        />

        <ProTable
          ref="billTableRef"
          :columns="billColumns"
          :load="loadBills"
          row-key="id"
          :page-sizes="[10, 20, 50]"
          data-testid="billing-bill-table"
        >
          <template #period="{ row }">
            {{ formatDateTime(row.periodStart) }} → {{ formatDateTime(row.periodEnd) }}
          </template>
          <template #totalAmount="{ row }"
            >{{ row.currency }} {{ formatMoney(row.totalAmount) }}</template
          >
          <template #paidAmount="{ row }"
            >{{ row.currency }} {{ formatMoney(row.paidAmount) }}</template
          >
          <template #status="{ row }">
            <el-tag :type="BILL_TYPES[row.status] || 'info'" size="small">
              {{ BILL_STATUS[row.status] || row.status }}
            </el-tag>
          </template>
          <template #actions="{ row }">
            <el-button
              link
              type="primary"
              data-testid="billing-bill-detail"
              :data-row-id="row.id"
              @click="openDetail(row)"
              >详情</el-button
            >
            <el-button
              v-auth="'billing:invoice:apply'"
              link
              type="primary"
              data-testid="billing-bill-apply-invoice"
              :data-row-id="row.id"
              @click="openInvoice(row)"
              >申请发票</el-button
            >
            <el-button
              v-auth="'billing:payment:create'"
              link
              type="primary"
              data-testid="billing-bill-create-payment"
              :data-row-id="row.id"
              @click="openPayment(row)"
              >创建支付单</el-button
            >
            <el-button
              v-auth="'billing:bill:download'"
              link
              type="primary"
              data-testid="billing-bill-download"
              :data-row-id="row.id"
              @click="downloadBill(row)"
              >下载</el-button
            >
          </template>
        </ProTable>
      </el-tab-pane>

      <el-tab-pane label="发票" name="invoice">
        <div class="page-toolbar">
          <div class="filters">
            <el-input
              v-model="invoiceKeyword"
              placeholder="发票号 / 抬头"
              clearable
              style="width: 220px"
              data-testid="billing-invoice-keyword"
              @keyup.enter="refreshInvoices"
            />
            <el-select
              v-model="invoiceStatus"
              placeholder="状态"
              clearable
              style="width: 130px"
              @change="refreshInvoices"
            >
              <el-option label="已申请" value="APPLIED" />
              <el-option label="已开具" value="ISSUED" />
              <el-option label="已驳回" value="REJECTED" />
              <el-option label="已撤销" value="CANCELLED" />
            </el-select>
            <el-button data-testid="billing-invoice-search" @click="refreshInvoices"
              >查询</el-button
            >
          </div>
        </div>

        <ProTable
          ref="invoiceTableRef"
          :columns="invoiceColumns"
          :load="loadInvoices"
          row-key="id"
          :page-sizes="[10, 20, 50]"
          data-testid="billing-invoice-table"
        >
          <template #amount="{ row }">{{ row.currency }} {{ formatMoney(row.amount) }}</template>
          <template #status="{ row }">
            <el-tag :type="INVOICE_TYPES[row.status] || 'info'" size="small">
              {{ INVOICE_STATUS[row.status] || row.status }}
            </el-tag>
          </template>
          <template #appliedAt="{ row }">{{ formatDateTime(row.appliedAt) }}</template>
          <template #issuedAt="{ row }">{{ formatDateTime(row.issuedAt) }}</template>
          <template #actions="{ row }">
            <el-button
              v-if="row.status === 'APPLIED'"
              v-auth="'billing:invoice:issue'"
              link
              type="success"
              data-testid="billing-invoice-issue"
              :data-row-id="row.id"
              @click="issueInvoice(row)"
              >开具</el-button
            >
            <el-button
              v-if="row.status === 'APPLIED'"
              v-auth="'billing:invoice:update'"
              link
              type="danger"
              data-testid="billing-invoice-reject"
              :data-row-id="row.id"
              @click="rejectInvoice(row)"
              >驳回</el-button
            >
            <el-button
              v-if="row.status === 'APPLIED'"
              v-auth="'billing:invoice:update'"
              link
              type="warning"
              data-testid="billing-invoice-cancel"
              :data-row-id="row.id"
              @click="cancelInvoice(row)"
              >撤销</el-button
            >
            <el-button
              v-if="row.status === 'ISSUED'"
              v-auth="'billing:invoice:list'"
              link
              type="primary"
              data-testid="billing-invoice-download"
              :data-row-id="row.id"
              @click="downloadInvoice(row)"
              >下载 PDF</el-button
            >
          </template>
        </ProTable>
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      v-model="generateVisible"
      title="生成账单"
      width="540px"
      data-testid="billing-bill-generate-dialog"
    >
      <el-alert
        type="info"
        :closable="false"
        title="填写订阅 ID 与账期开始时间可手工生成指定账期；都留空则按周期任务规则生成所有已结束且尚未出账的账期。"
      />
      <el-form label-width="110px" style="margin-top: 12px" @submit.prevent>
        <el-form-item label="订阅 ID">
          <el-input
            v-model="generateForm.subscriptionId"
            placeholder="可留空"
            data-testid="billing-bill-generate-subscription"
          />
        </el-form-item>
        <el-form-item label="账期开始">
          <el-input
            v-model="generateForm.periodStart"
            placeholder="yyyy-MM-ddTHH:mm:ss，可留空"
            data-testid="billing-bill-generate-period"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="generateVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="generateSaving"
          data-testid="billing-bill-generate-submit"
          @click="submitGenerate"
          >生成</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="detailVisible"
      title="账单详情"
      width="820px"
      data-testid="billing-bill-detail-dialog"
    >
      <template v-if="detailBill">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="账单号">{{ detailBill.billNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{
            BILL_STATUS[detailBill.status] || detailBill.status
          }}</el-descriptions-item>
          <el-descriptions-item label="套餐">{{ detailBill.planName }}</el-descriptions-item>
          <el-descriptions-item label="账期"
            >{{ formatDateTime(detailBill.periodStart) }} →
            {{ formatDateTime(detailBill.periodEnd) }}</el-descriptions-item
          >
          <el-descriptions-item label="应收"
            >{{ detailBill.currency }}
            {{ formatMoney(detailBill.totalAmount) }}</el-descriptions-item
          >
          <el-descriptions-item label="已收 / 未结"
            >{{ formatMoney(detailBill.paidAmount) }} /
            {{ formatMoney(detailBill.outstandingAmount) }}</el-descriptions-item
          >
          <el-descriptions-item label="到期日">{{
            formatDateTime(detailBill.dueAt)
          }}</el-descriptions-item>
          <el-descriptions-item label="支付时间">{{
            formatDateTime(detailBill.paidAt)
          }}</el-descriptions-item>
        </el-descriptions>
        <el-table
          :data="detailBill.items"
          size="small"
          style="margin-top: 12px"
          data-testid="billing-bill-detail-items"
        >
          <el-table-column prop="itemType" label="类型" width="90" />
          <el-table-column prop="metricCode" label="指标" width="130" />
          <el-table-column prop="metricName" label="名称" min-width="120" />
          <el-table-column label="数量" width="110">
            <template #default="{ row }">{{ formatMoney(row.quantity) }}</template>
          </el-table-column>
          <el-table-column label="单价" width="110">
            <template #default="{ row }">{{ formatMoney(row.unitPrice) }}</template>
          </el-table-column>
          <el-table-column label="金额" width="120">
            <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
          </el-table-column>
        </el-table>
      </template>
    </el-dialog>

    <el-dialog
      v-model="invoiceVisible"
      title="申请发票"
      width="500px"
      data-testid="billing-invoice-apply-dialog"
    >
      <el-form label-width="100px" @submit.prevent>
        <el-form-item label="发票抬头" required>
          <el-input
            v-model="invoiceForm.title"
            maxlength="255"
            data-testid="billing-invoice-title-input"
          />
        </el-form-item>
        <el-form-item label="税号">
          <el-input
            v-model="invoiceForm.taxNo"
            maxlength="64"
            data-testid="billing-invoice-taxno-input"
          />
        </el-form-item>
        <el-form-item label="接收邮箱">
          <el-input
            v-model="invoiceForm.email"
            maxlength="128"
            data-testid="billing-invoice-email-input"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="invoiceVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="invoiceSaving"
          data-testid="billing-invoice-apply-submit"
          @click="submitInvoice"
          >提交申请</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="paymentVisible"
      title="创建支付单"
      width="500px"
      data-testid="billing-payment-create-dialog"
    >
      <el-form label-width="110px" @submit.prevent>
        <el-form-item label="账单">{{ paymentTarget?.billNo }}</el-form-item>
        <el-form-item label="支付金额">
          <el-input
            v-model="paymentForm.amount"
            placeholder="留空=按未结金额"
            data-testid="billing-payment-amount-input"
          />
        </el-form-item>
        <el-form-item label="幂等键">
          <el-input
            v-model="paymentForm.idempotencyKey"
            data-testid="billing-payment-idempotency-input"
          />
        </el-form-item>
        <el-form-item label="渠道">
          <el-input v-model="paymentForm.channel" maxlength="32" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="paymentVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="paymentSaving"
          data-testid="billing-payment-create-submit"
          @click="submitPayment"
          >创建支付单</el-button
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
</style>
