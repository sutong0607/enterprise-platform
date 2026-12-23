# Stage 5 验收报告 · 前端骨架与权限接入

> 验收日期：2026-12-24（Asia/Shanghai）
> 环境：macOS · Node 26.13.0 · pnpm 12.25.1 · Vue 3.5.48 · Vite 8.4.5 · Element Plus 2.14.10 ·
> Pinia 4.1.1 · Vue Router 4.6.5 · Vitest 5.1.2 · Playwright 1.65.0（headless Chromium）
> 后端：Stage 4 的 `admin-api-0.1.0-SNAPSHOT.jar`（未改后端代码），真实 MySQL 26.7.0 + Redis 7，
> Vite `127.0.0.1:5173` 代理 `/api` → `127.0.0.1:8080`。

## 结论

**总体：PASS。** 8 条验收项全部通过；E2E 脚本 23/23 项检查通过（含额外 D 项），布局折叠专项 1 项通过。
**FAIL 最小修复清单：无。**

原始结果：[e2e-results.json](./evidence/stage5/e2e-results.json) ·
[layout-results.json](./evidence/stage5/layout-results.json)

## 验收账号 / 测试数据

通过 Stage 4 管理 API（`POST /system/roles`、`PUT /system/roles/{id}/permissions`、`PUT /system/roles/{id}/menus`、
`POST /system/users`）创建，**未手改数据库**：

| 项 | 值 |
| --- | --- |
| 管理员 | `admin` / 种子密码（SUPER_ADMIN，118 个权限点，8 个顶层菜单） |
| 受限角色 | `S5RT_MY0BT29Y_USERLIST`，`data_scope=4 (SELF)`，3 个权限：`dashboard:overview:view`、`system:user:list`、`system:user:create`；菜单 1001/1002/1007/1008 |
| 受限用户 | `s5rt_my0bt29y`，角色仅上述受限角色 |

`/auth/me`（受限用户，由脚本断言）：`roles=[S5RT_MY0BT29Y_USERLIST]`，`permissions` 恰好 3 个，
`menus` 根为 `[工作台, 系统管理]`，F 节点仅 `新增:system:user:create`。

## 逐项验收

