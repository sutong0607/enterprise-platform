# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-24（Asia/Shanghai）
> 当前阶段：Stage 5 · 前端骨架与权限接入 ✅；下一步：Stage 6 · 后台管理页面与通用组件

## 阶段进度表（唯一事实来源：[docs/STAGES.md](./docs/STAGES.md)）

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 约束初始化 + 仓库骨架 | ✅ |
| Stage 1 | 数据库与 Flyway | ✅ |
| Stage 2 | 公共基础设施 | ✅ |
| Stage 3 | 认证授权 | ✅ |
| Stage 4 | RBAC/组织/菜单/数据权限 | ✅ |
| Stage 5 | 前端骨架与权限接入 | ✅ |
| Stage 6 | 后台管理页面与通用组件 | ⬜ |
| Stage 7 | 审计/文件/消息 | ⬜ |
| Stage 8 | 审批流引擎 | ⬜ |
| Stage 9 | 表单引擎 | ⬜ |
| Stage 10 | CRM 业务模块 | ⬜ |
| Stage 11 | 报表与数据看板 | ⬜ |
| Stage 12 | 搜索/开放平台/计费 | ⬜ |
| Stage 13 | 测试/CI/CD/可观测/部署 | ⬜ |
| Stage 14 | 性能与安全加固 | ⬜ |

## 技术栈（唯一口径见 AGENTS.md）

- 前端：Vue 3.5 + TS + Vite + Pinia + Vue Router 4 + Element Plus + TanStack Query(Vue) + VueUse + axios + ECharts
- 后端：JDK 21 + Spring Boot 4.0.11 + Spring Security 7.0.10 + MyBatis-Plus 3.5.17 + MySQL 8.4 LTS（本机验收为 26.7.0）+ Redis 7 + Flyway + springdoc-openapi 3.0.3 + JJWT 0.13.0
- 已接入：Web MVC、Actuator、springdoc、MyBatis-Plus、Flyway、Validation、AspectJ、Jackson 3、Spring Security 7、Spring Data Redis（Lettuce 6.8.2）、JJWT 0.13.0；MapStruct、Lombok 仍未接入，技术栈不替换。
- Stage 4 的 RBAC/组织/菜单/数据范围实现放在 `module-iam` 的 `iam.rbac.*`、`iam.datascope.*` 包（复用认证域与显式租户查询）；没有改其余业务模块（`module-org/permission` 等仍为空壳）。
- Stage 5 前端接入：Vue 3.5 + Pinia + Vue Router 4 + Element Plus 2.14；新增依赖 `@element-plus/icons-vue`（菜单图标）与 devDeps `vitest` / `@vue/test-utils` / `jsdom` / `axios-mock-adapter`。TanStack Query / VueUse / ECharts 仍留后续阶段。

## 下一步：Stage 6 · 后台管理页面与通用组件

Stage 6 目标：管理后台可用（SearchForm / ProTable / 编辑弹窗 / 字典选择 / 上传 / 权限选择树；用户/部门/角色/菜单/字典/参数/审计/登录日志页；分页接后端；二次确认；加载/空/错状态）。详见 `docs/STAGES.md` Stage 6。准备项：

1. 从干净的 `main` 新建 `stage-6`；先读 HANDOFF、STAGES Stage 6、`docs/permission-matrix.md`。Stage 5 已有 request 层（Result 解包/401 单飞）、auth store、动态路由、Layout、v-auth/Auth、Vitest；不要重写或绕过这些层。
2. 视图接入点：`frontend/src/router/viewLoader.ts` 用 `import.meta.glob('../views/**/*.vue')` 把 `/auth/me` 的 `componentPath`（如 `system/user/index`）映射到 `src/views/system/user/index.vue`；把当前 `RoutePlaceholder`（所有未建页面的兜底）逐步替换为真实页面即可自动获得动态路由，**无需在前端登记菜单/权限**。路由名 `Menu_{menuId}`、`meta.perms`/`buttons` 都来自后端。
3. 现有后端 API 只有 `/auth/*`、`/system/{users,roles,depts,menus,permissions}` 与 `/test/**`。用户/角色/菜单列表目前返回 **List（无分页）**；字典、参数、审计、登录日志的正式查询接口**尚未存在**（只有种子表 / Stage 2 `/test/crud/configs`）。Stage 6 若要这些页面，需先列清单决定补哪些后端只读接口（保持 52 测试基线），或明确延后；不要假设接口存在。
4. 管理接口按 `docs/permission-matrix.md` 的 `system:*` 码；后端 `@PreAuthorize` 才是权威。前端按钮用 `/auth/me` 的 permissions + menus F 节点（`v-auth` / `<Auth>`），不硬编码。后端 Long 在 JSON 中是字符串；`PageResult` 形状是 `{list,total,page,size}`（不是 `records/pageSize`）。
5. `@DataScope` 仍只接 `crm_customer` demo 的 `/test/data-scope/customers`；`/system/users` 等管理列表没有数据范围过滤，只有 `@PreAuthorize` + tenant 校验。Stage 6 如需部门主管只看本部门，要在查询服务接 `@DataScope` + `DataScopeCriteria`（改后端需单列任务并补测试）。
6. 不变量：Access 仅 Pinia 内存；Refresh 仅 `sessionStorage['ep.auth.refreshToken']`；登录请求体字段是 `uuid/code`（不是 `captchaUuid/captchaCode`）；`tenantCode` 默认 `default` 可省略。`src/router/index.ts` 的公开白名单为 `/login /403 /404 /500`；动态路由安装/重置与 F5 恢复流程已实测。
7. 测试基线：后端 **52 tests** 全绿；前端 **40 tests / 6 files** + `pnpm lint` / `format:check` / `build`；`.github/workflows/frontend.yml` 已新增 `pnpm --filter @enterprise-platform/frontend test`。Stage 6 不要减少基线；新增 DOM/表单相关逻辑建议先补 Vitest。
8. PASS 后更新 HANDOFF（含 Stage 6 验收证据），commit → `--no-ff` 合并 `main` → tag `stage-6-done`。

