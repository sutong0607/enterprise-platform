import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import DefaultLayout from '../layouts/DefaultLayout.vue'
import ForbiddenView from '../views/error/ForbiddenView.vue'
import NotFoundView from '../views/error/NotFoundView.vue'
import ServerErrorView from '../views/error/ServerErrorView.vue'
import LoginView from '../views/login/index.vue'
import { t } from '../i18n'
import { useAuthStore } from '../stores/auth'
import { useTabsStore } from '../stores/tabs'
import type { MenuNode } from '../types/auth'
import { findFirstRoutePath, menusToRoutes } from './menuRoutes'
import { legacyRedirects } from './legacyRedirects'
import { safeRedirect } from '../utils/redirect'
import { RoutePlaceholder, resolveView } from './viewLoader'

const ROOT_NAME = 'Root'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: LoginView,
    meta: { public: true },
  },
  {
    path: '/403',
    name: 'Forbidden',
    component: ForbiddenView,
    meta: { public: true },
  },
  {
    path: '/404',
    name: 'NotFoundPage',
    component: NotFoundView,
    meta: { public: true },
  },
  {
    path: '/500',
    name: 'ServerError',
    component: ServerErrorView,
    meta: { public: true },
  },
  // Stage 15-1: old bookmarks for retired placeholder menus redirect to live pages.
  ...legacyRedirects,
  {
    path: '/',
    name: ROOT_NAME,
    component: DefaultLayout,
    children: [],
  },
  {
    // Catch-all: logged-in users see the 404 view; guests are sent to /login by the guard.
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: NotFoundView,
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

let dynamicRoutesReady = false
let routeRemovers: Array<() => void> = []

/** Install dynamic routes from the /auth/me menu tree as children of the Layout root. */
export function installDynamicRoutes(menus: MenuNode[]): void {
  for (const remove of routeRemovers) remove()
  routeRemovers = []
  const generated = menusToRoutes(menus, { resolveView, fallback: RoutePlaceholder })
  for (const route of generated) {
    routeRemovers.push(router.addRoute(ROOT_NAME, route))
  }
  dynamicRoutesReady = true
}

export function resetDynamicRoutes(): void {
  for (const remove of routeRemovers) remove()
  routeRemovers = []
  dynamicRoutesReady = false
}

export function isDynamicRoutesReady(): boolean {
  return dynamicRoutesReady
}

/**
 * Called by the request layer when a 401 cannot be recovered (refresh missing/failed):
 * clear session state, dynamic routes and tabs, then land on /login with the original path.
 */
export function handleSessionExpired(): void {
  const auth = useAuthStore()
  const current = router.currentRoute.value
  auth.clearAuth()
  resetDynamicRoutes()
  useTabsStore().reset()
  if (current.path === '/login') return
  const query: Record<string, string> = { reason: 'expired' }
  if (current.fullPath !== '/' && current.name !== ROOT_NAME) query.redirect = current.fullPath
  void router.replace({ path: '/login', query }).catch(() => undefined)
}

router.beforeEach(async (to) => {
  const auth = useAuthStore()

  if (to.meta.public === true) {
    if (to.path === '/login' && auth.accessToken) {
      return safeRedirect(to.query.redirect) ?? findFirstRoutePath(auth.menus) ?? '/403'
    }
    return true
  }

  // Private route without an access token: try the refresh-token restore path once.
  if (!auth.accessToken) {
    if (auth.refreshToken) {
      try {
        await auth.refresh()
        await auth.loadMe()
        installDynamicRoutes(auth.menus)
        return { path: to.path, query: to.query, hash: to.hash, replace: true }
      } catch {
        auth.clearAuth()
        resetDynamicRoutes()
        useTabsStore().reset()
        return {
          path: '/login',
          query: {
            redirect: to.fullPath === '/' ? undefined : to.fullPath,
            reason: 'expired',
          },
        }
      }
    }
    return {
      path: '/login',
      query: to.fullPath === '/' ? {} : { redirect: to.fullPath },
    }
  }

  // Logged in but routes not built yet (e.g. first navigation after login).
  if (!dynamicRoutesReady) {
    try {
      await auth.loadMe()
    } catch {
      auth.clearAuth()
      resetDynamicRoutes()
      useTabsStore().reset()
      return { path: '/login', query: { redirect: to.fullPath, reason: 'expired' } }
    }
    installDynamicRoutes(auth.menus)
    return { path: to.path, query: to.query, hash: to.hash, replace: true }
  }

  if (to.name === ROOT_NAME || to.path === '/') {
    const first = findFirstRoutePath(auth.menus)
    return first && first !== to.path ? first : { path: '/403' }
  }

  if (to.meta.perms && !auth.hasPerm(to.meta.perms)) {
    return { path: '/403' }
  }

  return true
})

router.afterEach((to) => {
  const title = to.meta.title
  document.title = title ? `${title} · ${t('app.name')}` : t('app.name')
})

router.onError((error) => {
  const message = error instanceof Error ? error.message : String(error)
  if (/dynamically imported module|Importing a module script failed/i.test(message)) {
    void router.push({ path: '/500' }).catch(() => undefined)
  }
})

export default router
