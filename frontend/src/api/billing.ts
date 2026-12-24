import type { PageResult } from '../types/api'
import type {
  BillingBillView,
  BillingEventView,
  BillingInvoiceView,
  BillingJobView,
  BillingPaymentView,
  BillingPlanSavePayload,
  BillingPlanView,
  BillingSubscriptionView,
  BillingUsageReportPayload,
  BillingUsageReportResult,
  BillingUsageView,
  SignedUrlView,
} from '../types/billing'
import { request } from './http'

type QueryValue = string | number | boolean | null | undefined

function get<T>(url: string, params: Record<string, QueryValue | undefined> = {}): Promise<T> {
  const clean: Record<string, QueryValue> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') clean[key] = value
  }
  return request.get<T>(url, { params: clean })
}

// ------------------------------------------------------------------ plans

export function listBillingPlans(query: {
  page?: number
  size?: number
  keyword?: string
  status?: string
}): Promise<PageResult<BillingPlanView>> {
  return get<PageResult<BillingPlanView>>('/billing/plans', { ...query })
}

export function getBillingPlan(id: string): Promise<BillingPlanView> {
  return get<BillingPlanView>(`/billing/plans/${encodeURIComponent(id)}`)
}

export function createBillingPlan(payload: BillingPlanSavePayload): Promise<BillingPlanView> {
  return request.post<BillingPlanView>('/billing/plans', payload)
}

export function updateBillingPlan(
  id: string,
  payload: BillingPlanSavePayload,
): Promise<BillingPlanView> {
  return request.put<BillingPlanView>(`/billing/plans/${encodeURIComponent(id)}`, payload)
}

export function deleteBillingPlan(id: string): Promise<void> {
  return request.delete<void>(`/billing/plans/${encodeURIComponent(id)}`)
}

// ------------------------------------------------------------------ subscriptions

export function listBillingSubscriptions(query: {
  page?: number
  size?: number
  keyword?: string
  status?: string
  planId?: string
}): Promise<PageResult<BillingSubscriptionView>> {
  return get<PageResult<BillingSubscriptionView>>('/billing/subscriptions', { ...query })
}

export function createBillingSubscription(payload: {
  planId: string
  startAt?: string
  autoRenew?: boolean
  remark?: string
}): Promise<BillingSubscriptionView> {
  return request.post<BillingSubscriptionView>('/billing/subscriptions', payload)
}

export function activateBillingSubscription(id: string): Promise<BillingSubscriptionView> {
  return request.post<BillingSubscriptionView>(
    `/billing/subscriptions/${encodeURIComponent(id)}/activate`,
  )
}

export function renewBillingSubscription(id: string): Promise<BillingSubscriptionView> {
  return request.post<BillingSubscriptionView>(
    `/billing/subscriptions/${encodeURIComponent(id)}/renew`,
  )
}

export function cancelBillingSubscription(
  id: string,
  reason?: string,
): Promise<BillingSubscriptionView> {
  return request.post<BillingSubscriptionView>(
    `/billing/subscriptions/${encodeURIComponent(id)}/cancel`,
    { reason },
  )
}

export function changeBillingSubscriptionPlan(
  id: string,
  planId: string,
): Promise<BillingSubscriptionView> {
  return request.put<BillingSubscriptionView>(
    `/billing/subscriptions/${encodeURIComponent(id)}/plan`,
    { planId },
  )
}

// ------------------------------------------------------------------ usage

export function listBillingUsage(query: {
  page?: number
  size?: number
  subscriptionId?: string
  metricCode?: string
  source?: string
}): Promise<PageResult<BillingUsageView>> {
  return get<PageResult<BillingUsageView>>('/billing/usage', { ...query })
}

export function reportBillingUsage(
  payload: BillingUsageReportPayload,
): Promise<BillingUsageReportResult> {
  return request.post<BillingUsageReportResult>('/billing/usage/report', payload)
}

// ------------------------------------------------------------------ bills

export function listBillingBills(query: {
  page?: number
  size?: number
  keyword?: string
  status?: string
  subscriptionId?: string
}): Promise<PageResult<BillingBillView>> {
  return get<PageResult<BillingBillView>>('/billing/bills', { ...query })
}

export function getBillingBill(id: string): Promise<BillingBillView> {
  return get<BillingBillView>(`/billing/bills/${encodeURIComponent(id)}`)
}

export function generateBillingBill(payload: {
  subscriptionId?: string
  periodStart?: string
}): Promise<BillingBillView> {
  return request.post<BillingBillView>('/billing/bills/generate', payload)
}

export function getBillingBillDownloadUrl(id: string): Promise<SignedUrlView> {
  return get<SignedUrlView>(`/billing/bills/${encodeURIComponent(id)}/download-url`)
}

// ------------------------------------------------------------------ invoices

export function listBillingInvoices(query: {
  page?: number
  size?: number
  keyword?: string
  status?: string
  billId?: string
}): Promise<PageResult<BillingInvoiceView>> {
  return get<PageResult<BillingInvoiceView>>('/billing/invoices', { ...query })
}

export function applyBillingInvoice(payload: {
  billId: string
  title: string
  taxNo?: string
  email?: string
  remark?: string
}): Promise<BillingInvoiceView> {
  return request.post<BillingInvoiceView>('/billing/invoices/apply', payload)
}

export function issueBillingInvoice(id: string): Promise<BillingInvoiceView> {
  return request.post<BillingInvoiceView>(`/billing/invoices/${encodeURIComponent(id)}/issue`)
}

export function rejectBillingInvoice(id: string, remark?: string): Promise<BillingInvoiceView> {
  return request.post<BillingInvoiceView>(`/billing/invoices/${encodeURIComponent(id)}/reject`, {
    remark,
  })
}

export function cancelBillingInvoice(id: string, remark?: string): Promise<BillingInvoiceView> {
  return request.post<BillingInvoiceView>(`/billing/invoices/${encodeURIComponent(id)}/cancel`, {
    remark,
  })
}

export function getBillingInvoiceDownloadUrl(id: string): Promise<SignedUrlView> {
  return get<SignedUrlView>(`/billing/invoices/${encodeURIComponent(id)}/download-url`)
}

// ------------------------------------------------------------------ payments + events

export function listBillingPayments(query: {
  page?: number
  size?: number
  keyword?: string
  status?: string
  billId?: string
}): Promise<PageResult<BillingPaymentView>> {
  return get<PageResult<BillingPaymentView>>('/billing/payments', { ...query })
}

export function createBillingPayment(payload: {
  billId: string
  amount?: string
  channel?: string
  idempotencyKey?: string
  remark?: string
}): Promise<BillingPaymentView> {
  return request.post<BillingPaymentView>('/billing/payments', payload)
}

export function refundBillingPayment(id: string, remark?: string): Promise<BillingPaymentView> {
  return request.post<BillingPaymentView>(`/billing/payments/${encodeURIComponent(id)}/refund`, {
    remark,
  })
}

export function listBillingEvents(query: {
  page?: number
  size?: number
  eventType?: string
  bizType?: string
  bizId?: string
}): Promise<PageResult<BillingEventView>> {
  return get<PageResult<BillingEventView>>('/billing/events', { ...query })
}

export function ensureBillingJobs(): Promise<BillingJobView[]> {
  return request.post<BillingJobView[]>('/billing/jobs/ensure')
}

export function listBillingJobs(): Promise<BillingJobView[]> {
  return request.get<BillingJobView[]>('/billing/jobs')
}
