import type { PageResult } from '../types/api'
import type {
  OpenAppCreatedView,
  OpenAppSavePayload,
  OpenAppView,
  OpenWebhookCreatedView,
  OpenWebhookSavePayload,
  OpenWebhookView,
  WebhookDeliveryView,
} from '../types/open'
import { request } from './http'

type QueryValue = string | number | boolean | null | undefined

function get<T>(url: string, params: Record<string, QueryValue | undefined> = {}): Promise<T> {
  const clean: Record<string, QueryValue> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') clean[key] = value
  }
  return request.get<T>(url, { params: clean })
}

function id(value: string): string {
  return encodeURIComponent(value)
}

// ------------------------------------------------------------------ apps

export function listOpenApps(query: {
  page?: number
  size?: number
  keyword?: string
  status?: string
}): Promise<PageResult<OpenAppView>> {
  return get<PageResult<OpenAppView>>('/open/apps', { ...query })
}

export function createOpenApp(payload: OpenAppSavePayload): Promise<OpenAppCreatedView> {
  return request.post<OpenAppCreatedView>('/open/apps', payload)
}

export function updateOpenApp(idValue: string, payload: OpenAppSavePayload): Promise<OpenAppView> {
  return request.put<OpenAppView>(`/open/apps/${id(idValue)}`, payload)
}

export function disableOpenApp(idValue: string): Promise<OpenAppView> {
  return request.post<OpenAppView>(`/open/apps/${id(idValue)}/disable`)
}

export function enableOpenApp(idValue: string): Promise<OpenAppView> {
  return request.post<OpenAppView>(`/open/apps/${id(idValue)}/enable`)
}

export function rotateOpenAppSecret(idValue: string): Promise<OpenAppCreatedView> {
  return request.post<OpenAppCreatedView>(`/open/apps/${id(idValue)}/rotate-secret`)
}

export function deleteOpenApp(idValue: string): Promise<void> {
  return request.delete<void>(`/open/apps/${id(idValue)}`)
}

// ------------------------------------------------------------------ webhooks

export function listOpenWebhooks(query: {
  page?: number
  size?: number
  appId?: string
  keyword?: string
  status?: string
}): Promise<PageResult<OpenWebhookView>> {
  return get<PageResult<OpenWebhookView>>('/open/webhooks', { ...query })
}

export function createOpenWebhook(
  payload: OpenWebhookSavePayload,
): Promise<OpenWebhookCreatedView> {
  return request.post<OpenWebhookCreatedView>('/open/webhooks', payload)
}

export function updateOpenWebhook(
  idValue: string,
  payload: OpenWebhookSavePayload,
): Promise<OpenWebhookView> {
  return request.put<OpenWebhookView>(`/open/webhooks/${id(idValue)}`, payload)
}

export function disableOpenWebhook(idValue: string): Promise<OpenWebhookView> {
  return request.post<OpenWebhookView>(`/open/webhooks/${id(idValue)}/disable`)
}

export function enableOpenWebhook(idValue: string): Promise<OpenWebhookView> {
  return request.post<OpenWebhookView>(`/open/webhooks/${id(idValue)}/enable`)
}

export function deleteOpenWebhook(idValue: string): Promise<void> {
  return request.delete<void>(`/open/webhooks/${id(idValue)}`)
}

export function listOpenDeliveries(
  webhookId: string,
  query: { page?: number; size?: number; status?: string } = {},
): Promise<PageResult<WebhookDeliveryView>> {
  return get<PageResult<WebhookDeliveryView>>(`/open/webhooks/${id(webhookId)}/deliveries`, {
    ...query,
  })
}

export function retryOpenDelivery(
  webhookId: string,
  deliveryId: string,
): Promise<WebhookDeliveryView> {
  return request.post<WebhookDeliveryView>(
    `/open/webhooks/${id(webhookId)}/deliveries/${id(deliveryId)}/retry`,
  )
}
