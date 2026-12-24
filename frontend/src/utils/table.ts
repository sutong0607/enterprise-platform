import type { ProTableQuery, ProTableResult } from '../types/table'

/** Compare two cell values for local sorting (nulls last, numbers numerically, text locale-aware). */
export function compareValues(a: unknown, b: unknown): number {
  if (a === b) return 0
  if (a === null || a === undefined) return 1
  if (b === null || b === undefined) return -1
  if (typeof a === 'number' && typeof b === 'number') return a - b
  if (typeof a === 'boolean' && typeof b === 'boolean') return Number(a) - Number(b)
  return String(a).localeCompare(String(b), 'zh-CN')
}

/** Sort + slice a client-side list according to a ProTable query. */
export function localTableResult<T extends object>(
  rows: T[],
  query: ProTableQuery,
): ProTableResult<T> {
  const sorted = [...rows]
  if (query.sortBy) {
    const key = query.sortBy
    const direction = query.sortOrder === 'desc' ? -1 : 1
    sorted.sort(
      (a, b) =>
        direction *
        compareValues((a as Record<string, unknown>)[key], (b as Record<string, unknown>)[key]),
    )
  }
  const size = Math.max(1, query.size)
  const page = Math.max(1, query.page)
  const start = (page - 1) * size
  return { list: sorted.slice(start, start + size), total: sorted.length }
}

/** Flatten a tree while keeping depth and parent lookup for select labels. */
export interface FlatTreeItem<T> {
  node: T
  depth: number
  parent: T | null
}

export function flattenTree<T>(
  nodes: T[],
  getChildren: (node: T) => T[] | undefined,
): FlatTreeItem<T>[] {
  const out: FlatTreeItem<T>[] = []
  const walk = (items: T[], depth: number, parent: T | null): void => {
    for (const node of items) {
      out.push({ node, depth, parent })
      const children = getChildren(node)
      if (children && children.length) walk(children, depth + 1, node)
    }
  }
  walk(nodes, 0, null)
  return out
}

/** Flatten + filter a tree, keeping ancestors of matching nodes. */
export function filterTree<T>(
  nodes: T[],
  getChildren: (node: T) => T[] | undefined,
  matches: (node: T) => boolean,
): T[] {
  const out: T[] = []
  for (const node of nodes) {
    const children = filterTree(getChildren(node) ?? [], getChildren, matches)
    if (matches(node) || children.length) {
      out.push({ ...node, children } as T)
    }
  }
  return out
}
