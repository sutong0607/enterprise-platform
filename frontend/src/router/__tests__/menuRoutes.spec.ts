import { describe, expect, it, vi } from 'vitest'
import { defineComponent, type Component } from 'vue'
import type { MenuNode } from '../../types/auth'
import { safeRedirect } from '../../utils/redirect'
import {
  findFirstRoutePath,
  joinRoutePath,
  menusToRoutes,
  type MenuRouteOptions,
} from '../menuRoutes'

const DashboardStub = defineComponent({ name: 'DashboardStub' })
const UserStub = defineComponent({ name: 'UserStub' })
const NestedStub = defineComponent({ name: 'NestedStub' })
const FallbackStub = defineComponent({ name: 'FallbackStub' })

function node(
  partial: Partial<MenuNode> & Pick<MenuNode, 'id' | 'menuName' | 'menuType'>,
): MenuNode {
  return {
    parentId: null,
    routePath: null,
    componentPath: null,
    icon: null,
    permissionCode: null,
    perms: null,
    sortNo: 0,
    visible: 1,
    children: [],
    ...partial,
  }
}

const button = (id: string, name: string, perms: string): MenuNode =>
  node({ id, menuName: name, menuType: 'F', perms, permissionCode: perms })

const userMenu = node({
  id: '1007',
  parentId: '1002',
  menuName: '用户管理',
  menuType: 'C',
  routePath: '/system/user',
  componentPath: 'system/user/index',
  icon: 'User',
  permissionCode: 'system:user:list',
  perms: 'system:user:list',
  children: [
    button('1008', '新增', 'system:user:create'),
    button('1009', '修改', 'system:user:update'),
  ],
})

const deptMenu = node({
  id: '1013',
  parentId: '1002',
  menuName: '部门管理',
  menuType: 'C',
  routePath: '/system/dept',
  componentPath: 'system/dept/index',
  icon: 'Tree',
  permissionCode: 'system:dept:list',
  perms: null,
})

const unknownMenu = node({
  id: '1099',
  menuName: '未建视图',
  menuType: 'C',
  routePath: '/system/unknown',
  componentPath: 'system/unknown/index',
  permissionCode: 'system:unknown:list',
})

const fullTree: MenuNode[] = [
  node({
    id: '1001',
    menuName: '工作台',
    menuType: 'C',
    routePath: '/dashboard',
    componentPath: 'dashboard/index',
    icon: 'Odometer',
    permissionCode: 'dashboard:overview:view',
    perms: 'dashboard:overview:view',
  }),
  node({ id: '1999', menuName: '游离按钮', menuType: 'F', routePath: '/never', perms: 'x' }),
  node({
    id: '1002',
    menuName: '系统管理',
    menuType: 'M',
    routePath: '/system',
    icon: 'Setting',
    children: [userMenu, deptMenu, unknownMenu],
  }),
  node({
    id: '1200',
    menuName: '嵌套示例',
    menuType: 'M',
    routePath: '/nested/',
    children: [
      node({
        id: '1201',
        parentId: '1200',
        menuName: '相对路径页',
        menuType: 'C',
        routePath: 'page/',
        componentPath: 'nested/page/index',
        perms: 'nested:page:list',
      }),
    ],
  }),
]

function options(): MenuRouteOptions {
  const views: Record<string, Component> = {
    'dashboard/index': DashboardStub,
    'system/user/index': UserStub,
    'nested/page/index': NestedStub,
  }
  return {
    resolveView: vi.fn((path: string) => views[path]),
    fallback: FallbackStub,
  }
}

