/** Stage 12-1 unified search DTOs. Long ids are serialized as strings. */

export type SearchDocType = 'CUSTOMER' | 'OPPORTUNITY' | 'KB_DOC'

export interface SearchHit {
  type: SearchDocType | string
  id: string
  title: string
  snippet: string
  url: string
  permissionCode: string
}

export interface SearchGroup {
  type: string
  label: string
  total: number
  items: SearchHit[]
}

export interface SearchResponse {
  keyword: string
  total: number
  groups: SearchGroup[]
  engine: string
  tookMs: number
}

export interface RebuildResponse {
  tenantId: string
  indexed: number
  contributors: Record<string, number>
  tookMs: number
}
