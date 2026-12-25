import type { PageResult } from '../types/api'
import type {
  AdminMenuNode,
  AuditLogQuery,
  AuditLogView,
  ConfigQuery,
  ConfigSavePayload,
  ConfigView,
  DeptNode,
  DeptSavePayload,
  DictDataQuery,
  DictDataSavePayload,
  DictDataView,
  DictTypeQuery,
  DictTypeSavePayload,
  DictTypeView,
  LoginLogQuery,
  LoginLogView,
  MenuSavePayload,
  PermissionView,
  PermissionSavePayload,
  PermissionUpdatePayload,
  RoleAssignPayload,
  RoleDetail,
  RoleSavePayload,
  RoleView,
  TenantCreatePayload,
  TenantPurgeResult,
  TenantQuery,
  TenantUpdatePayload,
  TenantView,
  UserCreatePayload,
  UserUpdatePayload,
  UserView,
} from '../types/system'
import { request } from './http'

type QueryValue = string | number | boolean | null | undefined

function cleanParams(
  params: Record<string, QueryValue | undefined> = {},
): Record<string, string | number | boolean> {
  const cleaned: Record<string, string | number | boolean> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === '') continue
    cleaned[key] = value
  }
  return cleaned
}

function get<T>(url: string, params: Record<string, QueryValue | undefined> = {}): Promise<T> {
  return request.get<T>(url, { params: cleanParams(params) })
}

function post<T>(url: string, payload?: unknown): Promise<T> {
  return request.post<T>(url, payload)
}

function put<T>(url: string, payload?: unknown): Promise<T> {
  return request.put<T>(url, payload)
}

function del<T>(url: string): Promise<T> {
  return request.delete<T>(url)
}

// -------------------------------------------------------------------- users

export function listUsers(): Promise<UserView[]> {
  return get<UserView[]>('/system/users')
}

export function getUser(id: string): Promise<UserView> {
  return get<UserView>(`/system/users/${encodeURIComponent(id)}`)
}

export function createUser(payload: UserCreatePayload): Promise<UserView> {
  return post<UserView>('/system/users', payload)
}

export function updateUser(id: string, payload: UserUpdatePayload): Promise<UserView> {
  return put<UserView>(`/system/users/${encodeURIComponent(id)}`, payload)
}

export function deleteUser(id: string): Promise<void> {
  return del<void>(`/system/users/${encodeURIComponent(id)}`)
}

export function resetUserPassword(id: string, newPassword: string): Promise<void> {
  return post<void>(`/system/users/${encodeURIComponent(id)}/reset-password`, { newPassword })
}

export function updateUserStatus(id: string, status: number): Promise<UserView> {
  return put<UserView>(`/system/users/${encodeURIComponent(id)}/status`, { status })
}

// -------------------------------------------------------------------- roles

export function listRoles(): Promise<RoleView[]> {
  return get<RoleView[]>('/system/roles')
}

export function getRole(id: string): Promise<RoleDetail> {
  return get<RoleDetail>(`/system/roles/${encodeURIComponent(id)}`)
}

export function createRole(payload: RoleSavePayload): Promise<RoleView> {
  return post<RoleView>('/system/roles', payload)
}

export function updateRole(id: string, payload: RoleSavePayload): Promise<RoleView> {
  return put<RoleView>(`/system/roles/${encodeURIComponent(id)}`, payload)
}

export function deleteRole(id: string): Promise<void> {
  return del<void>(`/system/roles/${encodeURIComponent(id)}`)
}

export function assignRole(id: string, payload: RoleAssignPayload): Promise<RoleDetail> {
  return put<RoleDetail>(`/system/roles/${encodeURIComponent(id)}/assign`, payload)
}

// -------------------------------------------------------------------- depts

export function listDepts(): Promise<DeptNode[]> {
  return get<DeptNode[]>('/system/depts')
}

export function createDept(payload: DeptSavePayload): Promise<DeptNode> {
  return post<DeptNode>('/system/depts', payload)
}

export function updateDept(id: string, payload: DeptSavePayload): Promise<DeptNode> {
  return put<DeptNode>(`/system/depts/${encodeURIComponent(id)}`, payload)
}

export function deleteDept(id: string): Promise<void> {
  return del<void>(`/system/depts/${encodeURIComponent(id)}`)
}

// -------------------------------------------------------------------- menus

export function listMenus(): Promise<AdminMenuNode[]> {
  return get<AdminMenuNode[]>('/system/menus')
}

export function createMenu(payload: MenuSavePayload): Promise<AdminMenuNode> {
  return post<AdminMenuNode>('/system/menus', payload)
}

export function updateMenu(id: string, payload: MenuSavePayload): Promise<AdminMenuNode> {
  return put<AdminMenuNode>(`/system/menus/${encodeURIComponent(id)}`, payload)
}

export function deleteMenu(id: string): Promise<void> {
  return del<void>(`/system/menus/${encodeURIComponent(id)}`)
}

// -------------------------------------------------------------------- permissions

export function listPermissions(module?: string): Promise<PermissionView[]> {
  return get<PermissionView[]>('/system/permissions', { module })
}

