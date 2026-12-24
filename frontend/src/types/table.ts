/** Column definition consumed by the reusable ProTable component. */
export interface ProTableColumn {
  /** Stable setting key (also the row property name when `prop` is omitted). */
  key: string
  /** Backend field name used for cell value and custom sorting. */
  prop?: string
  label: string
  width?: number | string
  minWidth?: number | string
  sortable?: boolean
  /** Name of the scoped slot rendering this column's cell. */
  slotName?: string
  align?: 'left' | 'center' | 'right'
  showOverflowTooltip?: boolean
  /** false = cannot be hidden in the column-settings panel. */
  hideable?: boolean
}

export interface ProTableQuery {
  page: number
  size: number
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export interface ProTableResult<T> {
  list: T[]
  total: number
}