## Stage 5 交付记录

### 结论

- 功能：axios 请求层（Result 解包 / 后端 message 统一提示 / 网络与超时错误 / 401 单飞 Refresh 后重试一次 / 刷新失败清态跳登录）、Pinia auth store（Access 仅内存、Refresh 仅 sessionStorage）、路由守卫与动态路由、`v-auth` + `<Auth>`、登录页（tenantCode 默认 default 可折叠）、Layout（多级折叠菜单/顶栏/用户与退出/主题/暗黑/面包屑/多标签 keep-alive）、工作台占位、403/404/500、暗黑模式/主题色、轻量 i18n zh-CN/en、通用 `RoutePlaceholder`、Vitest 40 条。
- **验收：PASS（1–8 全部通过）；FAIL 最小修复清单：无。** 真实后端（MySQL+Redis）+ 无头浏览器 E2E **23/23 checks**，布局折叠专项通过；完整报告见 [`docs/stage5-acceptance.md`](./docs/stage5-acceptance.md)，原始结果与截图见 `docs/evidence/stage5/`。
- 门禁：`cd frontend && pnpm test` → **6 files / 40 tests passed**；`pnpm lint` → 0 warning/error；`pnpm format:check` → 通过；`pnpm build` → 通过；后端 `mvn -B -ntp spotless:check test` → **52 tests / 0 failures / 0 errors，BUILD SUCCESS**（未改后端代码）。

### 前端目录与职责（Stage 5）

```text
frontend/src/
├── api/http.ts          # axios 单例 baseURL=/api；Result 解包；错误归一 ApiError；401 单飞 refresh；重试一次
├── api/auth.ts          # /auth/captcha|login|refresh|logout|me（含 skipAuth/skipAuthRefresh/silent 开关）
├── api/health.ts        # Stage 0 遗留，工作台健康探测（直接 actuator 未包 Result）
├── stores/auth.ts       # accessToken/refreshToken/user/roles/permissions/menus；login/refresh/loadMe/logout/clearAuth；hasPerm
├── stores/tabs.ts       # 多标签 [path,title]；sessionStorage 持久化/关闭/prune/reset
├── stores/app.ts        # 暗黑/主题色/侧边栏折叠（localStorage ep.ui.prefs）
├── stores/health.ts     # Stage 0 遗留
├── router/index.ts      # 静态白名单路由、Root(Layout)、404 catch-all、守卫、动态安装/重置、会话失效处理
├── router/menuRoutes.ts # 纯函数 menusToRoutes / findFirstRoutePath / joinRoutePath
├── router/viewLoader.ts # import.meta.glob 懒加载 + RoutePlaceholder 兜底
├── layouts/DefaultLayout.vue + layouts/components/{AppSidebar,AppHeader,AppTabs,SidebarMenuItem,menuIcons}.ts
├── views/{login,dashboard,placeholder,error}/…  # LoginView / DashboardView / RoutePlaceholder / 403-404-500
├── components/Auth.vue  # 按钮级权限组件
├── directives/auth.ts   # v-auth（单码或 any-of 数组；display:none + data-auth-hidden）
├── i18n/                # index.ts + zh-CN.ts + en.ts
├── types/{api,auth}.ts  # Result/PageResult；AuthDtos 镜像（Long=string）
├── utils/{storage,notify,redirect,theme}.ts
└── **/__tests__/*.spec.ts + test/setup.ts（6 files / 40 tests）
```

### 请求层与 Token 策略（实测）

- `baseURL=/api`；请求拦截器只从 Pinia adapter 取 Access 注入 `Authorization: Bearer …`；`api/http.ts` 不 import store/router（`setAuthAdapter` 由 `main.ts` 注入），避免循环依赖，便于单测。
- 成功响应统一解包 `Result{code,message,data,traceId}`：`code===0` 返回 `data`；非 0 抛 `ApiError(message=后端 message, code, httpStatus, traceId)` 并统一 `ElMessage` 提示（`silent` 可让登录页内联展示）。HTTP 错误优先用后端 `Result.message`；无响应→网络异常/超时文案；`ErrorCode=1000` 等业务码不按 HTTP status 假设。
- **401**：`config._retry` 防重试循环；并发 401 共享唯一 `refreshInFlight`；若在途期间别的请求已把 token 换新则直接重试；刷新成功后重试原请求**一次**；刷新失败 / 重试仍 401 → 适配器 `onAuthFailure` → 清 auth + 移除动态路由 + 清标签 + `router.replace('/login?reason=expired&redirect=原路径')`。401 刷新成功不弹错。
- **Access 仅内存（Pinia）**，`Authorization` 不落任何 Web Storage；**Refresh 仅 sessionStorage `ep.auth.refreshToken`**（禁止 localStorage）；`localStorage` 只有 `ep.ui.prefs`/`ep.ui.locale` 等 UI 偏好；tabs 存 `sessionStorage['ep.ui.tabs']`（仅 path/title）。
- 登录 `POST /auth/login` body `{username,password,uuid,code,tenantCode?}`（captchaUuid/captchaCode 是 action 参数，映射为 uuid/code）；省略/空白 tenantCode 不发送；登录成功 → 存 tokens → `loadMe()` → 路由守卫装载动态路由。
- `logout()` best-effort 调 `/auth/logout`（Bearer + refreshToken）后**总是**清本地；顶栏退出另清动态路由与 tabs 并回 `/login`。
- 刷新流程：`refresh()` 单飞、用旧 refresh 调 `/auth/refresh`、响应（access+refresh+user+permissions）覆盖 state 并写 sessionStorage；失败清空 state。F5：sessionStorage 有 refresh → 守卫 `refresh()` → `loadMe()` → `installDynamicRoutes()` → 重解析当前 URL。