export function getPermission(id: string): Promise<PermissionView> {
  return get<PermissionView>(`/system/permissions/${encodeURIComponent(id)}`)
}

export function createPermission(payload: PermissionSavePayload): Promise<PermissionView> {
  return post<PermissionView>('/system/permissions', payload)
}

export function updatePermission(
  id: string,
  payload: PermissionUpdatePayload,
): Promise<PermissionView> {
  return put<PermissionView>(`/system/permissions/${encodeURIComponent(id)}`, payload)
}

export function deletePermission(id: string): Promise<void> {
  return del<void>(`/system/permissions/${encodeURIComponent(id)}`)
}

// -------------------------------------------------------------------- tenants (platform admin)

export function listTenants(query: TenantQuery): Promise<PageResult<TenantView>> {
  return get<PageResult<TenantView>>('/system/tenants', { ...query })
}

export function getTenant(id: string): Promise<TenantView> {
  return get<TenantView>(`/system/tenants/${encodeURIComponent(id)}`)
}

export function createTenant(payload: TenantCreatePayload): Promise<TenantView> {
  return post<TenantView>('/system/tenants', payload)
}

export function updateTenant(id: string, payload: TenantUpdatePayload): Promise<TenantView> {
  return put<TenantView>(`/system/tenants/${encodeURIComponent(id)}`, payload)
}

export function updateTenantStatus(id: string, status: number): Promise<TenantView> {
  return put<TenantView>(`/system/tenants/${encodeURIComponent(id)}/status`, { status })
}

export function purgeTenant(id: string, reason: string): Promise<TenantPurgeResult> {
  return post<TenantPurgeResult>(`/system/tenants/${encodeURIComponent(id)}/purge`, { reason })
}

// -------------------------------------------------------------------- dictionaries

export function listDictTypes(query: DictTypeQuery): Promise<PageResult<DictTypeView>> {
  return get<PageResult<DictTypeView>>('/system/dicts/types', { ...query })
}

export function getDictType(id: string): Promise<DictTypeView> {
  return get<DictTypeView>(`/system/dicts/types/${encodeURIComponent(id)}`)
}

export function createDictType(payload: DictTypeSavePayload): Promise<DictTypeView> {
  return post<DictTypeView>('/system/dicts/types', payload)
}

export function updateDictType(id: string, payload: DictTypeSavePayload): Promise<DictTypeView> {
  return put<DictTypeView>(`/system/dicts/types/${encodeURIComponent(id)}`, payload)
}

export function deleteDictType(id: string): Promise<void> {
  return del<void>(`/system/dicts/types/${encodeURIComponent(id)}`)
}

export function listDictData(query: DictDataQuery): Promise<PageResult<DictDataView>> {
  return get<PageResult<DictDataView>>('/system/dicts/data', { ...query })
}

export function createDictData(payload: DictDataSavePayload): Promise<DictDataView> {
  return post<DictDataView>('/system/dicts/data', payload)
}

export function updateDictData(id: string, payload: DictDataSavePayload): Promise<DictDataView> {
  return put<DictDataView>(`/system/dicts/data/${encodeURIComponent(id)}`, payload)
}

export function deleteDictData(id: string): Promise<void> {
  return del<void>(`/system/dicts/data/${encodeURIComponent(id)}`)
}

export function getDictOptions(dictType: string): Promise<DictDataView[]> {
  return get<DictDataView[]>(`/system/dicts/options/${encodeURIComponent(dictType)}`)
}

// -------------------------------------------------------------------- configs

export function listConfigs(query: ConfigQuery): Promise<PageResult<ConfigView>> {
  return get<PageResult<ConfigView>>('/system/configs', { ...query })
}

export function getConfigItem(id: string): Promise<ConfigView> {
  return get<ConfigView>(`/system/configs/${encodeURIComponent(id)}`)
}

export function createConfig(payload: ConfigSavePayload): Promise<ConfigView> {
  return post<ConfigView>('/system/configs', payload)
}

export function updateConfig(id: string, payload: ConfigSavePayload): Promise<ConfigView> {
  return put<ConfigView>(`/system/configs/${encodeURIComponent(id)}`, payload)
}

export function deleteConfig(id: string): Promise<void> {
  return del<void>(`/system/configs/${encodeURIComponent(id)}`)
}

// -------------------------------------------------------------------- logs (read-only)

export function listAuditLogs(query: AuditLogQuery): Promise<PageResult<AuditLogView>> {
  return get<PageResult<AuditLogView>>('/system/audit-logs', { ...query })
}

export function listLoginLogs(query: LoginLogQuery): Promise<PageResult<LoginLogView>> {
  return get<PageResult<LoginLogView>>('/system/login-logs', { ...query })
}

/** Synchronous XLSX export: the response is a Blob (not wrapped in Result). */
export function exportAuditLogs(query: AuditLogQuery): Promise<Blob> {
  return request.get<Blob>('/system/audit-logs/export', {
    params: cleanParams({ ...query }),
    responseType: 'blob',
    timeout: 0,
  })
}

export function exportLoginLogs(query: LoginLogQuery): Promise<Blob> {
  return request.get<Blob>('/system/login-logs/export', {
    params: cleanParams({ ...query }),
    responseType: 'blob',
    timeout: 0,
  })
}