describe('menusToRoutes', () => {
  it('creates one flat child route per C node and never for F or M nodes', () => {
    const opts = options()
    const routes = menusToRoutes(fullTree, opts)

    // 1001 + 1007 + 1013 + 1099 + 1201; M nodes and all F nodes excluded.
    expect(routes.map((route) => route.name)).toEqual([
      'Menu_1001',
      'Menu_1007',
      'Menu_1013',
      'Menu_1099',
      'Menu_1201',
    ])
    expect(routes.map((route) => route.path)).toEqual([
      'dashboard',
      'system/user',
      'system/dept',
      'system/unknown',
      'nested/page',
    ])
    expect(routes.some((route) => route.path === 'never')).toBe(false)
    expect(opts.resolveView).not.toHaveBeenCalledWith('')
  })

  it('derives meta.perms from perms with permissionCode fallback, plus breadcrumb and buttons', () => {
    const routes = menusToRoutes(fullTree, options())
    const user = routes.find((route) => route.name === 'Menu_1007')
    const dept = routes.find((route) => route.name === 'Menu_1013')

    expect(user?.meta?.title).toBe('用户管理')
    expect(user?.meta?.perms).toBe('system:user:list')
    expect(user?.meta?.breadcrumb).toEqual(['系统管理', '用户管理'])
    expect(user?.meta?.icon).toBe('User')
    expect(user?.meta?.menuId).toBe('1007')
    expect(user?.meta?.componentPath).toBe('system/user/index')
    expect(user?.meta?.keepAlive).toBe(true)
    expect(user?.meta?.buttons).toEqual([
      { title: '新增', perms: 'system:user:create' },
      { title: '修改', perms: 'system:user:update' },
    ])

    // perms is null on this node, so the legacy permissionCode field is used.
    expect(dept?.meta?.perms).toBe('system:dept:list')
    expect(dept?.meta?.buttons).toEqual([])
  })

  it('resolves componentPath lazily and falls back to RoutePlaceholder when no view exists', () => {
    const opts = options()
    const routes = menusToRoutes(fullTree, opts)
    const dashboard = routes.find((route) => route.name === 'Menu_1001')
    const user = routes.find((route) => route.name === 'Menu_1007')
    const unknown = routes.find((route) => route.name === 'Menu_1099')

    expect(dashboard?.component).toBe(DashboardStub)
    expect(user?.component).toBe(UserStub)
    expect(unknown?.component).toBe(FallbackStub)
    expect(opts.resolveView).toHaveBeenCalledWith('system/unknown/index')
  })

  it('returns no routes for an F-only or empty menu tree', () => {
    const opts = options()
    expect(menusToRoutes([], opts)).toEqual([])
    expect(menusToRoutes([button('1', '只有按钮', 'x')], opts)).toEqual([])
  })
})

describe('findFirstRoutePath', () => {
  it('returns the first C page in menu order, skipping F and empty directories', () => {
    const tree: MenuNode[] = [
      button('1', '按钮', 'x'),
      node({ id: '2', menuName: '空目录', menuType: 'M', routePath: '/empty' }),
      node({
        id: '3',
        menuName: '系统',
        menuType: 'M',
        routePath: '/system',
        children: [node({ id: '4', menuName: '用户', menuType: 'C', routePath: '/system/user' })],
      }),
      node({ id: '5', menuName: '工作台', menuType: 'C', routePath: '/dashboard' }),
    ]
    expect(findFirstRoutePath(tree)).toBe('/system/user')
    expect(
      findFirstRoutePath([node({ id: '9', menuName: '首页', menuType: 'C', routePath: '/' })]),
    ).toBe('/')
    expect(findFirstRoutePath([button('1', '按钮', 'x')])).toBeNull()
  })

  it('joins relative child paths against the parent path', () => {
    const tree: MenuNode[] = [
      node({
        id: '1',
        menuName: '嵌套',
        menuType: 'M',
        routePath: '/nested',
        children: [node({ id: '2', menuName: '页', menuType: 'C', routePath: 'page' })],
      }),
    ]
    expect(findFirstRoutePath(tree)).toBe('/nested/page')
  })
})

describe('joinRoutePath', () => {
  it('normalises absolute and relative paths', () => {
    expect(joinRoutePath('', '/dashboard')).toBe('/dashboard')
    expect(joinRoutePath('/system', '/system/user')).toBe('/system/user')
    expect(joinRoutePath('/system/', 'user')).toBe('/system/user')
    expect(joinRoutePath('/nested/', 'page/')).toBe('/nested/page')
    expect(joinRoutePath('/system', 'user//')).toBe('/system/user')
    expect(joinRoutePath('/system', null)).toBe('/system')
    expect(joinRoutePath('', 'relative')).toBe('/relative')
  })
})

describe('safeRedirect', () => {
  it('accepts only same-origin absolute paths and rejects login/open-redirect targets', () => {
    expect(safeRedirect('/system/user?page=2')).toBe('/system/user?page=2')
    expect(safeRedirect('/dashboard')).toBe('/dashboard')
    expect(safeRedirect('https://evil.example')).toBeNull()
    expect(safeRedirect('//evil.example/path')).toBeNull()
    expect(safeRedirect('system/user')).toBeNull()
    expect(safeRedirect('/login')).toBeNull()
    expect(safeRedirect('/login?redirect=/x')).toBeNull()
    expect(safeRedirect('')).toBeNull()
    expect(safeRedirect(null)).toBeNull()
    expect(safeRedirect(123)).toBeNull()
  })
})