### 动态路由映射规则（`router/menuRoutes.ts`）

- `/auth/me` `menus` 树：`M`（目录）不生成页面路由，只作父路径/面包屑；`C` 每个节点一条 `Root`(Layout) 的子路由；`F` 永不生成路由，归入所属 C 的 `meta.buttons=[{title,perms}]`（递归收集）。无 `routePath` 的 C 跳过。
- `joinRoutePath(parentPath, node.routePath)` 归一化：绝对/相对子路径均支持、重复 `/` 合并、去尾 `/`；路由名 `Menu_{id}`，path 为去掉前导 `/` 的相对路径用于 `router.addRoute('Root', …)`。
- `meta.perms = node.perms || node.permissionCode`（旧字段兼容）；`meta.title/icon/menuId/breadcrumb/componentPath/keepAlive` 来自节点；守卫再校验 `to.meta.perms` 无权限 → `/403`。
- `componentPath` → `import.meta.glob('../views/**/*.vue')`：`../views/{componentPath}.vue` 命中则 `defineAsyncComponent` 懒加载；未命中 → `RoutePlaceholder`（用 `meta.buttons` + `v-auth` 显示该页按钮，并用 `<Auth>` 显示已授权限）；`login/error/placeholder` 被 glob 排除，避免重复打包。
- 守卫顺序：公开白名单 `/login /403 /404 /500`；未登录有 refresh → 恢复；未登录无 refresh → `/login?redirect=…`；已登录但动态路由未装 → loadMe + install + 重解析；`/`(Root) → `findFirstRoutePath`；未知路径（已登录）→ 404；`safeRedirect` 仅接受站内绝对路径（拒绝 `//`、`/login*`）。
- 重置：`resetDynamicRoutes()` 调用每次 `addRoute` 返回的 remover 并清 `dynamicRoutesReady`；每次登录/刷新恢复按最新 `/auth/me` 重建，无菜单/权限硬编码、无前端缓存菜单。`RoutePlaceholder` 会在 Stage 6 逐个被 `views/{componentPath}.vue` 真实页面替换。

### 布局 / 页面 / 主题 / i18n

- `DefaultLayout`: 左侧 `AppSidebar`（el-menu router，递归 `SidebarMenuItem`，M 折叠子菜单，Element Plus 图标按 `menu.icon` 名解析，`visible=0`/F 不进侧栏；折叠 232→64px），顶部 `AppHeader`（折叠按钮、面包屑 `meta.breadcrumb`、用户下拉/退出、暗黑开关、主题色取色、语言下拉），`AppTabs`（标签点击/关闭，至少保留一个，关闭当前跳邻居），内容区 `<router-view>` + `<keep-alive :max="20">`。
- 标签页状态 `sessionStorage['ep.ui.tabs']`；F5 后 store 恢复并 `prune` 掉路由不存在的 tab；当前路由重访时自动补 tab。
- 登录页 `/login`：brand 面板 + 表单；tenantCode 默认值 `default`、可折叠输入；`el-form` 规则与后端 Bean Validation 对齐（username 必填/≤64，password 必填/≤128，code 必填，tenantCode ≤64，纯空白判空）；验证码 `GET /auth/captcha` 点击刷新（base64 canvas，不缓存）；登录失败内联展示后端 message 并刷新验证码；成功后回 `redirect` 或菜单首页。
- 工作台 `dashboard/index`：欢迎语、权限点/角色/可见菜单统计、当前会话信息、后端 health 状态卡（复用 Stage0 health store）；无业务 API 调用，不假定管理列表 dataScope。
- 403/404/500 使用 `ErrorShell`（返回首页；500 可刷新）；`NotFound` catch-all 在 Layout 外。暗黑：`html.dark` + Element Plus dark css vars + `applyTheme()` 在 App.vue watchEffect；主题色 `--el-color-primary` + 派生 light-N/dark-2；`localStorage ep.ui.prefs`。i18n：自写轻量 `t()` + `zh-CN/en` 字典 + Element Plus locale 联动，`ep.ui.locale`。
- `v-auth` 指令（mounted/updated；单码或数组 any-of；无权限 `display:none` + `data-auth-hidden`）与 `<Auth :perm>` 组件（默认 slot / no-perm slot）；在 `main.ts` 全局注册 `app.directive('auth', …)`。

### 测试与验收证据

