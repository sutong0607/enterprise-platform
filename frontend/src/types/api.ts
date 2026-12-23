/** Unified API envelope returned by every platform endpoint. */
export interface ApiResult<T> {
  code: number
  message: string
  data: T
  traceId: string
}

/** Backend `PageResult<T>` (used by management list APIs from Stage 6 onward). */
export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
}
