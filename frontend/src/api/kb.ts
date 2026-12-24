import type {
  KbDocSavePayload,
  KbDocView,
  KbRoleOption,
  KbSpaceSavePayload,
  KbSpaceView,
  KbVersionView,
} from '../types/kb'
import { request } from './http'

function id(value: string): string {
  return encodeURIComponent(value)
}

export function listKbSpaces(): Promise<KbSpaceView[]> {
  return request.get<KbSpaceView[]>('/kb/spaces')
}

export function createKbSpace(payload: KbSpaceSavePayload): Promise<KbSpaceView> {
  return request.post<KbSpaceView>('/kb/spaces', payload)
}

export function updateKbSpace(idValue: string, payload: KbSpaceSavePayload): Promise<KbSpaceView> {
  return request.put<KbSpaceView>(`/kb/spaces/${id(idValue)}`, payload)
}

export function deleteKbSpace(idValue: string): Promise<void> {
  return request.delete<void>(`/kb/spaces/${id(idValue)}`)
}

export function listKbDocs(
  spaceId: string,
  query: { keyword?: string; status?: string } = {},
): Promise<KbDocView[]> {
  const params: Record<string, string> = { spaceId }
  if (query.keyword) params.keyword = query.keyword
  if (query.status) params.status = query.status
  return request.get<KbDocView[]>('/kb/docs', { params })
}

export function getKbDoc(idValue: string): Promise<KbDocView> {
  return request.get<KbDocView>(`/kb/docs/${id(idValue)}`)
}

export function createKbDoc(payload: KbDocSavePayload): Promise<KbDocView> {
  return request.post<KbDocView>('/kb/docs', payload)
}

export function updateKbDoc(idValue: string, payload: KbDocSavePayload): Promise<KbDocView> {
  return request.put<KbDocView>(`/kb/docs/${id(idValue)}`, payload)
}

export function deleteKbDoc(idValue: string): Promise<void> {
  return request.delete<void>(`/kb/docs/${id(idValue)}`)
}

export function publishKbDoc(idValue: string, remark?: string): Promise<KbDocView> {
  return request.post<KbDocView>(`/kb/docs/${id(idValue)}/publish`, remark ? { remark } : {})
}

export function rollbackKbDoc(
  idValue: string,
  versionNo: number,
  remark?: string,
): Promise<KbDocView> {
  return request.post<KbDocView>(
    `/kb/docs/${id(idValue)}/rollback/${versionNo}`,
    remark ? { remark } : {},
  )
}

export function listKbVersions(idValue: string): Promise<KbVersionView[]> {
  return request.get<KbVersionView[]>(`/kb/docs/${id(idValue)}/versions`)
}

export function getKbOptions(): Promise<{ roles: KbRoleOption[] }> {
  return request.get<{ roles: KbRoleOption[] }>('/kb/options')
}