- 新增 Vitest **40**：`api/__tests__/http.spec.ts` 10（Result 解包、后端 message/silent、401 刷新重试、并发单飞、刷新失败、重试上限、skipAuthRefresh、网络错误、超时）；`stores/__tests__/auth.spec.ts` 10（登录/tenantCode 省略/F5 恢复/刷新失败清态/refresh 单飞/无 token 拒绝/logout 容错/loadMe 失败清态/hasPerm/loadMe）；`tabs.spec.ts` 5；`router/__tests__/menuRoutes.spec.ts` 8；`directives/__tests__/auth.spec.ts` 3；`components/__tests__/Auth.spec.ts` 4。
- 真实 E2E（Playwright 1.65 headless Chromium，临时脚本未提交）23/23 PASS：
  1. admin 登录 → `/dashboard`；权限 118 / 角色 1 / 可见菜单 37；`localStorage` 无令牌、`sessionStorage` 仅 refresh+tabs；Access 在内存。
  2. 受限角色登录 → 顶层菜单 8→2、叶子 30→2，菜单与权限来自 `/auth/me`（3 权限）。
  3. `/system/user`：admin 5 按钮；受限用户只有「新增」（隐藏：修改/删除/重置密码/导出）；`v-auth`/`Auth` 单测 7 条另证。
  4. F5 → 仍在 `/system/user`、标题「用户管理」、标签 `[工作台, 用户管理]` 保留、refresh 轮换。
  5. 短 TTL 后端（env `PLATFORM_SECURITY_JWT_ACCESS_TOKEN_SECONDS=10`）Access 过期 2505ms 后，在页面内发起受保护请求：`/auth/me 401 → /auth/refresh 200 → /auth/me 200`；两次 Authorization 指纹不同；无 error toast；URL/标签未变。
  6. 删除 Redis 3 个 `auth:refresh:*` 后再过期：`/auth/me 401 → /auth/refresh 401` → `/login?reason=expired&redirect=/system/user`，告警「登录已过期，请重新登录」，sessionStorage/tabs 清空，localStorage 无令牌。
  7. 空表单/纯空白被前端拦截且不发请求；后端直连 65 字符 username → 400 `username: username 长度不能超过 64`，空表单 → 标准 Result 400 + traceId；错误验证码 → 400 `验证码错误或已过期` 页面内联展示并刷新验证码。
  8. 前端 40 tests / lint / format:check / build；后端 52 tests 全绿（见上）。
- 额外：暗黑开/关；主题色 `#7c3aed` 写入 `--el-color-primary`；i18n 切 English 后 `Welcome back, 超级管理员` 再切回中文；403/404/500 页面文本与未登录未知路径 `redirect` 守卫；控制台 4 条均为故意触发的 400/401 网络日志，无 pageerror；侧边栏折叠 232→64px（`el-menu--collapse`）、44 图标/7 子菜单，展开后用户管理可见。
- 截图/原始 JSON：`docs/evidence/stage5/`（登录页、admin 工作台、暗黑、受限工作台/管理页、F5 后、Access 刷新后、Refresh 失效登录页、折叠侧栏 + `e2e-results.json`、`layout-results.json`）。

### 关键文件（Stage 5）

- 请求层/API：`frontend/src/api/{http,auth}.ts`；stores：`frontend/src/stores/{auth,tabs,app}.ts`；路由：`frontend/src/router/{index,menuRoutes,viewLoader}.ts`
- 布局/页面：`frontend/src/layouts/DefaultLayout.vue` + `layouts/components/*`；`views/{login,dashboard,placeholder,error}/…`；`components/Auth.vue`；`directives/auth.ts`
- 配置/测试：`frontend/vitest.config.ts`、`frontend/src/test/setup.ts`、`frontend/src/**/__tests__/*.spec.ts`、`frontend/package.json`、`pnpm-lock.yaml`；`.github/workflows/frontend.yml` 加 `pnpm test`
- 文档：`docs/stage5-acceptance.md`、`docs/evidence/stage5/*`

### 本地验收残留（仅 data / 未手改 schema；后端与 Vite 已停）

- MySQL 新增：`S5RT_MY0BT29Y_USERLIST` 角色 1 行（`data_scope=4`，权限 3，菜单 1001/1002/1007/1008）、`s5rt_my0bt29y` 用户 1 行；`sys_login_log` 增加 S5RT 用户 2 条与 admin 3 条（含一条错误验证码失败记录）。未新增/修改表，V1–V5 未改（启动日志 Flyway `Successfully validated 5 migrations`、`Current version ...: 5`）。
- Redis：`auth:refresh:*` / `auth:perm:*` 验收键已清理；admin 无锁定键。Vite 5173 / 后端 8080 验收后停止。
- 本地仍保留 Stage 4 的 `S4RT-*` 残留；与 Stage 5 无关。

## Stage 4 交付记录

### 结论

- 功能：RBAC/组织/菜单 CRUD、租户感知登录、动态菜单双过滤、`@DataScope` 五种数据范围、demo 接口、缓存失效、越权/跨租户测试全套。
- **验收：PASS（1–8 全部通过）；最小修复清单：无。** 详情见下方表格。

### 数据库：Flyway V5（不手改库）