| # | 验收项 | 结果 | 证据（真实后端 + 无头浏览器） |
| --- | --- | --- | --- |
| 1 | 正确账号登录 → 进入工作台 | ✅ 通过 | `/login` 填 `admin` + 图形验证码 → `POST /auth/login` 200 → `/auth/me` → URL `/dashboard`；标题「欢迎回来，超级管理员」；统计卡 权限 118 / 角色 1 / 可见菜单 37（非 F 节点）。截图 [05-admin-dashboard.png](./evidence/stage5/05-admin-dashboard.png) |
| 2 | 换角色登录 → 侧边栏菜单不同（来自 `/auth/me`） | ✅ 通过 | 管理员顶层 8 项（工作台、系统管理、运营中心、审批流程、表单中心、客户关系、报表中心、平台扩展）/ 叶子 30；受限用户顶层 2 项（工作台、系统管理）/ 叶子 2（工作台、用户管理）；同一套代码、同一路由表，仅 `/auth/me` 数据不同。截图 [09-limited-dashboard.png](./evidence/stage5/09-limited-dashboard.png) |
| 3 | 普通用户打开管理页 → 无权限按钮不显示 | ✅ 通过 | 管理员 `/system/user` 渲染 5 个按钮：新增/修改/删除/重置密码/导出；受限用户同一页只渲染「新增」，隐藏集合为 `修改, 删除, 重置密码, 导出`。页面操作按钮由 `/auth/me` 菜单 F 节点 + `v-auth` 生成；`Auth` 组件 + `v-auth` 单测 7 条另有覆盖。截图 [10-limited-user-page.png](./evidence/stage5/10-limited-user-page.png) |
| 4 | F5 刷新 → 仍在当前页、标签页保留（自动 refresh + 重建路由） | ✅ 通过 | 在 `/system/user` 执行 `page.reload()`：URL 仍为 `/system/user`，标题仍为「用户管理」；标签页 `[工作台, 用户管理]` 刷新前后一致（sessionStorage 持久化 + `keep-alive`）；刷新期间 1 次 `/auth/refresh`，refresh token 轮换（哈希指纹变化）。截图 [11-after-f5.png](./evidence/stage5/11-after-f5.png) |
| 5 | Access 过期 → 自动刷新并重试成功（不弹错） | ✅ 通过 | 重启后端并设置 `PLATFORM_SECURITY_JWT_ACCESS_TOKEN_SECONDS=10`；F5 后签发的 Access JWT `ttl=10`。等到过期后 2505ms，由页面内应用模块发起 `meApi()`（不刷新页面）：响应序列 `/auth/me 401 → /auth/refresh 200 → /auth/me 200`；两次 `/auth/me` 的 Authorization 指纹分别为旧 Access、新 Access；URL 仍在 `/system/user`，标签页保留，`.el-message--error` 数量 0。截图 [12-access-expired-auto-refresh.png](./evidence/stage5/12-access-expired-auto-refresh.png) |
| 6 | Refresh 失效 → 跳回登录页 | ✅ 通过 | 删除 Redis 全部 3 个 `auth:refresh:*` 键（`remaining=0`），等 Access 再次过期后由页面发起受保护请求：`/auth/me 401 → /auth/refresh 401` → URL `/login?reason=expired&redirect=/system/user`；登录页出现告警「登录已过期，请重新登录」；sessionStorage 清空（refresh/tabs 均无），localStorage 仅剩 `ep.ui.locale`、`ep.ui.prefs`（无令牌）。截图 [13-refresh-failed-login.png](./evidence/stage5/13-refresh-failed-login.png) |
| 7 | 非法表单 → 前端提示与后端校验一致 | ✅ 通过 | ① 空表单：三条前端提示 `username 不能为空` / `password 不能为空` / `code 不能为空`；② 纯空白三字段：同样被前端判空且 `POST /auth/login` 请求数仍为 0；③ 后端（直连 8080）65 字符 username → 400 `username: username 长度不能超过 64`；④ 后端空表单 → HTTP 400、`{code:400,message:...,traceId}`；⑤ 提交错误验证码 → 后端 400 `验证码错误或已过期`，页面内联原样展示并自动刷新验证码。前端规则与 `AuthDtos.LoginRequest` 一致：username 必填/≤64、password 必填/≤128、code 必填、tenantCode ≤64；前端校验不替代后端（后端 `@Valid` 仍是最终门）。截图 [01-login-page.png](./evidence/stage5/01-login-page.png) |
| 8 | `pnpm test` 全绿；`pnpm lint`/`build` 通过 | ✅ 通过 | Vitest：**6 files / 40 tests passed**（请求层 10、auth store 10、tabs 5、菜单树→路由 8、`v-auth` 3、`<Auth>` 4）；`pnpm lint` 0 warning/0 error；`pnpm format:check` 通过；`pnpm build` 通过（Vue 3.5 + Vite 8）；后端基线 `mvn -B -ntp spotless:check test` **52 tests / 0 failures / 0 errors**（未改后端代码）。 |

> 第 7 项的完整校验消息与网络证据记在 `e2e-results.json` 的 checks `7a`–`7e`；仓内保留登录页截图与结果 JSON。

## 额外 D 项验收（布局 / 主题 / i18n / 错误页）

| 项 | 结果 | 证据 |
| --- | --- | --- |
| 侧边栏多级菜单 + 图标 + 折叠 | ✅ 通过 | 管理员初始宽 232px、44 个图标 svg、7 个 `el-sub-menu`、8 个顶层项；点击折叠后宽 64px、`is-collapsed`、`el-menu--collapse`、菜单图标仍可见（15 个）；再点恢复 232px；展开「系统管理」后「用户管理」可见。截图 [15-sidebar-collapsed.png](./evidence/stage5/15-sidebar-collapsed.png) |
| 多标签页 + 面包屑 + keep-alive | ✅ 通过 | 管理员打开用户管理页后标签 `[工作台, 用户管理]`；点击标签可切回 `/dashboard`；面包屑显示「系统管理 / 用户管理」；`router-view` 使用 `<keep-alive :max="20">`，F5 后标签与当前页保留。 |
| 暗黑模式 | ✅ 通过 | 点击顶栏开关：`html.dark` 置位，再点恢复；状态写入 localStorage `ep.ui.prefs`。截图 [06-admin-dark.png](./evidence/stage5/06-admin-dark.png) |
| 主题色 | ✅ 通过 | 取色面板选 `#7c3aed` 后 `document.documentElement.style --el-color-primary = #7c3aed`（并派生 light-N/dark-2 变量）。 |
| i18n zh-CN/en 骨架 | ✅ 通过 | 切 English 后工作台标题变 `Welcome back, 超级管理员`，切回中文恢复；Element Plus 语言包同步切换，locale 持久化到 `ep.ui.locale`。 |
| 403 / 404 / 500 | ✅ 通过 | `/404` 显示「页面不存在」，`/403` 显示「无访问权限」，`/500` 显示「服务暂时不可用」+重试；未登录访问未知路径被守卫送到 `/login?redirect=/this-page-does-not-exist`。 |
| 控制台健康度 | ✅ 通过 | 23 项检查期间 `pageerror=0`；`console.error=4` 均为自动化故意触发的 400/401 资源网络日志，无未预期错误。 |

