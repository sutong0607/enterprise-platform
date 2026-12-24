import type { PageResult } from '../types/api'
import type {
  DatasetDetailView,
  DatasetRuleItem,
  DatasetRuleView,
  DatasetRunResult,
  DatasetSavePayload,
  DatasetView,
  DashboardPreviewView,
  DashboardSavePayload,
  DashboardSummary,
  DashboardView,
  ReportDatasetQuery,
  ReportExportPayload,
  ReportOptions,
  ShareResult,
  SubscriptionRunResult,
  SubscriptionRunView,
  SubscriptionSavePayload,
  SubscriptionView,
  WidgetSavePayload,
} from '../types/report'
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

// ------------------------------------------------------------------ datasets

export function listDatasets(query: ReportDatasetQuery = {}): Promise<PageResult<DatasetView>> {
  return get<PageResult<DatasetView>>('/report/datasets', { ...query })
}

export function getDataset(id: string): Promise<DatasetDetailView> {
  return get<DatasetDetailView>(`/report/datasets/${encodeURIComponent(id)}`)
}

export function createDataset(payload: DatasetSavePayload): Promise<DatasetView> {
  return request.post<DatasetView>('/report/datasets', payload)
}

export function updateDataset(id: string, payload: DatasetSavePayload): Promise<DatasetView> {
  return request.put<DatasetView>(`/report/datasets/${encodeURIComponent(id)}`, payload)
}

export function deleteDataset(id: string): Promise<void> {
  return request.delete<void>(`/report/datasets/${encodeURIComponent(id)}`)
}

export function testRunDataset(
  id: string,
  params: Record<string, unknown> = {},
): Promise<DatasetRunResult> {
  return request.post<DatasetRunResult>(`/report/datasets/${encodeURIComponent(id)}/test-run`, {
    params,
  })
}

export function getDatasetRules(id: string): Promise<DatasetRuleView[]> {
  return get<DatasetRuleView[]>(`/report/datasets/${encodeURIComponent(id)}/rules`)
}

export function saveDatasetRules(id: string, rules: DatasetRuleItem[]): Promise<DatasetRuleView[]> {
  return request.put<DatasetRuleView[]>(`/report/datasets/${encodeURIComponent(id)}/rules`, {
    rules,
  })
}

// ------------------------------------------------------------------ dashboards

export function listDashboards(
  query: {
    page?: number
    size?: number
    keyword?: string
    status?: string
  } = {},
): Promise<PageResult<DashboardSummary>> {
  return get<PageResult<DashboardSummary>>('/report/dashboards', { ...query })
}

export function listAvailableDashboards(): Promise<DashboardSummary[]> {
  return get<DashboardSummary[]>('/report/dashboards/available')
}

export function getDashboard(id: string): Promise<DashboardView> {
  return get<DashboardView>(`/report/dashboards/${encodeURIComponent(id)}`)
}

export function createDashboard(payload: DashboardSavePayload): Promise<DashboardView> {
  return request.post<DashboardView>('/report/dashboards', payload)
}

export function updateDashboard(id: string, payload: DashboardSavePayload): Promise<DashboardView> {
  return request.put<DashboardView>(`/report/dashboards/${encodeURIComponent(id)}`, payload)
}

export function saveDashboardWidgets(
  id: string,
  widgets: WidgetSavePayload[],
): Promise<DashboardView> {
  return request.put<DashboardView>(`/report/dashboards/${encodeURIComponent(id)}/widgets`, widgets)
}

export function deleteDashboard(id: string): Promise<void> {
  return request.delete<void>(`/report/dashboards/${encodeURIComponent(id)}`)
}

export function publishDashboard(id: string): Promise<DashboardView> {
  return request.post<DashboardView>(`/report/dashboards/${encodeURIComponent(id)}/publish`)
}

export function unpublishDashboard(id: string): Promise<DashboardView> {
  return request.post<DashboardView>(`/report/dashboards/${encodeURIComponent(id)}/unpublish`)
}

export function shareDashboard(
  id: string,
  payload: { enabled: boolean; regenerate?: boolean },
): Promise<ShareResult> {
  return request.post<ShareResult>(`/report/dashboards/${encodeURIComponent(id)}/share`, payload)
}

export function previewDashboard(id: string): Promise<DashboardPreviewView> {
  return request.post<DashboardPreviewView>(`/report/dashboards/${encodeURIComponent(id)}/preview`)
}

export function previewAdhoc(payload: {
  widgets: WidgetSavePayload[]
  gridCols?: number
  refreshSeconds?: number
  cacheSeconds?: number
}): Promise<DashboardPreviewView> {
  return request.post<DashboardPreviewView>('/report/dashboards/preview', payload)
}

export function viewDashboard(id: string): Promise<DashboardPreviewView> {
  return request.post<DashboardPreviewView>(`/report/dashboards/${encodeURIComponent(id)}/view`)
}

export function viewSharedDashboard(token: string): Promise<DashboardPreviewView> {
  return get<DashboardPreviewView>(`/report/share/${encodeURIComponent(token)}`)
}

// ------------------------------------------------------------------ subscriptions

export function listSubscriptions(
  query: {
    page?: number
    size?: number
    keyword?: string
    targetType?: string
    enabled?: number
  } = {},
): Promise<PageResult<SubscriptionView>> {
  return get<PageResult<SubscriptionView>>('/report/subscriptions', { ...query })
}

export function createSubscription(payload: SubscriptionSavePayload): Promise<SubscriptionView> {
  return request.post<SubscriptionView>('/report/subscriptions', payload)
}

export function updateSubscription(
  id: string,
  payload: SubscriptionSavePayload,
): Promise<SubscriptionView> {
  return request.put<SubscriptionView>(`/report/subscriptions/${encodeURIComponent(id)}`, payload)
}

export function deleteSubscription(id: string): Promise<void> {
  return request.delete<void>(`/report/subscriptions/${encodeURIComponent(id)}`)
}

export function listSubscriptionRuns(
  id: string,
  page = 1,
  size = 10,
): Promise<PageResult<SubscriptionRunView>> {
  return get<PageResult<SubscriptionRunView>>(
    `/report/subscriptions/${encodeURIComponent(id)}/runs`,
    { page, size },
  )
}

export function runSubscription(id: string): Promise<SubscriptionRunResult> {
  return request.post<SubscriptionRunResult>(`/report/subscriptions/${encodeURIComponent(id)}/run`)
}

// ------------------------------------------------------------------ export / options

export function exportReportExcel(payload: ReportExportPayload): Promise<Blob> {
  return request.post<Blob>('/report/export/excel', payload, {
    responseType: 'blob',
    timeout: 60000,
  })
}

export function exportReportPdf(payload: ReportExportPayload): Promise<Blob> {
  return request.post<Blob>('/report/export/pdf', payload, { responseType: 'blob', timeout: 60000 })
}

export function getReportOptions(): Promise<ReportOptions> {
  return get<ReportOptions>('/report/options')
}
