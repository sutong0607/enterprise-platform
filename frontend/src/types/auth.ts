/**
 * Contracts mirrored from `com.enterprise.platform.iam.dto.AuthDtos`.
 *
 * Long ids are serialized as strings by the backend Jackson config, so every id
 * is typed as string. Never coerce ids to numbers in the frontend.
 */
export type MenuType = 'M' | 'C' | 'F'
export type Id = string

export interface UserInfo {
  id: Id
  tenantId: Id
  username: string
  nickname: string | null
  realName: string | null
  deptId: Id | null
  mobile: string | null
  email: string | null
  avatar: string | null
  status: number
}

/** Node of the role + permission filtered menu tree returned by GET /auth/me. */
export interface MenuNode {
  id: Id
  parentId: Id | null
  menuName: string
  menuType: MenuType | string
  routePath: string | null
  componentPath: string | null
  icon: string | null
  permissionCode: string | null
  perms: string | null
  sortNo: number
  visible: number
  children: MenuNode[]
}

export interface LoginResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresIn: number
  user: UserInfo
  permissions: string[]
}

export interface MeResponse {
  user: UserInfo
  roles: string[]
  permissions: string[]
  menus: MenuNode[]
}

export interface CaptchaResponse {
  uuid: string
  imageBase64: string
}

/** Backend login request body (field names `uuid` / `code` are Stage 3 contract). */
export interface LoginRequestBody {
  tenantCode?: string
  username: string
  password: string
  uuid: string
  code: string
}