## Token 存储与刷新策略（实测）

- `accessToken`：**只在 Pinia auth store 内存**；`sessionStorage` 中无任何 access 相关 key，`localStorage` 无令牌；
  刷新页面（F5）后内存清空，由 `refreshToken` 恢复。
- `refreshToken`：只存 `sessionStorage['ep.auth.refreshToken']`；登录/刷新成功写入新值，登出或刷新失败后删除。
- 标签页：`sessionStorage['ep.ui.tabs']`（仅 path/title，用于 F5 保留标签）；主题色/暗黑/locale 在 `localStorage` `ep.ui.*`。
- 401 单飞：所有并发 401 共用同一 `refreshInFlight` Promise；刷新成功后用新 Access 重试原请求**一次**；重试仍 401 或
  refresh 失败 → `handleSessionExpired()` 清空 store、动态路由、标签页并 `router.replace('/login?reason=expired&redirect=...')`。
- 刷新成功不弹错；登录接口/刷新接口标记 `skipAuthRefresh`，其 401 不触发递归刷新；`silent` 可关闭全局 toast 由页面内联展示。
- 登录请求体字段沿用后端 `AuthDtos.LoginRequest`：`username/password/uuid/code[/tenantCode]`；`tenantCode` 默认 `default`，
  可折叠，留空/空白时前端省略该字段由后端默认租户兜底。

## 动态路由映射规则（`src/router/menuRoutes.ts`）

1. 从 `/auth/me` 的 `menus` 树出发；`M`（目录）不单独建路由，只作为路径/面包屑前缀递归；`C`（页面）为每个节点生成一条
   Root/Layout 的子路由；`F`（按钮）**永不生成路由**，收集为所属页面 `meta.buttons`（`{title, perms}`）。
2. 路由 path 由 `joinRoutePath(parentPath, node.routePath)` 归一化（支持相对子路径，重复 `/` 合并）；路由名 `Menu_{id}`。
3. `meta.perms = node.perms || node.permissionCode`（兼容旧字段）；`meta.title/icon/menuId/breadcrumb/componentPath` 均来自菜单节点。
   守卫在进入页面前再次校验 `to.meta.perms`，无权限 → `/403`。
4. `componentPath`（如 `system/user/index`）→ `import.meta.glob('../views/**/*.vue')` 懒加载映射：
   `../views/{componentPath}.vue` → `defineAsyncComponent`。未命中的路径回退到 `RoutePlaceholder`（Stage 5 通用占位页，
   操作按钮由 `meta.buttons` + `v-auth` 渲染）；`login/error/placeholder` 不进入 glob。
5. 守卫流程：公开白名单 `/login /403 /404 /500`；未登录有 refresh → 单飞 `refresh()` → `loadMe()` → 安装动态路由；
   已登录但路由未建 → `loadMe()` → `installDynamicRoutes` → 重解析当前地址；`/` → 菜单中首个 C 页（`findFirstRoutePath`）；
   未知地址（已登录）→ NotFound；未登录未知地址 → `/login?redirect=...`；`safeRedirect` 仅允许站内绝对路径，拒绝 `//` 与 `/login*`。
6. 退出/失效：`resetDynamicRoutes()` 逐个移除 `addRoute` 返回的 remover，重置 `dynamicRoutesReady`；tabs reset；
   每次登录后重建（菜单与权限以当次 `/auth/me` 为准，不缓存、不硬编码）。
7. 文件位置：`src/router/{index,menuRoutes,viewLoader}.ts`；`DefaultLayout` 是唯一 Layout，`Root` 静态路由下挂所有动态子路由，
   `NotFound` 为独立顶层兜底（不在 Layout 内）。