- 新增 `backend/admin-api/src/main/resources/db/migration/V5__rbac_data_scope.sql`，已在 MySQL 成功应用（`flyway_schema_history`
  version 5 success=1；日志 `Successfully applied 1 migration ... now at version v5`）。
  1. 新表 `sys_role_dept(id, tenant_id, role_id, dept_id, 审计列, deleted, version)`，唯一 `(tenant_id, role_id, dept_id)`；
  2. `crm_customer` 增加 `dept_id BIGINT NOT NULL DEFAULT 0` 与 `idx_customer_dept (tenant_id, dept_id, status)`（为 dataScope demo 提供部门列）；
  3. **校正 `sys_role.data_scope` 契约映射为 1 ALL / 2 DEPT / 3 DEPT_AND_CHILDREN / 4 SELF / 5 CUSTOM**
     （V1 DDL 旧注释与 V4 字典旧标签曾将 2/3 对调；V5 同时修正 `sys_dict_data` 的 data_scope=2/3 标签与排序）。
- V1–V4 未修改（保持 Flyway checksum 稳定）；没有手改本地 schema。原有 28 张表与种子保留。
- 多租户登录依赖的唯一约束 `uk_user_tenant_username (tenant_id, username)` 在 V1 已存在，本阶段没有重复添加。

### 多租户登录（Stage 3 遗留已解决）

- `POST /auth/login` 请求新增**可选** `tenantCode`（`String`，<=64）；缺省/空白时使用配置
  `platform.security.default-tenant-code=default`（application.yml）。旧请求体（username/password/uuid/code）仍兼容。
- 先以 `tenant_code` 查 `sys_tenant`：要求 `status=1`、`deleted=0`、`expire_at IS NULL OR expire_at > CURRENT_TIMESTAMP`；
  不存在/停用/过期统一返回 HTTP 400 / code 400 / `租户不存在或已停用`（`ErrorCode.PARAM_ERROR`）。
- 随后按 **`(tenant_id, username)`** 查 `sys_user`（`IamAuthMapper.findUserForLogin`），不再全局按 username 取第一条。
  `AuthUserRow.tenantId` 进入 Access JWT claims 与 `CurrentUser`（`UserPrincipal` 本来就有 tenantId）；同名跨租户由 tenantCode 区分。
- 失败计数/锁定 Redis key 改为租户维度：`auth:login:fail:{tenantId}:{normalizedUsername}`、
  `auth:login:lock:{tenantId}:{normalizedUsername}`；不同租户同名用户互不影响。
- 登录日志缺失租户时也记录已解析的 tenantId（未知用户记 0）；登录成功/失败文案与旧契约一致（错密/未知用户均为 `用户名或密码错误`）。
- H2 测试覆盖：同 username `admin` 同时存在于默认租户与 `s4-tenant`，无 tenantCode 命中 1/1，`tenantCode=s4-tenant` 命中 9002/9001，
  非法 tenantCode → 标准 400。
- `JwtAuthenticationFilter` 每次请求多查一次 `findUserById(tenantId,userId)`：用户不存在或 `status!=1` 时不再认证
  （禁用/删除后旧 Access Token 也拒绝，不必等 JWT 过期）。

### 组织 / 账号 / 角色 / 菜单 / 权限管理接口

前置：管理接口全部在 `module-iam`；方法级 `@PreAuthorize` 使用**种子 `system:*` 权限码**（任务中的 `sys:user:*` 为前缀简称）。
除登录/验证码/刷新/health/docs（及 dev/test 的 `/test/**`）外，其余请求默认需要 Bearer Access Token；401/403 走 Stage 3 标准 Result。
所有按 id 的查询/修改/删除在 service 内显式 `tenant_id` 过滤（BaseMapper 租户插件再叠加）；跨租户 id → 404 `...不存在或无权访问`。

| 资源 | 方法/路径（均 `Result` 包装） | 权限点（@PreAuthorize） |
| --- | --- | --- |
| 部门 | `GET /system/depts`（树，含 path/parentId/children）；`POST /system/depts`；`PUT /system/depts/{id}`；`DELETE /system/depts/{id}` | `system:dept:list/create/update/delete` |
| 用户 | `GET /system/users`；`GET /system/users/{id}`；`POST /system/users`；`PUT /system/users/{id}`；`DELETE /system/users/{id}`；`POST /system/users/{id}/reset-password`；`PUT /system/users/{id}/status` | list；list；create；update；delete；reset；update |
| 角色 | `GET /system/roles`；`GET /system/roles/{id}`（RoleDetail 含 menuIds/permissionIds/deptIds）；`POST /system/roles`；`PUT /system/roles/{id}`；`DELETE /system/roles/{id}`；`PUT /system/roles/{id}/assign`、`/menus`、`/permissions`、`/depts` | list；list；create；update；delete；assign |
| 菜单 | `GET /system/menus`（M/C/F 树）；`POST /system/menus`；`PUT /system/menus/{id}`；`DELETE /system/menus/{id}` | `system:menu:list/create/update/delete` |
| 权限点 | `GET /system/permissions`（可选 `?module=system`） | `system:permission:list` |

关键行为：

- **部门树/物化 path**：根 `path=/id/`，子 `path=父 path + id + "/"`；移动部门时先拒绝移动到自身/子树（400），再递归刷新所有后代 path；
  删除前拒绝“存在子部门”或“部门下存在用户”（HTTP 400 / `ErrorCode.BUSINESS_ERROR` code 1000）。`leader_id/sort_no/phone/email/status` 可改。
- **用户**：创建/重置密码使用 `PasswordEncoder`（BCrypt，入库 `$2a$` 哈希；响应永不含 password/哈希）；可带 `deptId`、`roleIds`、状态、
  昵称、realName、mobile、email、gender、avatar、remark；`PUT` 的 `roleIds` 省略=保持，空列表=清空绑定；`PUT /status` 启禁用
  （不能禁用自己）；`DELETE` 不能删除自己/内置 `admin`（清 user_role + 失效缓存）；`POST reset-password`。
