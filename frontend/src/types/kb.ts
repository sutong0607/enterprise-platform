/** Stage 12-1 knowledge-base DTOs (Markdown documents, folders, versions). */

export type KbVisibility = 'PUBLIC' | 'ROLES' | 'PRIVATE'
export type KbDocVisibility = 'INHERIT' | 'RESTRICTED' | 'PRIVATE'

export interface KbSpaceView {
  id: string
  spaceName: string
  description: string | null
  visibility: KbVisibility
  visibleRoles: string[]
  ownerId: string
  createdAt: string
  updatedAt: string
}

export interface KbSpaceSavePayload {
  spaceName: string
  description?: string | null
  visibility?: string
  visibleRoles?: string[]
}

export interface KbDocView {
  id: string
  spaceId: string
  parentId: string
  docName: string
  docType: 'DIR' | 'DOC'
  content: string | null
  visibility: KbDocVisibility
  visibleRoles: string[]
  status: 'DRAFT' | 'PUBLISHED'
  currentVersion: number
  publishedVersion: number
  sortNo: number
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface KbDocSavePayload {
  spaceId?: string
  parentId?: string | number | null
  docName: string
  docType?: string
  content?: string | null
  visibility?: string
  visibleRoles?: string[]
  sortNo?: number
}

export interface KbVersionView {
  id: string
  docId: string
  versionNo: number
  docName: string
  content: string | null
  remark: string | null
  createdBy: string | null
  createdAt: string
}

export interface KbRoleOption {
  id: string
  code: string
  name: string
}
