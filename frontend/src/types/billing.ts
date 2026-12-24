export type Money = string | number

export interface BillingPlanQuota {
  metricCode: string
  metricName: string
  includedQuota: Money
  overageUnitPrice: Money
  sortNo?: number
}

export interface BillingPlanView {
  id: string
  planCode: string
  planName: string
  description?: string | null
  billingCycle: 'MONTH' | 'YEAR' | string
  price: Money
  currency: string
  overagePolicy: 'REJECT' | 'OVERAGE' | string
  status: 'ENABLED' | 'DISABLED' | string
  planVersion: number
  quotas: BillingPlanQuota[]
  createdAt?: string
  updatedAt?: string
}

export interface BillingPlanQuotaSave {
  metricCode: string
  metricName: string
  includedQuota: string
  overageUnitPrice: string
  sortNo?: number
}

export interface BillingPlanSavePayload {
  planCode: string
  planName: string
  description?: string | null
  billingCycle: string
  price: string
  currency: string
  overagePolicy: string
  status: string
  quotas: BillingPlanQuotaSave[]
}

export interface BillingSubscriptionQuota {
  metricCode: string
  metricName: string
  includedQuota: Money
  usedQuota: Money
  overageQuantity: Money
  overageUnitPrice: Money
  overagePolicy: string
}

export interface BillingSubscriptionView {
  id: string
  subscriptionNo: string
  planId: string
  planVersion: number
  planName: string
  status: 'PENDING' | 'ACTIVE' | 'CANCELLED' | 'EXPIRED' | string
  startAt: string
  endAt: string
  autoRenew: boolean
  cancelAt?: string | null
  cancelledAt?: string | null
  lastPaidAt?: string | null
  currency: string
  price: Money
  overagePolicy: string
  quotas: BillingSubscriptionQuota[]
  createdAt?: string
  updatedAt?: string
}

export interface BillingUsageView {
  id: string
  subscriptionId: string
  metricCode: string
  metricName: string
  quantity: Money
  periodStart: string
  periodEnd: string
  source: string
  sourceEventId?: string | null
  dedupeKey: string
  occurredAt: string
  createdAt?: string
}

export interface BillingUsageReportPayload {
  subscriptionId?: string
  metricCode: string
  quantity: string
  source?: string
  dedupeKey?: string
  occurredAt?: string
  remark?: string
}

export interface BillingUsageReportResult {
  usage: BillingUsageView
  duplicate: boolean
}

export interface BillingBillItem {
  id: string
  itemType: 'BASE' | 'OVERAGE' | string
  metricCode: string
  metricName: string
  quantity: Money
  unitPrice: Money
  amount: Money
  description?: string | null
  sortNo?: number
}

export interface BillingBillView {
  id: string
  billNo: string
  subscriptionId: string
  planId: string
  planName: string
  periodStart: string
  periodEnd: string
  currency: string
  subtotal: Money
  totalAmount: Money
  paidAmount: Money
  outstandingAmount: Money
  status: 'ISSUED' | 'PAID' | 'VOID' | string
  generatedAt: string
  dueAt: string
  paidAt?: string | null
  items: BillingBillItem[]
  createdAt?: string
}

export interface BillingInvoiceView {
  id: string
  invoiceNo: string
  billId: string
  subscriptionId: string
  title: string
  taxNo?: string | null
  email?: string | null
  amount: Money
  currency: string
  status: 'APPLIED' | 'ISSUED' | 'REJECTED' | 'CANCELLED' | string
  remark?: string | null
  appliedAt: string
  issuedAt?: string | null
  closedAt?: string | null
  fileSize?: number | null
  createdAt?: string
}

export interface BillingPaymentView {
  id: string
  paymentNo: string
  billId: string
  subscriptionId: string
  amount: Money
  currency: string
  channel: string
  status: 'PENDING' | 'SUCCESS' | 'FAILED' | 'REFUNDED' | string
  providerTxnId?: string | null
  idempotencyKey: string
  paidAt?: string | null
  refundedAt?: string | null
  createdAt?: string
  updatedAt?: string
}

export interface BillingEventView {
  id: string
  eventType: string
  bizType: string
  bizId?: string | null
  bizKey: string
  amount?: Money | null
  currency?: string | null
  detailJson?: string | null
  operatorId: string
  occurredAt: string
  createdAt?: string
}

export interface SignedUrlView {
  url: string
  expiresEpochSeconds: number
  expiresInSeconds: number
  variant: string
}

export interface BillingJobView {
  jobId: string
  jobName: string
  invokeTarget: string
  cronExpression: string
  status: number
}
