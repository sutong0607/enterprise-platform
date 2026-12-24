import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import ProTable from '../ProTable.vue'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../types/table'

interface Row {
  id: string
  name: string
  age: number
  email: string
}

const baseColumns: ProTableColumn[] = [
  { key: 'name', prop: 'name', label: 'Name', sortable: true },
  { key: 'age', prop: 'age', label: 'Age' },
  { key: 'email', prop: 'email', label: 'Email' },
]

const pageOne: Row[] = [
  { id: '1', name: 'Alice', age: 30, email: 'alice@example.com' },
  { id: '2', name: 'Bob', age: 25, email: 'bob@example.com' },
]
const pageTwo: Row[] = [{ id: '3', name: 'Carol', age: 28, email: 'carol@example.com' }]

function mountTable(
  load: (query: ProTableQuery) => Promise<ProTableResult<Row>>,
  overrides: Record<string, unknown> = {},
): VueWrapper {
  return mount(ProTable, {
    props: {
      columns: baseColumns,
      load,
      rowKey: 'id',
      ...overrides,
    },
    global: { plugins: [ElementPlus] },
  })
}

describe('ProTable', () => {
  it('loads page 1 on mount and sends the expected query', async () => {
    const load = vi.fn<(query: ProTableQuery) => Promise<ProTableResult<Row>>>(async () => ({
      list: pageOne,
      total: 25,
    }))
    const wrapper = mountTable(load)
    await flushPromises()
    await nextTick()

    expect(load).toHaveBeenCalledTimes(1)
    expect(load.mock.calls[0][0]).toEqual({
      page: 1,
      size: 10,
      sortBy: undefined,
      sortOrder: undefined,
    })
    expect(wrapper.findAll('.el-table__row')).toHaveLength(2)
    expect(wrapper.text()).toContain('Alice')
    expect(wrapper.text()).toContain('alice@example.com')
  })

  it('requests the next page when clicking pagination and renders the new rows', async () => {
    const load = vi.fn(async (query: ProTableQuery) =>
      query.page === 1 ? { list: pageOne, total: 25 } : { list: pageTwo, total: 25 },
    )
    const wrapper = mountTable(load)
    await flushPromises()
    await nextTick()

    await wrapper.find('.btn-next').trigger('click')
    await flushPromises()
    await nextTick()

    expect(load).toHaveBeenCalledTimes(2)
    expect(load.mock.calls[1][0]).toMatchObject({ page: 2, size: 10 })
    expect(wrapper.text()).toContain('Carol')
    expect(wrapper.text()).not.toContain('Alice')
  })

  it('translates el-table sort-change into sortBy/sortOrder and resets to page 1', async () => {
    const load = vi.fn<(query: ProTableQuery) => Promise<ProTableResult<Row>>>(async () => ({
      list: pageOne,
      total: 25,
    }))
    const wrapper = mountTable(load)
    await flushPromises()
    await nextTick()

    const table = wrapper.findComponent({ name: 'ElTable' })
    table.vm.$emit('sort-change', { prop: 'name', order: 'ascending' })
    await flushPromises()
    await nextTick()

    expect(load).toHaveBeenCalledTimes(2)
    expect(load.mock.calls[1][0]).toMatchObject({
      page: 1,
      size: 10,
      sortBy: 'name',
      sortOrder: 'asc',
    })

    table.vm.$emit('sort-change', { prop: 'name', order: 'descending' })
    await flushPromises()
    await nextTick()
    expect(load.mock.calls[2][0]).toMatchObject({ sortBy: 'name', sortOrder: 'desc' })

    table.vm.$emit('sort-change', { prop: 'name', order: null })
    await flushPromises()
    await nextTick()
    expect(load.mock.calls[3][0]).toMatchObject({ sortBy: undefined, sortOrder: undefined })
  })

  it('toggles a column through the column-settings panel', async () => {
    const load = vi.fn<(query: ProTableQuery) => Promise<ProTableResult<Row>>>(async () => ({
      list: pageOne,
      total: 2,
    }))
    const wrapper = mountTable(load)
    await flushPromises()
    await nextTick()

    expect(wrapper.find('.el-table__header').text()).toContain('Email')

    await wrapper.find('[data-testid="pro-table-column-settings"]').trigger('click')
    await nextTick()
    expect(wrapper.find('[data-testid="pro-table-column-panel"]').exists()).toBe(true)

    const checkbox = wrapper.find('[data-testid="pro-table-col-email"] input')
    expect(checkbox.exists()).toBe(true)
    await checkbox.setValue(false)
    await nextTick()

    expect(wrapper.find('.el-table__header').text()).not.toContain('Email')
    expect(wrapper.find('.el-table__header').text()).toContain('Name')
    expect(wrapper.find('.el-table__header').text()).toContain('Age')
  })

  it('shows an error state with retry and recovers on retry', async () => {
    const load = vi
      .fn<(query: ProTableQuery) => Promise<ProTableResult<Row>>>()
      .mockRejectedValueOnce(new Error('网络异常，无法连接服务器'))
      .mockResolvedValueOnce({ list: pageOne, total: 2 })
    const wrapper = mountTable(load)
    await flushPromises()
    await nextTick()

    const errorState = wrapper.find('[data-testid="pro-table-error"]')
    expect(errorState.exists()).toBe(true)
    expect(errorState.text()).toContain('网络异常，无法连接服务器')

    await wrapper.find('[data-testid="pro-table-retry"]').trigger('click')
    await flushPromises()
    await nextTick()

    expect(load).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="pro-table-error"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('Alice')
  })

  it('renders the empty state when the loader returns no rows', async () => {
    const load = vi.fn<(query: ProTableQuery) => Promise<ProTableResult<Row>>>(async () => ({
      list: [],
      total: 0,
    }))
    const wrapper = mountTable(load)
    await flushPromises()
    await nextTick()

    expect(wrapper.text()).toContain('暂无数据')
    expect(wrapper.find('.el-table__row').exists()).toBe(false)
  })
})
