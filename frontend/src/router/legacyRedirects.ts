import type { RouteRecordRaw } from 'vue-router'

/**
 * Stage 15-1: bookmarks to the five retired RoutePlaceholder menus must not hit the 404 view.
 *
 * `visible=0` + removed role grants hide the menus from /auth/me, so their old dynamic routes no
 * longer exist. These static routes are installed once and are never removed by
 * resetDynamicRoutes().
 *
 * - /extend/openplatform -> /open/app      (live replacement: 1151 application management)
 * - /extend/knowledge    -> /kb/doc        (live replacement: 1161 knowledge base)
 * - /extend/search        -> /dashboard     (search lives in the header GlobalSearch dialog)
 *
 * Stage 15-2 adds the real /system/tenant and /system/permission pages again, so those two
 * earlier fallback redirects are removed here.
 */
export const legacyRedirects: RouteRecordRaw[] = [
  { path: '/extend/openplatform', redirect: '/open/app' },
  { path: '/extend/knowledge', redirect: '/kb/doc' },
  { path: '/extend/search', redirect: '/dashboard' },
]
