import type { Component } from 'vue'
import type { RouteRecordRaw } from 'vue-router'
import type { MenuNode } from '../types/auth'

/**
 * Route metadata derived from backend menu nodes.
 * `public` marks the static whitelist routes (login / 403 / 404 / 500).
 */
declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    icon?: string
    perms?: string
    menuId?: string
    breadcrumb?: string[]
    buttons?: MenuButton[]
    componentPath?: string | null
    keepAlive?: boolean
    public?: boolean
  }
}

export interface MenuButton {
  title: string
  perms: string
}

export interface MenuRouteOptions {
  /** Map a backend `componentPath` (e.g. `system/user/index`) to a view component. */
  resolveView: (componentPath: string) => Component | undefined
  /** View used when no Stage 5/6 view exists for a componentPath yet. */
  fallback: Component
}

/** Join a parent path and a (possibly relative) routePath from the menu node. */
export function joinRoutePath(parentPath: string, routePath: string | null | undefined): string {
  const raw = (routePath ?? '').trim()
  if (!raw) return normalizePath(parentPath)
  const full = raw.startsWith('/')
    ? raw
    : `${parentPath.replace(/\/+$/, '')}/${raw.replace(/^\/+/, '')}`
  return normalizePath(full)
}

function normalizePath(path: string): string {
  if (!path) return '/'
  let normalized = `/${path}`.replace(/\/{2,}/g, '/')
  if (normalized.length > 1) normalized = normalized.replace(/\/+$/, '')
  return normalized || '/'
}

function permissionOf(node: MenuNode): string | undefined {
  const perms = (node.perms ?? '').trim()
  if (perms) return perms
  // Legacy /auth/me contract: nodes also carry permissionCode; use it when perms is absent.
  const legacy = (node.permissionCode ?? '').trim()
  return legacy || undefined
}

/** F (button) descendants of a page node; these never become routes themselves. */
function collectButtons(node: MenuNode): MenuButton[] {
  const buttons: MenuButton[] = []
  for (const child of node.children ?? []) {
    if (child.menuType === 'F') {
      const perms = permissionOf(child)
      if (perms) buttons.push({ title: child.menuName, perms })
    } else {
      buttons.push(...collectButtons(child))
    }
  }
  return buttons
}

/**
 * Convert the /auth/me menu tree into flat child routes for the Root/Layout route.
 *
 * - M (directory): no route of its own; recurse into children to keep breadcrumbs.
 * - C (page): one route; componentPath is resolved lazily via `resolveView`,
 *   unknown componentPath falls back to the provided placeholder.
 * - F (button): never produces a route; it becomes `meta.buttons` for the page.
 * - meta.perms comes from the menu node's perms/permissionCode (data, not hard-coded).
 */
export function menusToRoutes(menus: MenuNode[], options: MenuRouteOptions): RouteRecordRaw[] {
  const routes: RouteRecordRaw[] = []

  const walk = (nodes: MenuNode[], parentPath: string, trail: string[]): void => {
    for (const node of nodes) {
      if (node.menuType === 'F') continue
      const fullPath = joinRoutePath(parentPath, node.routePath)
      const nextTrail = [...trail, node.menuName]
      if (node.menuType === 'C') {
        if (!(node.routePath ?? '').trim()) continue
        const componentPath = (node.componentPath ?? '').trim() || null
        const resolved = componentPath ? options.resolveView(componentPath) : undefined
        const perms = permissionOf(node)
        routes.push({
          path: normalizePath(fullPath).replace(/^\/+/, ''),
          name: `Menu_${node.id}`,
          component: resolved ?? options.fallback,
          meta: {
            title: node.menuName,
            icon: node.icon ?? undefined,
            perms,
            menuId: String(node.id),
            breadcrumb: nextTrail,
            buttons: collectButtons(node),
            componentPath,
            keepAlive: true,
          },
        })
      } else if (node.menuType === 'M') {
        walk(node.children ?? [], fullPath, nextTrail)
      }
    }
  }

  walk(menus, '', [])
  return routes
}

/** Path of the first C page in menu order; used for `/` redirect and post-login landing. */
export function findFirstRoutePath(menus: MenuNode[]): string | null {
  const walk = (nodes: MenuNode[], parentPath: string): string | null => {
    for (const node of nodes) {
      if (node.menuType === 'F') continue
      if (node.menuType === 'C' && (node.routePath ?? '').trim()) {
        return joinRoutePath(parentPath, node.routePath)
      }
      if (node.menuType === 'M') {
        const found = walk(node.children ?? [], joinRoutePath(parentPath, node.routePath))
        if (found) return found
      }
    }
    return null
  }
  return walk(menus, '')
}
