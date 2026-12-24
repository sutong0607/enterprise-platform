/** Stage 12-1 open platform DTOs. Secrets appear only in the create/rotate response. */

export type OpenStatus = 'ENABLED' | 'DISABLED'

export interface OpenAppView {
  id: string
  appName: string
  appKey: string
  secretPrefix: string | null
  description: string | null
  redirectUris: string[]
  scopes: string[]
  rateLimitPerMinute: number
  status: OpenStatus
  ownerId: string | null
  createdAt: string
  updatedAt: string
}

export interface OpenAppCreatedView {
  app: OpenAppView
  appSecret: string
}

export interface OpenAppSavePayload {
  appName: string
  description?: string | null
  redirectUris?: string[]
  scopes?: string[]
  rateLimitPerMinute?: number
  ownerId?: string | null
}

export interface OpenWebhookView {
  id: string
  appId: string
  webhookName: string
  url: string
  eventTypes: string[]
  status: OpenStatus
  description: string | null
  createdAt: string
  updatedAt: string
}

export interface OpenWebhookCreatedView {
  webhook: OpenWebhookView
  secret: string
}

export interface OpenWebhookSavePayload {
  appId: string
  webhookName: string
  url: string
  eventTypes: string[]
  description?: string | null
}

export interface WebhookDeliveryView {
  id: string
  webhookId: string
  eventId: string
  eventType: string
  status: 'PENDING' | 'SUCCESS' | 'FAILED' | string
  attempts: number
  maxAttempts: number
  nextRetryAt: string | null
  lastHttpStatus: number | null
  lastError: string | null
  responseBody: string | null
  deliveredAt: string | null
  createdAt: string
}