## 前端目录与职责（Stage 5）

```text
frontend/src/
├── api/        http.ts（axios 单例、拦截器、Result 解包、401 单飞、ApiError）、auth.ts（/auth/*）、health.ts
├── stores/     auth.ts（内存 Access、sessionStorage Refresh、login/refresh/loadMe/logout/hasPerm）、
│               tabs.ts（sessionStorage 标签页）、app.ts（暗黑/主题色/折叠偏好）、health.ts
├── router/     index.ts（静态路由、守卫、动态安装/重置、会话失效处理）、menuRoutes.ts（纯函数树→路由）、viewLoader.ts
├── layouts/    DefaultLayout.vue + components/{AppHeader,AppSidebar,AppTabs,SidebarMenuItem,menuIcons}
├── views/      login/index.vue、dashboard/index.vue、placeholder/index.vue、error/{ErrorShell,Forbidden,NotFound,ServerError}
├── components/ Auth.vue（按钮级权限组件）
├── directives/ auth.ts（v-auth 指令）
├── i18n/       index.ts + zh-CN.ts + en.ts（轻量框架）
├── types/      api.ts（ApiResult/PageResult）、auth.ts（AuthDtos 镜像，Long=string）
├── utils/      storage.ts、notify.ts、redirect.ts、theme.ts
├── test/       setup.ts（jsdom 补丁）
└── **/__tests__/*.spec.ts（6 个文件 40 条）
```

新增依赖：`@element-plus/icons-vue`（菜单图标）、dev：`vitest`、`@vue/test-utils`、`jsdom`、`axios-mock-adapter`。
`package.json` 新增 `test` / `test:watch`；`vitest.config.ts`。

## 测试与门禁（命令）

```bash
cd frontend
pnpm test                 # 6 files / 40 tests passed
pnpm lint                 # 0 warnings 0 errors（--max-warnings=0）
pnpm format:check
pnpm build                # vue-tsc -b && vite build 通过
cd ../backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
mvn -B -ntp spotless:check test   # 52 tests / 0 failures / 0 errors（Stage 4 基线不变）
git diff --check
```

Vitest 用例分布：`http.spec.ts` 10（Result 解包、后端 message、silent、401 刷新重试、并发单飞、刷新失败、重试上限、
skipAuthRefresh、网络错误、超时）；`auth.spec.ts` 10（登录、tenantCode 省略、F5 恢复、刷新失败清态、refresh 单飞、
无 token 拒绝、logout 容错、loadMe 失败清态、hasPerm、loadMe）；`tabs.spec.ts` 5（持久化/恢复/关闭/prune/reset）；
`menuRoutes.spec.ts` 8（F 不建路由、权限回退、懒加载+兜底、面包屑/buttons、首页查找、路径归一、safeRedirect）；
`directives/auth.spec.ts` 3（显示/隐藏/any-of/空值/更新重算）；`components/Auth.spec.ts` 4。

## 本地验收残留（不影响代码 / 未手改 schema）

- MySQL：新增 `S5RT_MY0BT29Y_USERLIST` 角色 1 行、`s5rt_my0bt29y` 用户 1 行；`sys_login_log` 中 S5RT 用户 2 条、
  本轮 admin 登录日志 3 条（含错误验证码失败记录）；无 DDL、无 Flyway 变更（V1–V5 未改；启动日志
  `Successfully validated 5 migrations` / `Current version ...: 5`）。
- Redis：验收创建的 `auth:refresh:*` / `auth:perm:*` 已清理（Refresh 失效用例删除了全部 3 个 refresh 键；标签页/主题为浏览器本地存储）。
- 后端 8080 与 Vite 5173 在验收结束后已停止。

## 说明

- Stage 5 仅改前端 + 文档；`git diff --stat main..stage-5` 不含 `backend/**` 业务代码。
- 管理列表的 `@DataScope` 边界**未变**：`/system/users` 等仍只有 `@PreAuthorize` + tenant 归属校验；Stage 5 的占位页不调用
  管理列表 API，也不假定 demo 数据范围行为。Stage 6 接入真实页面/组件时再按 `docs/permission-matrix.md` 权限点与真实列表契约实现。
- E2E 驱动脚本在 `/tmp/s5-e2e.cjs`（临时验收用，未提交）；本报告与 `evidence/stage5/*.png|json` 为留存证据。