- **角色**：`data_scope` 对应 1–5；POST 缺省 `dataScope` → `4`（SELF，最小）；非法值 400；角色编码同租户唯一；`SUPER_ADMIN` 不可删除；
  更新/删除/分配均进行缓存失效；`assign` 可只传 menuIds / permissionIds / deptIds 中的任意非空列表（null=不变，空列表=清空）。
- **菜单**：支持 M/C/F，`parentId/menuName/menuType/routePath/componentPath/redirect/icon/permissionCode|perms/sortNo/visible/status`；
  父级循环校验；删除前拒绝有子菜单；删除时移除 `sys_role_menu` 关联；`perms` 与 `permissionCode` 都接受（优先 permissionCode），响应两者都返回。
- **关系表替换**：`sys_user_role / sys_role_menu / sys_role_permission / sys_role_dept` 使用 `RbacRelationMapper` 显式 tenant 的
  **硬删除后重插**（`@InterceptorIgnore(tenantLine="true")`），避免 Stage 1 唯一键不含 `deleted` 导致“软删旧关系后无法复用”的冲突。

### 数据权限 `@DataScope`（核心）

**实现选择（2）Mapper 层 Wrapper 注入**（不是全局 SQL 重写拦截器）：

- 定义 `@DataScope`（方法注解）+ `DataScopeType`（ALL/DEPT/DEPT_AND_CHILDREN/SELF/CUSTOM）+ `DataScopeContext`（ThreadLocal）+
  `DataScopeResolver` + `DataScopeAspect`（AOP，解析当前用户有效范围后放入 context，finally 恢复）+ `DataScopeCriteria`（用
  MyBatis-Plus `QueryWrapper` 注入 `dept_id =` / `dept_id IN` / `created_by =` / `1=0` 条件）。
- 选择理由：不写全局 SQL 改写器，显式、可单元测试，避免 JSqlParser 对 alias/join/子查询的歧义；租户条件仍由
  `TenantLineInnerInterceptor` 独立追加，两者叠加无冲突。**`@DataScope` 当前只标注在 demo 服务的 `list()`、`get(id)`、`update(id)`**。
- 规则（以本阶段契约 2/3 顺序为准）：
  - 无启用角色/无有效值 → SELF（最小）；多角色取最宽 `ALL > DEPT_AND_CHILDREN > CUSTOM > DEPT > SELF`。
  - ALL：不追加条件。
  - DEPT：`dept_id = 当前 sys_user.dept_id`。
  - DEPT_AND_CHILDREN：`dept_id IN (SELECT id FROM sys_dept WHERE tenant_id=当前 AND (id=当前部门 OR path LIKE '{当前部门path}%'))`
    实际由 `DeptPathUtils.likePattern(path)` 生成 `path%` 并查子树部门 id 后 IN（`/1/2/` 不会匹配 `/1/20/`）。
  - SELF：`created_by = 当前用户 id`。
  - CUSTOM：当前用户所有启用且 `data_scope='5'` 的 role 在 `sys_role_dept` 的 dept_id 并集 → `dept_id IN (...)`。
  - 空集合/无部门/没有 context：`1 = 0`（拒绝全部，默认最小）。
- **演示接口**（`platform.test.enabled=true` 时才注册，且 `isAuthenticated()` 而非管理权限码；`/test/**` URL 本身仅在开关开启时放行）：
  - `GET /test/data-scope/customers`（`@DataScope` 列表，返回 `crm_customer` 行：id/customerNo/customerName/deptId/ownerId/createdBy/status）
  - `GET /test/data-scope/customers/{id}`、`POST /test/data-scope/customers`（播种，不 scope 过滤；校验 dept 属于本租户，created_by 由当前用户自动填入）、
    `PUT /test/data-scope/customers/{id}`（`@DataScope`，不可见 = 404 `数据不存在或无权访问`，因此越权修改被拒）
  - `DataScopeCustomerEntity` 映射实体/ Mapper 在 admin-api test 包，基于真实 `crm_customer`；不是正式 CRM 业务模块代码。
- 多租户叠加：真实 demo 数据由 API 写入时 tenant_id 由租户插件填入；查询先受租户插件约束；`crm_customer.dept_id` 是 V5 新增。
- **边界**：`/system/users` 等管理列表仍是 `@PreAuthorize` + tenant 归属校验，**未**自动按 dataScope 过滤；demo/按 id 的越权修改已验证，
  不要把 demo 的范围效果直接当作管理列表行为。这一点写入了 `docs/permission-matrix.md` 的边界提醒。

### 动态菜单（`/auth/me`）与角色菜单

- `IamAuthMapper.selectMenus` 现已 `JOIN sys_role r` 并过滤 `r.status=1 AND r.deleted=0`（停用角色不再带出菜单）；
  返回的候选菜单先经 `sys_role_menu` 关联，再由 `MenuService` **继续按当前用户权限码集合过滤**：
  `permission_code == null || permissions.contains(permission_code)`。角色只给菜单行但不给对应 `sys_role_permission` 时，
  该菜单/按钮从 `/auth/me` 消失（Stage4 测试已做负向断言：角色 B 有菜单 201 但无 `system:user:list`，响应不含“用户管理”）。
