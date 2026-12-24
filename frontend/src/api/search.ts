import type { RebuildResponse, SearchResponse } from '../types/search'
import { request } from './http'

export interface SearchQuery {
  keyword: string
  types?: string
  limit?: number
}

export function searchGlobal(query: SearchQuery): Promise<SearchResponse> {
  return request.get<SearchResponse>('/search', {
    params: {
      keyword: query.keyword,
      ...(query.types ? { types: query.types } : {}),
      ...(query.limit ? { limit: query.limit } : {}),
    },
  })
}

export function rebuildSearchIndex(): Promise<RebuildResponse> {
  return request.post<RebuildResponse>('/search/rebuild')
}
