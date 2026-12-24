import type { PageResult } from '../types/api'
import type {
  FormDefinitionQuery,
  FormDefinitionSavePayload,
  FormDefinitionView,
  FormInstanceDetailView,
  FormInstanceQuery,
  FormInstanceView,
} from '../types/form'
import { request } from './http'

type QueryValue = string | number | boolean | null | undefined

function clean(params: Record<string, QueryValue> = {}): Record<string, QueryValue> {
  const out: Record<string, QueryValue> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === '') continue
    out[key] = value
  }
  return out
}

function get<T>(url: string, params: Record<string, QueryValue> = {}): Promise<T> {
  return request.get<T>(url, { params: clean(params) })
}

// ------------------------------------------------------------------ definitions

export function listFormDefinitions(
  query: FormDefinitionQuery = {},
): Promise<PageResult<FormDefinitionView>> {
  return get<PageResult<FormDefinitionView>>('/form/definitions', {
    ...(query as Record<string, QueryValue>),
  })
}

export function getFormDefinition(id: string): Promise<FormDefinitionView> {
  return get<FormDefinitionView>(`/form/definitions/${encodeURIComponent(id)}`)
}

export function createFormDefinition(
  payload: FormDefinitionSavePayload,
): Promise<FormDefinitionView> {
  return request.post<FormDefinitionView>('/form/definitions', payload)
}

export function updateFormDefinition(
  id: string,
  payload: FormDefinitionSavePayload,
): Promise<FormDefinitionView> {
  return request.put<FormDefinitionView>(`/form/definitions/${encodeURIComponent(id)}`, payload)
}

export function deleteFormDefinition(id: string): Promise<void> {
  return request.delete<void>(`/form/definitions/${encodeURIComponent(id)}`)
}

export function publishFormDefinition(id: string): Promise<FormDefinitionView> {
  return request.post<FormDefinitionView>(`/form/definitions/${encodeURIComponent(id)}/publish`)
}

export function disableFormDefinition(id: string): Promise<FormDefinitionView> {
  return request.post<FormDefinitionView>(`/form/definitions/${encodeURIComponent(id)}/disable`)
}

// ------------------------------------------------------------------ instances

export function listFormInstances(
  query: FormInstanceQuery = {},
): Promise<PageResult<FormInstanceView>> {
  return get<PageResult<FormInstanceView>>('/form/instances', {
    ...(query as Record<string, QueryValue>),
  })
}

export function getFormInstance(id: string): Promise<FormInstanceDetailView> {
  return get<FormInstanceDetailView>(`/form/instances/${encodeURIComponent(id)}`)
}
