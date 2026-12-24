import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'

const mocks = vi.hoisted(() => ({
  searchGlobal: vi.fn(),
  push: vi.fn(),
}))

vi.mock('../../api/search', () => ({ searchGlobal: mocks.searchGlobal }))
vi.mock('vue-router', async (importOriginal) => {
  const actual = await importOriginal<typeof import('vue-router')>()
  return { ...actual, useRouter: () => ({ push: mocks.push }) }
})

import GlobalSearch from '../GlobalSearch.vue'

const response = {
  keyword: '客户',
  total: 2,
  engine: 'mysql',
  tookMs: 4,
  groups: [
    {
      type: 'CUSTOMER',
      label: '客户',
      total: 1,
      items: [
        {
          type: 'CUSTOMER',
          id: 'c1',
          title: 'S12 客户',
          snippet: '客户编号 S12-C-001 | 软件 | 备注',
          url: '/crm/customer?id=c1',
          permissionCode: 'crm:customer:list',
        },
      ],
    },
    {
      type: 'KB_DOC',
      label: '知识库',
      total: 1,
      items: [
        {
          type: 'KB_DOC',
          id: 'k1',
          title: '客户手册',
          snippet: '知识库正文中的客户说明',
          url: '/kb/doc?docId=k1',
          permissionCode: 'kb:doc:read',
        },
      ],
    },
  ],
}

let wrapper: ReturnType<typeof mount>

async function openSearch() {
  await wrapper.find('[data-testid="global-search-trigger"]').trigger('click')
  await nextTick()
  await flushPromises()
}

beforeEach(() => {
  mocks.searchGlobal.mockReset().mockResolvedValue(response)
  mocks.push.mockReset().mockResolvedValue(undefined)
  wrapper?.unmount()
})

describe('GlobalSearch (⌘K 全局搜索)', () => {
  it('opens via the trigger, searches and navigates to a grouped hit', async () => {
    wrapper = mount(GlobalSearch, {
      global: { plugins: [ElementPlus], stubs: { teleport: true } },
    })
    await openSearch()
    expect(wrapper.find('[data-testid="global-search-dialog"]').exists()).toBe(true)

    await wrapper.find('[data-testid="global-search-input"]').setValue('客户')
    await wrapper.find('[data-testid="global-search-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.searchGlobal).toHaveBeenCalledWith({ keyword: '客户' })
    expect(wrapper.findAll('[data-testid="global-search-group"]')).toHaveLength(2)
    expect(wrapper.findAll('[data-testid="global-search-group"]')[0].text()).toContain('客户')
    expect(wrapper.find('[data-testid="global-search-summary"]').text()).toContain('共 2 条')
    expect(wrapper.find('[data-testid="global-search-summary"]').text()).toContain('mysql')
    expect(wrapper.text()).toContain('S12 客户')

    await wrapper.findAll('[data-testid="global-search-hit"]')[0].trigger('click')
    await flushPromises()
    expect(mocks.push).toHaveBeenCalledWith('/crm/customer?id=c1')
  })

  it('ignores a blank keyword and opens with the Ctrl/Meta+K shortcut', async () => {
    wrapper = mount(GlobalSearch, {
      global: { plugins: [ElementPlus], stubs: { teleport: true } },
    })
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', metaKey: true }))
    await nextTick()
    await flushPromises()
    expect(wrapper.find('[data-testid="global-search-dialog"]').exists()).toBe(true)

    await wrapper.find('[data-testid="global-search-input"]').setValue('   ')
    await wrapper.find('[data-testid="global-search-submit"]').trigger('click')
    await flushPromises()
    expect(mocks.searchGlobal).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="global-search-summary"]').exists()).toBe(false)

    expect(wrapper.find('[data-testid="global-search-trigger"]').attributes('data-active')).toBe(
      'true',
    )
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', metaKey: true }))
    await nextTick()
    expect(wrapper.find('[data-testid="global-search-trigger"]').attributes('data-active')).toBe(
      'false',
    )
  })
})
