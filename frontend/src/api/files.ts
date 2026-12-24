import type { PageResult } from '../types/api'
import type {
  DownloadUrlView,
  FileQuery,
  FileStatsView,
  FileView,
  MultipartInitResponse,
  ThumbnailView,
  UploadProgressView,
  UploadedPartView,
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

export interface MultipartInitPayload {
  fileName: string
  fileSize: number
  contentType?: string
  sha256?: string
  chunkSize?: number
}

export interface DirectPresignPayload {
  fileName: string
  fileSize: number
  contentType?: string
  sha256?: string
}

export function listFiles(query: FileQuery = {}): Promise<PageResult<FileView>> {
  return get<PageResult<FileView>>('/files', { ...query })
}

export function listTrashFiles(query: FileQuery = {}): Promise<PageResult<FileView>> {
  return get<PageResult<FileView>>('/files/trash', { ...query })
}

export function getFileStats(): Promise<FileStatsView> {
  return request.get<FileStatsView>('/files/stats')
}

export function getFile(id: string): Promise<FileView> {
  return get<FileView>(`/files/${encodeURIComponent(id)}`)
}

export function getDownloadUrl(id: string): Promise<DownloadUrlView> {
  return request.get<DownloadUrlView>(`/files/${encodeURIComponent(id)}/download`)
}

export function getThumbnailUrl(id: string, width = 200, height = 200): Promise<ThumbnailView> {
  return get<ThumbnailView>(`/files/${encodeURIComponent(id)}/thumbnail`, { width, height })
}

export function deleteFile(id: string): Promise<FileView> {
  return request.delete<FileView>(`/files/${encodeURIComponent(id)}`)
}

export function restoreFile(id: string): Promise<FileView> {
  return request.post<FileView>(`/files/${encodeURIComponent(id)}/restore`)
}

export function purgeFile(id: string): Promise<void> {
  return request.delete<void>(`/files/${encodeURIComponent(id)}/purge`)
}

export function initMultipartUpload(payload: MultipartInitPayload): Promise<MultipartInitResponse> {
  return request.post<MultipartInitResponse>('/files/uploads/multipart', payload)
}

export function presignDirectUpload(payload: DirectPresignPayload): Promise<unknown> {
  return request.post<unknown>('/files/uploads/direct', payload)
}

export function getUploadProgress(uploadId: string): Promise<UploadProgressView> {
  return request.get<UploadProgressView>(`/files/uploads/${encodeURIComponent(uploadId)}`)
}

export function uploadPartRaw(
  uploadId: string,
  partNumber: number,
  chunk: Blob,
  onProgress?: (loaded: number) => void,
): Promise<UploadedPartView> {
  return request.put<UploadedPartView>(
    `/files/uploads/${encodeURIComponent(uploadId)}/parts/${partNumber}`,
    chunk,
    {
      headers: { 'Content-Type': 'application/octet-stream' },
      timeout: 0,
      onUploadProgress: (event) => onProgress?.(event.loaded ?? 0),
    },
  )
}

export function completeUpload(uploadId: string, sha256?: string): Promise<{ file: FileView }> {
  return request.post<{ file: FileView }>(
    `/files/uploads/${encodeURIComponent(uploadId)}/complete`,
    sha256 ? { sha256 } : {},
    { timeout: 0 },
  )
}

export function abortUpload(uploadId: string): Promise<void> {
  return request.post<void>(`/files/uploads/${encodeURIComponent(uploadId)}/abort`)
}
