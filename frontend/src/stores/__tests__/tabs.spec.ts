import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { TABS_KEY } from '../../utils/storage'
import { useTabsStore } from '../tabs'

beforeEach(() => {
  setActivePinia(createPinia())
})

describe('tabs store', () => {
  it('visits, dedupes by path and persists tabs to sessionStorage', () => {
    const tabs = useTabsStore()
    tabs.visit('/dashboard', '工作台')
    tabs.visit('/system/user', '用户管理')
    tabs.visit('/dashboard', '工作台（新标题）')

    expect(tabs.tabs).toEqual([
      { path: '/dashboard', title: '工作台（新标题）' },
      { path: '/system/user', title: '用户管理' },
    ])
    expect(tabs.activePath).toBe('/dashboard')
    expect(JSON.parse(sessionStorage.getItem(TABS_KEY) ?? '[]')).toEqual(tabs.tabs)
  })

  it('restores persisted tabs into a fresh store (F5 scenario)', () => {
    const first = useTabsStore()
    first.visit('/dashboard', '工作台')
    first.visit('/system/user', '用户管理')

    setActivePinia(createPinia())
    const restored = useTabsStore()
    expect(restored.tabs).toEqual([
      { path: '/dashboard', title: '工作台' },
      { path: '/system/user', title: '用户管理' },
    ])
  })

  it('closing the active tab returns a neighbour; closing a background tab returns null', () => {
    const tabs = useTabsStore()
    tabs.visit('/a', 'A')
    tabs.visit('/b', 'B')
    tabs.visit('/c', 'C')

    // Closing a background tab still removes it, but returns null (no navigation needed).
    expect(tabs.close('/a')).toBeNull()
    expect(tabs.tabs.map((tab) => tab.path)).toEqual(['/b', '/c'])

    tabs.setActive('/c')
    expect(tabs.close('/c')).toBe('/b')
    expect(tabs.activePath).toBe('/b')

    expect(tabs.close('/b')).toBeNull()
    expect(tabs.tabs).toEqual([])
  })

  it('prunes invalid paths and drops activePath when it no longer exists', () => {
    const tabs = useTabsStore()
    tabs.visit('/dashboard', '工作台')
    tabs.visit('/gone', '已删除')
    tabs.setActive('/gone')

    tabs.prune((path) => path === '/dashboard')

    expect(tabs.tabs).toEqual([{ path: '/dashboard', title: '工作台' }])
    expect(tabs.activePath).toBe('')
  })

  it('reset clears memory and sessionStorage', () => {
    const tabs = useTabsStore()
    tabs.visit('/dashboard', '工作台')
    tabs.reset()

    expect(tabs.tabs).toEqual([])
    expect(tabs.activePath).toBe('')
    expect(sessionStorage.getItem(TABS_KEY)).toBeNull()
  })
})
