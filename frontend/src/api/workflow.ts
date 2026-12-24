import type { PageResult } from '../types/api'
import type {
  WorkflowDefinitionQuery,
  WorkflowDefinitionSavePayload,
  WorkflowDefinitionView,
  WorkflowInstanceDetailView,
  WorkflowInstanceQuery,
  WorkflowInstanceView,
  WorkflowStartPayload,
  WorkflowTaskCounts,
  WorkflowTaskQuery,
  WorkflowTaskView,
} from '../types/workflow'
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

// ------------------------------------------------------------------ definitions

export function listDefinitions(
  query: WorkflowDefinitionQuery = {},
): Promise<PageResult<WorkflowDefinitionView>> {
  return get<PageResult<WorkflowDefinitionView>>('/workflow/definitions', { ...query })
}

export function getDefinition(id: string): Promise<WorkflowDefinitionView> {
  return get<WorkflowDefinitionView>(`/workflow/definitions/${encodeURIComponent(id)}`)
}

export function createDefinition(
  payload: WorkflowDefinitionSavePayload,
): Promise<WorkflowDefinitionView> {
  return request.post<WorkflowDefinitionView>('/workflow/definitions', payload)
}

export function updateDefinition(
  id: string,
  payload: WorkflowDefinitionSavePayload,
): Promise<WorkflowDefinitionView> {
  return request.put<WorkflowDefinitionView>(
    `/workflow/definitions/${encodeURIComponent(id)}`,
    payload,
  )
}

export function deleteDefinition(id: string): Promise<void> {
  return request.delete<void>(`/workflow/definitions/${encodeURIComponent(id)}`)
}

export function publishDefinition(id: string): Promise<WorkflowDefinitionView> {
  return request.post<WorkflowDefinitionView>(
    `/workflow/definitions/${encodeURIComponent(id)}/publish`,
  )
}

export function disableDefinition(id: string): Promise<WorkflowDefinitionView> {
  return request.post<WorkflowDefinitionView>(
    `/workflow/definitions/${encodeURIComponent(id)}/disable`,
  )
}

// ------------------------------------------------------------------ instances

export function listInstances(
  query: WorkflowInstanceQuery = {},
): Promise<PageResult<WorkflowInstanceView>> {
  return get<PageResult<WorkflowInstanceView>>('/workflow/instances', { ...query })
}

export function getInstanceDetail(id: string): Promise<WorkflowInstanceDetailView> {
  return get<WorkflowInstanceDetailView>(`/workflow/instances/${encodeURIComponent(id)}`)
}

export function startInstance(payload: WorkflowStartPayload): Promise<WorkflowInstanceDetailView> {
  return request.post<WorkflowInstanceDetailView>('/workflow/instances', payload)
}

export function withdrawInstance(
  id: string,
  comment?: string,
): Promise<WorkflowInstanceDetailView> {
  return request.post<WorkflowInstanceDetailView>(
    `/workflow/instances/${encodeURIComponent(id)}/withdraw`,
    { comment: comment ?? null },
  )
}

// ------------------------------------------------------------------ tasks

export function listTodoTasks(
  query: WorkflowTaskQuery = {},
): Promise<PageResult<WorkflowTaskView>> {
  return get<PageResult<WorkflowTaskView>>('/workflow/tasks/todo', { ...query })
}

export function listDoneTasks(
  query: WorkflowTaskQuery = {},
): Promise<PageResult<WorkflowTaskView>> {
  return get<PageResult<WorkflowTaskView>>('/workflow/tasks/done', { ...query })
}

export function getTaskCounts(): Promise<WorkflowTaskCounts> {
  return request.get<WorkflowTaskCounts>('/workflow/tasks/counts')
}

export function approveTask(id: string, comment?: string): Promise<WorkflowInstanceDetailView> {
  return request.post<WorkflowInstanceDetailView>(
    `/workflow/tasks/${encodeURIComponent(id)}/approve`,
    { comment: comment ?? null },
  )
}

export function rejectTask(id: string, comment?: string): Promise<WorkflowInstanceDetailView> {
  return request.post<WorkflowInstanceDetailView>(
    `/workflow/tasks/${encodeURIComponent(id)}/reject`,
    { comment: comment ?? null },
  )
}

export function transferTask(
  id: string,
  targetUserId: string,
  comment?: string,
): Promise<WorkflowInstanceDetailView> {
  return request.post<WorkflowInstanceDetailView>(
    `/workflow/tasks/${encodeURIComponent(id)}/transfer`,
    { targetUserId, comment: comment ?? null },
  )
}

export function addSignTask(
  id: string,
  targetUserId: string,
  comment?: string,
): Promise<WorkflowInstanceDetailView> {
  return request.post<WorkflowInstanceDetailView>(
    `/workflow/tasks/${encodeURIComponent(id)}/add-sign`,
    { targetUserId, comment: comment ?? null },
  )
}

export function withdrawTask(id: string, comment?: string): Promise<WorkflowInstanceDetailView> {
  return request.post<WorkflowInstanceDetailView>(
    `/workflow/tasks/${encodeURIComponent(id)}/withdraw`,
    { comment: comment ?? null },
  )
}

export function updateTaskFormData(
  id: string,
  formData: Record<string, unknown>,
): Promise<WorkflowInstanceDetailView> {
  return request.put<WorkflowInstanceDetailView>(
    `/workflow/tasks/${encodeURIComponent(id)}/form-data`,
    { formData },
  )
}