- 菜单节点新增 `perms`（= `permissionCode` 的别名）；旧 `permissionCode` 字段保留，不破坏 Stage3 `/auth/me` 契约。
  菜单管理树返回完整的 `MenuDtos.MenuNode`（含 redirect/status/perms）。
- 角色菜单分配：`PUT /system/roles/{id}/menus`（或 `/assign`）；权限分配独立走 `/permissions`。`/auth/me` 菜单不缓存（实时查库），
  但角色变更仍会走统一缓存失效。

### 权限缓存失效 / 租户归属 / 安全

- `PermissionService.evictUserPermissions(tenantId,userId)`（Stage 3 已有）保持；新增
  `PermissionService.evictUserPermissionsAfterCommit(tenantId, Collection<Long>)`：在事务 `afterCommit` 逐用户调用前者
  （无事务则立即调用）。角色更新/删除/menus/permissions/depts 分配、用户创建/更新/删除/status（角色绑定）都会触发；
  影响用户来自 `user_role`（在删除角色/更换关联前读取）。`JwtAuthenticationFilter` 每请求用 `PermissionService` 重新取权限，
  所以授权/撤权后下一次请求立即生效（真实 Redis 验收：403 → 授权 → 200 → 撤销 → 403）。
- 管理按 id 查询显式 `tenant_id`；`RbacRelationMapper` 的所有删除/查询 SQL 显式 tenant；租户插件不改 sys_tenant/
  flyway_history，其余表继续自动隔离。登录/数据范围解析在无 TenantContext 时使用显式 tenant 的 IAM 查询（`@InterceptorIgnore`）。
- 403：无权限角色调 `/system/users` → HTTP 403 / code 403 / `{code,message,data:null,traceId}`；未认证 `/system/users` → 401 标准 JSON。
- 无手改密码/令牌日志；Stage 4 无新增审计记录（管理接口未加 `@AuditLog`，留待后续审计阶段）；登录日志继续。
- 移除的仍只是 Stage2 占位 Provider/ContextFilter；Stage3 的 `UserPrincipal`/SecurityContext `/auth/*` 字段/响应未破坏，
  Access JWT claim 仍含 userId/tenantId/jti/permissions/permDigest 等；`JwtAuthenticationFilter` 额外检查用户仍然 active。

### 测试与验收

- 最终测试：`cd backend && export JAVA_HOME=$(/usr/libexec/java_home -v 21) && mvn -B -ntp spotless:check test`
  → **52 tests, 0 failures, 0 errors, 9 test classes**。
  - Stage 2 既有 22：全绿（H2 schema 已扩展，原断言保留；`/placeholder` 仍认证后 200、无 token 401）。
  - Stage 3 既有 10：全绿（admin/default 租户仍可无 tenantCode 登录；旧 `/auth/*` 契约不破）。
  - 新增 `Stage4RbacIntegrationTests` **11**：部门树/移动子树/循环保护/删除保护；用户 BCrypt 创建、重置密码、启禁用旧 token 失效、删除；
    两角色菜单树差异+权限双过滤；无权限 403；五种 dataScope 结果集；越权修改 404+数据不变；跨租户 GET/PUT 404；tenantCode
    默认/显式/非法；Redis 权限缓存失活（授权/撤销）；角色 CRUD 默认 SELF/删除保护；菜单 CRUD + 权限模块查询。
  - 新增 `DataScopeUnitTests` **9**（无 Spring）：代码映射、默认 SELF 与最宽多角色策略、ALL 无条件、DEPT 等值、
    DEPT_AND_CHILDREN 集合、SELF created_by、CUSTOM 集合排序并集、空范围拒绝、path 前缀与边界。
  - **越权相关用例单独列出（3 个）**：`noPermissionRoleGets403StandardResult`（无权限 403）、
    `outOfScopeUpdatesAreRejectedAndDataStaysUnchanged`（非本部门/非本人修改 404 且数据不变）、
    `crossTenantReadAndUpdateAreDenied`（跨租户读/改 404）。
- 真实 MySQL+Redis 验收（2026-12-23，V5 已应用，后端 8080，`S4RT-*` 动态前缀）：
  - 两角色 `/auth/me` 根菜单 A=`[工作台,系统管理]`、B=`[系统管理]`；B 被分配“用户管理”菜单但无对应 `system:user:list` 权限码 → 被过滤；
    A 的“新增”F 节点含 `permissionCode/perms=system:user:create`。F1 PASS。
  - 无权限角色 `GET /system/users` → 403、code 403、`无访问权限`。F2 PASS。
  - 同一批 demo 行（C1 自建/deptA，C2 管理员/deptA，C3 管理员/deptA1，C4 管理员/deptB）分别返回：
    ALL=`C1,C2,C3,C4`；DEPT=`C1,C2`；DEPT_AND_CHILDREN=`C1,C2,C3`；SELF=`C1`；CUSTOM(deptA1+deptB)=`C3,C4`。F3 PASS（5 项）。
  - 跨租户：真实库没有租户管理 API/第二个租户；由 H2 双租户 fixture `crossTenantReadAndUpdateAreDenied` 验证（tenant A token
    对 tenant B user id GET/PUT 均 404，nickname 未变）。F4 证据为集成测试（不失为有效证据）。
  - 越权修改：dept 范围用户改 C4 → 404；self 范围用户改 C2 → 404；C2/C4 名称未变。F5 PASS。
  - 新角色（省略 dataScope）→ dataScope `4`/`本人`，无 `permissionIds`/`menuIds`；该角色用户 demo 只返回 C1。F6 PASS。
  - 测试 F7：**52 tests / 0 failures / 0 errors**；越权用例 3 个单列（见上）。
  - 文档 F8：`docs/permission-matrix.md` 已输出（含 118 权限点模块清单、角色×权限点×数据范围矩阵、数据范围规则、验收对照）。
  - 其余真实验证：`tenantCode` 显式 `default` → 200/tenantId 1；非法 tenantCode → 400 `租户不存在或已停用`；
    Redis 授权失效 hook 在真实 Redis 上 PASS；无 token `/system/users` → 401；platform OpenAPI 含 `/system/users`、`/system/roles/{id}/assign`、
    `/test/data-scope/customers`、`/auth/login`；Swagger UI 200；后端启动无 ERROR；Flyway 正常应用 V5。
