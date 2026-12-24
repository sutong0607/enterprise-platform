import type { PageResult } from '../types/api'
import type {
  JobLogQuery,
  JobLogView,
  JobQuery,
  JobSavePayload,
  JobView,
  NotificationQuery,
  NotificationTemplateQuery,
  NotificationTemplateSavePayload,
  NotificationTemplateView,
  NotificationView,
  PreferenceItem,
  SendNotificationPayload,
  SendNotificationResult,
} from '../types/ops'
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

// ------------------------------------------------------------------ personal inbox

export function listNotifications(
  query: NotificationQuery = {},
): Promise<PageResult<NotificationView>> {
  return get<PageResult<NotificationView>>('/notifications', { ...query })
}

export function getUnreadCount(): Promise<{ count: number }> {
  return request.get<{ count: number }>('/notifications/unread-count')
}

export function markNotificationRead(id: string): Promise<NotificationView> {
  return request.post<NotificationView>(`/notifications/${encodeURIComponent(id)}/read`)
}

export function markAllNotificationsRead(): Promise<{ updated: number }> {
  return request.post<{ updated: number }>('/notifications/read-all')
}

export function getPreferences(): Promise<PreferenceItem[]> {
  return request.get<PreferenceItem[]>('/notifications/preferences')
}

export function updatePreferences(items: PreferenceItem[]): Promise<PreferenceItem[]> {
  return request.put<PreferenceItem[]>('/notifications/preferences', items)
}

export function sendNotification(
  payload: SendNotificationPayload,
): Promise<SendNotificationResult> {
  return request.post<SendNotificationResult>('/notifications/send', payload)
}

export function listAdminNotifications(
  query: Record<string, QueryValue | undefined> = {},
): Promise<PageResult<NotificationView>> {
  return get<PageResult<NotificationView>>('/notifications/admin/list', query)
}

export function adminMarkNotificationRead(id: string): Promise<NotificationView> {
  return request.post<NotificationView>(`/notifications/admin/${encodeURIComponent(id)}/read`)
}

// ------------------------------------------------------------------ templates

export function listTemplates(
  query: NotificationTemplateQuery = {},
): Promise<PageResult<NotificationTemplateView>> {
  return get<PageResult<NotificationTemplateView>>('/ops/notification-templates', { ...query })
}

export function createTemplate(
  payload: NotificationTemplateSavePayload,
): Promise<NotificationTemplateView> {
  return request.post<NotificationTemplateView>('/ops/notification-templates', payload)
}

export function updateTemplate(
  id: string,
  payload: NotificationTemplateSavePayload,
): Promise<NotificationTemplateView> {
  return request.put<NotificationTemplateView>(
    `/ops/notification-templates/${encodeURIComponent(id)}`,
    payload,
  )
}

export function deleteTemplate(id: string): Promise<void> {
  return request.delete<void>(`/ops/notification-templates/${encodeURIComponent(id)}`)
}

// ------------------------------------------------------------------ jobs

export function listJobs(query: JobQuery = {}): Promise<PageResult<JobView>> {
  return get<PageResult<JobView>>('/ops/jobs', { ...query })
}

export function createJob(payload: JobSavePayload): Promise<JobView> {
  return request.post<JobView>('/ops/jobs', payload)
}

export function updateJob(id: string, payload: JobSavePayload): Promise<JobView> {
  return request.put<JobView>(`/ops/jobs/${encodeURIComponent(id)}`, payload)
}

export function deleteJob(id: string): Promise<void> {
  return request.delete<void>(`/ops/jobs/${encodeURIComponent(id)}`)
}

export function executeJob(id: string): Promise<JobLogView> {
  return request.post<JobLogView>(`/ops/jobs/${encodeURIComponent(id)}/execute`, undefined, {
    timeout: 120000,
  })
}

export function listJobLogs(query: JobLogQuery = {}): Promise<PageResult<JobLogView>> {
  return get<PageResult<JobLogView>>('/ops/jobs/logs', { ...query })
}

export function retryJobLog(logId: string): Promise<JobLogView> {
  return request.post<JobLogView>(`/ops/jobs/logs/${encodeURIComponent(logId)}/retry`, undefined, {
    timeout: 120000,
  })
}
