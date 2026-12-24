/** Stage 7 contracts: file center, notification center, templates and jobs. */
import type { Id } from './auth'

export type LongValue = string | number

export interface FileView {
  id: Id
  fileName: string
  originalName: string
  bucket: string
  objectKey: string
  url: string | null
  fileSize: LongValue
  contentType: string | null
  extension: string | null
  sha256: string | null
  storageType: string
  isPublic: number
  uploadStatus: string
  createdBy: Id
  createdAt: string | null
  updatedAt: string | null
}

export interface FileQuery {
  page?: number
  size?: number
  keyword?: string
  extension?: string
  sortBy?: string
  sortOrder?: string
}

export interface FileStatsView {
  activeCount: LongValue
  activeSize: LongValue
  trashCount: LongValue
  trashSize: LongValue
}

export interface UploadedPartView {
  partNumber: number
  etag: string
  size: LongValue
}

export interface MultipartInitResponse {
  instant: boolean
  file: FileView | null
  uploadId: string | null
  fileId: Id | null
  chunkSize: LongValue | null
  totalChunks: number | null
  uploadedParts: UploadedPartView[]
}

export interface UploadProgressView {
  uploadId: string
  mode: string
  fileId: Id
  originalName: string
  fileSize: LongValue
  contentType: string | null
  extension: string | null
  chunkSize: LongValue
  totalChunks: number
  status: string
  expiresAt: string | null
  uploadedParts: UploadedPartView[]
}

export interface DownloadUrlView {
  url: string
  expiresAt: string | null
  expiresInSeconds: number
}

export interface ThumbnailView extends DownloadUrlView {
  width: number
  height: number
}

export interface NotificationView {
  id: Id
  receiverId: Id
  senderId: Id
  notificationType: string
  channel: string
  title: string
  content: string
  isRead: number
  readAt: string | null
  bizType: string | null
  bizId: Id
  linkUrl: string | null
  createdAt: string | null
}

export interface NotificationQuery {
  page?: number
  size?: number
  isRead?: number | string
  notificationType?: string
}

export interface SendNotificationPayload {
  receiverId: Id
  notificationType?: string
  title?: string
  content?: string
  channels?: string[]
  templateCode?: string
  templateParams?: Record<string, string>
  linkUrl?: string
}

export interface SendNotificationResult {
  notificationIds: Id[]
  deliveredChannels: string[]
  skippedChannels: string[]
}

export interface PreferenceItem {
  notificationType: string
  channel: string
  enabled: boolean
}

export interface NotificationTemplateView {
  id: Id
  templateCode: string
  templateName: string
  channel: string
  titleTemplate: string
  contentTemplate: string
  status: number
  remark: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface NotificationTemplateQuery {
  page?: number
  size?: number
  keyword?: string
  channel?: string
  status?: number | string
}

export interface NotificationTemplateSavePayload {
  templateCode: string
  templateName: string
  channel: string
  titleTemplate: string
  contentTemplate: string
  status?: number
  remark?: string
}

export interface JobView {
  id: Id
  jobName: string
  jobGroup: string
  invokeTarget: string
  cronExpression: string
  misfirePolicy: string
  concurrentFlag: number
  status: number
  nextRunAt: string | null
  lastRunAt: string | null
  retryCount: number
  retryIntervalSeconds: number
  remark: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface JobQuery {
  page?: number
  size?: number
  keyword?: string
  status?: number | string
}

export interface JobSavePayload {
  jobName: string
  jobGroup?: string
  invokeTarget: string
  cronExpression: string
  misfirePolicy?: string
  concurrentFlag?: number
  status?: number
  retryCount?: number
  retryIntervalSeconds?: number
  remark?: string
}

export interface JobLogView {
  id: Id
  jobId: Id
  jobName: string
  jobGroup: string
  attempt: number
  retryOf: Id | null
  triggerType: string
  invokeTarget: string
  success: number
  message: string | null
  startAt: string | null
  endAt: string | null
  durationMs: LongValue
  createdAt: string | null
}

export interface JobLogQuery {
  page?: number
  size?: number
  jobId?: Id
  success?: number | string
}
