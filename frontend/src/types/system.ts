/**
 * Frontend mirrors of the IAM admin DTOs (AuthDtos-adjacent management APIs).
 * All Long ids arrive as JSON strings — keep them as strings end-to-end.
 */
import type { PageResult } from './api'

export type { PageResult }

export interface UserView {
  id: string
  username: string
  nickname: string | null
  realName: string | null
  deptId: string | null
  mobile: string | null
  email: string | null
  gender: number | null
  avatar: string | null
  status: number
  remark: string | null
  roleIds: string[]
}

export interface UserCreatePayload {
  username: string
  password: string
  nickname?: string
  realName?: string
  deptId?: string
  mobile?: string
  email?: string
  gender?: number
  avatar?: string
  status?: number
  remark?: string
  roleIds?: string[]
}

export interface UserUpdatePayload {
  nickname?: string
  realName?: string
  deptId?: string | null
  mobile?: string
  email?: string
  gender?: number
  avatar?: string
  status?: number
  remark?: string
  roleIds?: string[]
}

export interface RoleView {
  id: string
  roleCode: string
  roleName: string
  dataScope: string
  dataScopeName: string | null
  sortNo: number | null
  status: number
  remark: string | null
}

export interface RoleDetail {
  role: RoleView
  menuIds: string[]
  permissionIds: string[]
  deptIds: string[]
}

export interface RoleSavePayload {
  roleCode: string
  roleName: string
  dataScope?: string
  sortNo?: number
  status?: number
  remark?: string
}

export interface RoleAssignPayload {
  menuIds?: string[]
  permissionIds?: string[]
  deptIds?: string[]
}

export interface DeptNode {
  id: string
  parentId: string | null
  deptName: string
  sortNo: number | null
  leaderId: string | null
  phone: string | null
  email: string | null
  status: number
  path: string | null
  children: DeptNode[]
}

export interface DeptSavePayload {
  parentId?: string | number
  deptName?: string
  sortNo?: number
  leaderId?: string
  phone?: string
  email?: string
  status?: number
}

export interface AdminMenuNode {
  id: string
  parentId: string | null
  menuName: string
  menuType: string
  routePath: string | null
  componentPath: string | null
  redirect: string | null
  icon: string | null
  permissionCode: string | null
  perms: string | null
  sortNo: number | null
  visible: number
  status: number
  children: AdminMenuNode[]
}

export interface MenuSavePayload {
  parentId?: string | number
  menuName?: string
  menuType?: string
  routePath?: string
  componentPath?: string
  redirect?: string
  icon?: string
  permissionCode?: string
  sortNo?: number
  visible?: number
  status?: number
}

export interface PermissionView {
  id: string
  permissionCode: string
  permissionName: string
  module: string
  resource: string
  action: string
  description: string | null
  status: number
}

export interface PermissionSavePayload {
  permissionCode: string
  permissionName: string
  description?: string | null
  status?: number
}

export interface PermissionUpdatePayload {
  permissionName?: string
  description?: string | null
  status?: number
}

export interface TenantView {
  id: string
  tenantCode: string
  tenantName: string
  contactName: string | null
  contactPhone: string | null
  contactEmail: string | null
  status: number
  expireAt: string | null
  maxUserCount: number
  packageCode: string | null
  remark: string | null
  userCount: number
  createdAt: string | null
  updatedAt: string | null
}

export interface TenantQuery {
  page: number
  size: number
  keyword?: string
  status?: number | string
  packageCode?: string
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export interface TenantCreatePayload {
  tenantCode: string
  tenantName: string
  contactName?: string
  contactPhone?: string
  contactEmail?: string
  status?: number
  expireAt?: string
  maxUserCount?: number
  packageCode?: string
  remark?: string
  adminUsername?: string
  adminPassword: string
  adminNickname?: string
}

export interface TenantUpdatePayload {
  tenantCode?: string
  tenantName?: string
  contactName?: string
  contactPhone?: string
  contactEmail?: string
  status?: number
  expireAt?: string
  maxUserCount?: number
  packageCode?: string
  remark?: string
}

export interface TenantPurgeResult {
  tenantId: string
  tenantCode: string
  archiveId: string
  tableCounts: Record<string, number>
  totalArchivedRows: number
  deletedRows: number
  purgedAt: string
}

export interface DictTypeView {
  id: string
  dictName: string
  dictType: string
  status: number
  remark: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface DictDataView {
  id: string
  dictType: string
  dictLabel: string
  dictValue: string
  cssClass: string | null
  listClass: string | null
  isDefault: number
  sortNo: number
  status: number
  remark: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface DictTypeSavePayload {
  dictName: string
  dictType: string
  status?: number
  remark?: string
}

export interface DictDataSavePayload {
  dictType: string
  dictLabel: string
  dictValue: string
  cssClass?: string
  listClass?: string
  isDefault?: number
  sortNo?: number
  status?: number
  remark?: string
}

export interface ConfigView {
  id: string
  configKey: string
  configValue: string
  configName: string
  isSystem: number
  remark: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface ConfigSavePayload {
  configKey: string
  configName: string
  configValue?: string
  isSystem?: number
  remark?: string
}

export interface AuditLogView {
  id: string
  traceId: string
  userId: string
  username: string | null
  module: string
  resource: string
  action: string
  httpMethod: string | null
  requestUri: string | null
  requestParams: string | null
  success: number
  errorMsg: string | null
  ip: string | null
  userAgent: string | null
  durationMs: number
  createdAt: string | null
}

export interface LoginLogView {
  id: string
  userId: string
  username: string | null
  loginType: string
  success: number
  ip: string | null
  userAgent: string | null
  message: string | null
  createdAt: string | null
}

export interface DictTypeQuery {
  page: number
  size: number
  keyword?: string
  status?: string | number
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export interface DictDataQuery {
  page: number
  size: number
  dictType?: string
  keyword?: string
  status?: string | number
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export interface ConfigQuery {
  page: number
  size: number
  keyword?: string
  isSystem?: string | number
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export interface AuditLogQuery {
  page: number
  size: number
  module?: string
  username?: string
  userId?: string | number
  success?: string | number
  startTime?: string
  endTime?: string
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export interface LoginLogQuery {
  page: number
  size: number
  username?: string
  userId?: string | number
  success?: string | number
  loginType?: string
  startTime?: string
  endTime?: string
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export type { PageResult as SystemPageResult }
