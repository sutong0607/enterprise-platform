import type { PageResult } from '../types/api'
import type {
  ApprovalSubmitPayload,
  ApprovalView,
  AssignPayload,
  BatchAssignPayload,
  BatchResult,
  BoardFilter,
  BoardView,
  ContactQuery,
  ContactSavePayload,
  ContactView,
  CustomerDetailView,
  CustomerOption,
  CustomerQuery,
  CustomerSavePayload,
  CustomerView,
  FollowUpQuery,
  FollowUpSavePayload,
  FollowUpView,
  ImportErrorView,
  JobQuery,
  JobView,
  OpportunityDetailView,
  OpportunityQuery,
  OpportunitySavePayload,
  OpportunityView,
  StageMovePayload,
  TransferView,
  UserDeptOptions,
} from '../types/crm'
import { request } from './http'

type QueryValue = string | number | boolean | null | undefined

function clean(params: Record<string, QueryValue | undefined> = {}): Record<string, QueryValue> {
  const out: Record<string, QueryValue> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === '') continue
    out[key] = value
  }
  return out
}

function get<T>(url: string, params: Record<string, QueryValue | undefined> = {}): Promise<T> {
  return request.get<T>(url, { params: clean(params) })
}

// ------------------------------------------------------------------ customers

export function listCustomers(query: CustomerQuery = {}): Promise<PageResult<CustomerView>> {
  return get<PageResult<CustomerView>>('/crm/customers', { ...query })
}

export function getCustomer(id: string): Promise<CustomerDetailView> {
  return get<CustomerDetailView>(`/crm/customers/${encodeURIComponent(id)}`)
}

export function createCustomer(payload: CustomerSavePayload): Promise<CustomerView> {
  return request.post<CustomerView>('/crm/customers', payload)
}

export function updateCustomer(id: string, payload: CustomerSavePayload): Promise<CustomerView> {
  return request.put<CustomerView>(`/crm/customers/${encodeURIComponent(id)}`, payload)
}

export function deleteCustomer(id: string): Promise<void> {
  return request.delete<void>(`/crm/customers/${encodeURIComponent(id)}`)
}

export function assignCustomer(id: string, payload: AssignPayload): Promise<CustomerView> {
  return request.post<CustomerView>(`/crm/customers/${encodeURIComponent(id)}/assign`, payload)
}

export function transferCustomer(id: string, payload: AssignPayload): Promise<CustomerView> {
  return request.post<CustomerView>(`/crm/customers/${encodeURIComponent(id)}/transfer`, payload)
}

export function batchAssignCustomers(payload: BatchAssignPayload): Promise<BatchResult> {
  return request.post<BatchResult>('/crm/customers/batch-assign', payload)
}

export function batchTransferCustomers(payload: BatchAssignPayload): Promise<BatchResult> {
  return request.post<BatchResult>('/crm/customers/batch-transfer', payload)
}

export function batchDeleteCustomers(ids: string[]): Promise<BatchResult> {
  return request.post<BatchResult>('/crm/customers/batch-delete', { ids })
}

export function listCustomerTransfers(id: string): Promise<TransferView[]> {
  return get<TransferView[]>(`/crm/customers/${encodeURIComponent(id)}/transfers`)
}

export function downloadImportTemplate(): Promise<Blob> {
  return request.get<Blob>('/crm/customers/import/template', { responseType: 'blob' })
}

export function importCustomers(file: File): Promise<JobView> {
  const form = new FormData()
  form.append('file', file)
  return request.post<JobView>('/crm/customers/import', form)
}

export function exportCustomers(query: CustomerQuery = {}): Promise<JobView> {
  return request.post<JobView>('/crm/customers/export', query)
}

// ------------------------------------------------------------------ contacts

export function listContacts(query: ContactQuery = {}): Promise<PageResult<ContactView>> {
  return get<PageResult<ContactView>>('/crm/contacts', { ...query })
}

export function createContact(payload: ContactSavePayload): Promise<ContactView> {
  return request.post<ContactView>('/crm/contacts', payload)
}

export function updateContact(id: string, payload: ContactSavePayload): Promise<ContactView> {
  return request.put<ContactView>(`/crm/contacts/${encodeURIComponent(id)}`, payload)
}