- **总评：PASS。最小修复清单：无。**
- 本地验收残留（仅 data，未手改 schema）：MySQL 中 `S4RT-*` 角色 10、用户 10、部门 3、crm_customer 4 行、登录日志（S4RT 用户）10 条；
  这些是 API 创建的验收数据，新建角色默认 SELF 的验证数据也包含其中；`auth:*` Redis 键验收后已清空（admin 未锁定）。
  既有 Stage2/3 残留保留（3 条软删 sys_config、7 条 sys_audit_log、之前登录日志）。

### Stage 4 关键文件

- 迁移：`backend/admin-api/src/main/resources/db/migration/V5__rbac_data_scope.sql`
- 登录改造：`backend/module-iam/.../service/AuthService.java`、`mapper/IamAuthMapper.java`、`security/JwtAuthenticationFilter.java`、`config/SecurityProperties.java`、`application.yml`
- 数据权限：`backend/module-iam/.../datascope/{DataScope,DataScopeType,ResolvedDataScope,DataScopeContext,DataScopePolicy,DeptPathUtils,DataScopeResolver,DataScopeAspect,DataScopeCriteria,DataScopeMapper}.java`
- 管理：`backend/module-iam/.../rbac/{entity,mapper,dto,service,controller}/`；demo：`backend/admin-api/.../test/{DataScopeDemo*,DataScopeCustomer*}.java`
- 测试：`backend/admin-api/src/test/java/com/enterprise/platform/admin/{Stage4RbacIntegrationTests,DataScopeUnitTests}.java`；
  `src/test/resources/{test-schema.sql,application-test.yml}`
- 矩阵：`docs/permission-matrix.md`；本轮还更新 `README.md`、`docs/STATE.md`。

## Stage 3 交付记录（保留）

- Spring Security 7 无状态过滤链、401/403 统一 Result、JwtAuthenticationFilter/UserPrincipal、SecurityContextCurrentUserProvider；
  `/auth/captcha|login|refresh|logout|me`；Access JWT 30min、Refresh 随机 token 7d 存 Redis GETDEL 轮换、登出 jti 黑名单；
  BCrypt + 5 次失败锁 15min + sys_login_log + 5 分钟权限缓存；凭据/ token 日志不落明文。
- Access claims：`sub,userId,tenantId,username,jti,permissions,permDigest,tokenType,iat,exp`；`/auth/me` 的 user/roles/permissions/menus。
- Redis keys Stage 4 更新：`auth:login:fail:{tenantId}:{normalizedUsername}`、`auth:login:lock:{tenantId}:{normalizedUsername}`；
  其余沿用 `auth:captcha:{uuid}`、`auth:refresh:{sha256(raw)}`、`auth:blacklist:{jti}`、`auth:perm:{tenantId}:{userId}`。
- `JWT_SECRET` 在本地 `.env`（未提交）；`.env.example` 有占位；`application.yml` 的 `platform.security.*` 有 TTL/锁定/缓存配置。
- `module-iam` 依赖：security、data-redis、webmvc、validation、springdoc-api、jjwt 0.13.0；`admin-api` 依赖 module-iam。Boot4
  `UserDetailsServiceAutoConfiguration` 已排除。JWT 选择 JJWT（自包含 HMAC，避免 Resource Server/JWK 自动配置）。
- Stage 3 的 10 个认证测试与 Stage2 的 22 个测试继续在 Stage4 全绿；旧 `/auth/login` 请求体不带 tenantCode 仍可用。
- 早期阶段：V1–V4 Flyway、28 张表 + history、V4 默认租户/部门/超管(admin / Admin@123456 BCrypt)/SUPER_ADMIN/125 菜单/118 权限/
  10 类 33 条字典、审计/多租户/自动填充/日志 trace/OpenAPI 等契约保留；`sys_user` 唯一 `(tenant_id, username)` 已存在；
  `sys_tenant` 的 `tenant_code` 种子=`default`（tenantId=1，status=1，expire 2099，deleted=0）。本地 Pre-Stage4 H2 表已被新 schema 扩全。
- 本地基础设施仍为 Homebrew MySQL 26.7.0(3306) + Compose Redis 7(6379)；Compose mysql 容器未启动。旧草稿 stash@{0} 不 pop。
- 仍须记住：修改 `common` 后要先 `mvn -f backend/pom.xml install -DskipTests` 再 `-pl admin-api spring-boot:run`，否则 spring-boot:run
  会使用 ~/.m2 中的旧 common。测试 profile 使用 `application-test.yml` + `test-schema.sql`（H2，Flyway 关闭）；`@ActiveProfiles("test")` 不叠加 dev。
