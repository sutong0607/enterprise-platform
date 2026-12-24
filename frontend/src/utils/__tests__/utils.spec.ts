import { afterEach, describe, expect, it, vi } from 'vitest'
import { compareValues, filterTree, flattenTree, localTableResult } from '../table'
import { formatDateTime, formatDuration, formatFileSize, textOrDash } from '../format'
import { applyTheme } from '../theme'
import { saveBlob, timestampForFile } from '../download'

interface Node {
  id: string
  name: string
  children?: Node[]
}

const tree: Node[] = [
  {
    id: '1',
    name: 'root-a',
    children: [
      { id: '11', name: 'child-a1', children: [{ id: '111', name: 'leaf-a11' }] },
      { id: '12', name: 'child-a2' },
    ],
  },
  { id: '2', name: 'root-b' },
]

describe('table utils', () => {
  it('compares values with nulls last and numeric/boolean/string semantics', () => {
    expect(compareValues(1, 1)).toBe(0)
    expect(compareValues(1, 2)).toBeLessThan(0)
    expect(compareValues(null, 2)).toBeGreaterThan(0)
    expect(compareValues(2, undefined)).toBeLessThan(0)
    expect(compareValues(true, false)).toBeGreaterThan(0)
    expect(compareValues('a', 'b')).toBeLessThan(0)
    expect(compareValues('10', '2')).toBeLessThan(0)
  })

  it('sorts and paginates a client-side list without mutating the source', () => {
    const rows = [
      { name: 'b', n: 2 },
      { name: 'a', n: 3 },
      { name: 'c', n: 1 },
    ]
    const byName = localTableResult(rows, { page: 1, size: 2, sortBy: 'name', sortOrder: 'asc' })
    expect(byName.total).toBe(3)
    expect(byName.list.map((row) => row.name)).toEqual(['a', 'b'])
    expect(rows.map((row) => row.name)).toEqual(['b', 'a', 'c'])

    const byNumberDesc = localTableResult(rows, {
      page: 1,
      size: 10,
      sortBy: 'n',
      sortOrder: 'desc',
    })
    expect(byNumberDesc.list.map((row) => row.n)).toEqual([3, 2, 1])

    const secondPage = localTableResult(rows, { page: 2, size: 2 })
    expect(secondPage.list).toHaveLength(1)
    expect(secondPage.total).toBe(3)

    const clamped = localTableResult(rows, { page: 0, size: 0 })
    expect(clamped.list).toEqual([{ name: 'b', n: 2 }])
  })

  it('flattens trees with depth/parent and filters while keeping ancestors', () => {
    const flat = flattenTree(tree, (node) => node.children)
    expect(flat.map((item) => `${item.depth}:${item.node.id}`)).toEqual([
      '0:1',
      '1:11',
      '2:111',
      '1:12',
      '0:2',
    ])
    expect(flat.find((item) => item.node.id === '111')?.parent).toBe(tree[0].children?.[0])

    const filtered = filterTree(
      tree,
      (node) => node.children,
      (node) => node.name.includes('leaf'),
    )
    expect(filtered).toHaveLength(1)
    expect(filtered[0].children?.[0].children?.map((node) => node.id)).toEqual(['111'])
    expect(
      filterTree(
        tree,
        (node) => node.children,
        () => false,
      ),
    ).toEqual([])
  })
})

describe('format / theme / download utils', () => {
  it('formats dates, durations, sizes and empty values', () => {
    expect(formatDateTime(null)).toBe('—')
    expect(formatDateTime('2024-01-02T03:04:05.123')).toBe('2024-01-02 03:04:05')
    expect(formatDateTime('2024-01-02')).toBe('2024-01-02')
    expect(textOrDash(null)).toBe('—')
    expect(textOrDash('')).toBe('—')
    expect(textOrDash(0)).toBe('0')
    expect(formatDuration(null)).toBe('—')
    expect(formatDuration(500)).toBe('500 ms')
    expect(formatDuration(1500)).toBe('1.50 s')
    expect(formatFileSize('')).toBe('—')
    expect(formatFileSize('abc')).toBe('—')
    expect(formatFileSize(512)).toBe('512 B')
    expect(formatFileSize(2048)).toBe('2.0 KB')
    expect(formatFileSize(5 * 1024 * 1024)).toBe('5.00 MB')
    expect(formatFileSize(2 * 1024 * 1024 * 1024)).toBe('2.00 GB')
  })

  it('applies dark mode and primary colour derivatives to the document root', () => {
    applyTheme(true, '#2563eb')
    const root = document.documentElement
    expect(root.classList.contains('dark')).toBe(true)
    expect(root.style.colorScheme).toBe('dark')
    expect(root.style.getPropertyValue('--el-color-primary')).toBe('#2563eb')
    expect(root.style.getPropertyValue('--el-color-primary-light-3')).toMatch(/^#[0-9a-f]{6}$/)
    expect(root.style.getPropertyValue('--el-color-primary-dark-2')).toMatch(/^#[0-9a-f]{6}$/)

    applyTheme(false, '#0f766e')
    expect(root.classList.contains('dark')).toBe(false)
    expect(root.style.colorScheme).toBe('light')
    expect(root.style.getPropertyValue('--el-color-primary')).toBe('#0f766e')
  })

  it('builds export timestamps and saves blobs via a temporary link', () => {
    expect(timestampForFile(new Date(2024, 0, 2, 3, 4, 5))).toBe('20240102-030405')
    const createObjectURL = vi.fn(() => 'blob:fake')
    const revokeObjectURL = vi.fn()
    vi.stubGlobal('URL', { ...URL, createObjectURL, revokeObjectURL })
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined)
    const blob = new Blob(['x'])
    saveBlob(blob, 'report.xlsx')
    expect(createObjectURL).toHaveBeenCalledWith(blob)
    expect(click).toHaveBeenCalled()
    expect(document.querySelectorAll('a[download="report.xlsx"]')).toHaveLength(0)
    click.mockRestore()
    vi.unstubAllGlobals()
  })
})

afterEach(() => {
  vi.restoreAllMocks()
})