export function deleteContact(id: string): Promise<void> {
  return request.delete<void>(`/crm/contacts/${encodeURIComponent(id)}`)
}

// ------------------------------------------------------------------ opportunities

export function listOpportunities(
  query: OpportunityQuery = {},
): Promise<PageResult<OpportunityView>> {
  return get<PageResult<OpportunityView>>('/crm/opportunities', { ...query })
}

export function getOpportunity(id: string): Promise<OpportunityDetailView> {
  return get<OpportunityDetailView>(`/crm/opportunities/${encodeURIComponent(id)}`)
}

export function createOpportunity(payload: OpportunitySavePayload): Promise<OpportunityView> {
  return request.post<OpportunityView>('/crm/opportunities', payload)
}

export function updateOpportunity(
  id: string,
  payload: OpportunitySavePayload,
): Promise<OpportunityView> {
  return request.put<OpportunityView>(`/crm/opportunities/${encodeURIComponent(id)}`, payload)
}

export function deleteOpportunity(id: string): Promise<void> {
  return request.delete<void>(`/crm/opportunities/${encodeURIComponent(id)}`)
}

export function moveOpportunityStage(
  id: string,
  payload: StageMovePayload,
): Promise<OpportunityView> {
  return request.post<OpportunityView>(
    `/crm/opportunities/${encodeURIComponent(id)}/stage`,
    payload,
  )
}

export function getOpportunityBoard(filter: BoardFilter = {}): Promise<BoardView> {
  return get<BoardView>('/crm/opportunities/board', { ...filter })
}

export function listOpportunityApprovals(id: string): Promise<ApprovalView[]> {
  return get<ApprovalView[]>(`/crm/opportunities/${encodeURIComponent(id)}/approvals`)
}

export function submitOpportunityApproval(
  id: string,
  payload: ApprovalSubmitPayload,
): Promise<ApprovalView> {
  return request.post<ApprovalView>(
    `/crm/opportunities/${encodeURIComponent(id)}/approvals`,
    payload,
  )
}

// ------------------------------------------------------------------ follow-ups

export function listFollowUps(query: FollowUpQuery = {}): Promise<PageResult<FollowUpView>> {
  return get<PageResult<FollowUpView>>('/crm/followups', { ...query })
}

export function listCustomerTimeline(
  customerId: string,
  page = 1,
  size = 10,
): Promise<PageResult<FollowUpView>> {
  return get<PageResult<FollowUpView>>('/crm/followups/timeline', { customerId, page, size })
}

export function createFollowUp(payload: FollowUpSavePayload): Promise<FollowUpView> {
  return request.post<FollowUpView>('/crm/followups', payload)
}

export function updateFollowUp(id: string, payload: FollowUpSavePayload): Promise<FollowUpView> {
  return request.put<FollowUpView>(`/crm/followups/${encodeURIComponent(id)}`, payload)
}

export function deleteFollowUp(id: string): Promise<void> {
  return request.delete<void>(`/crm/followups/${encodeURIComponent(id)}`)
}

// ------------------------------------------------------------------ async jobs

export function listCrmJobs(query: JobQuery = {}): Promise<PageResult<JobView>> {
  return get<PageResult<JobView>>('/crm/jobs', { ...query })
}

export function getCrmJob(id: string): Promise<JobView> {
  return get<JobView>(`/crm/jobs/${encodeURIComponent(id)}`)
}

export function listCrmJobErrors(
  id: string,
  page = 1,
  size = 20,
): Promise<PageResult<ImportErrorView>> {
  return get<PageResult<ImportErrorView>>(`/crm/jobs/${encodeURIComponent(id)}/errors`, {
    page,
    size,
  })
}

export function downloadCrmJob(id: string): Promise<Blob> {
  return request.get<Blob>(`/crm/jobs/${encodeURIComponent(id)}/download`, { responseType: 'blob' })
}

// ------------------------------------------------------------------ options

export function listCustomerOptions(keyword = ''): Promise<CustomerOption[]> {
  return get<CustomerOption[]>('/crm/options/customers', { keyword })
}

export function getCrmUserDeptOptions(): Promise<UserDeptOptions> {
  return get<UserDeptOptions>('/crm/options/user-dept')
}
