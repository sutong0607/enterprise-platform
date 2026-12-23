# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-24（Asia/Shanghai）

## 当前目标

**Stage 5（前端骨架与权限接入）已完成并通过验收**；下一步是 Stage 6（后台管理页面与通用组件），等待用户明确指令后从 `main` 开 `stage-6`。

## Stage 5 已完成

- 请求层：`frontend/src/api/http.ts` 统一解包 `Result`、后端 message 提示、网络/超时错误归一 `ApiError`；
  401 单飞 Refresh 后重试一次；刷新失败清态 → `/login?reason=expired&redirect=…`；`skipAuth/skipAuthRefresh/silent` 开关。
- Auth：`frontend/src/stores/auth.ts`（`login/refresh/loadMe/logout/clearAuth/hasPerm`）；**Access 只在 Pinia 内存**，
  **Refresh 只在 sessionStorage `ep.auth.refreshToken`**（localStorage 无令牌）；F5 用 refresh → loadMe → 重建动态路由。
- 路由：`frontend/src/router/{index,menuRoutes,viewLoader}.ts`；`/auth/me` 菜单树 → Root(Layout) 子路由；
  M 不建路由、C 建路由、F 归入 `meta.buttons`；`componentPath` 经 `import.meta.glob` 懒加载，未命中回退
  `RoutePlaceholder`；`meta.perms` 守卫；白名单 `/login /403 /404 /500`；未知路径 404 兜底 / 未登录 → `/login?redirect=…`。
- 权限：`v-auth` 指令（单码/数组 any-of）+ `<Auth :perm>` 组件；侧边栏由菜单树递归渲染 F 跳过、`visible=0` 不显示。
- 布局/页面：`DefaultLayout`（折叠侧栏、顶栏用户/退出/暗黑/主题色/语言、面包屑、多标签 + `<keep-alive :max="20">`）、
  登录页（tenantCode default 可折叠、验证码刷新、前后端校验对齐）、工作台占位、403/404/500、`RoutePlaceholder`；
  暗黑 `html.dark`；主题色 CSS 变量；轻量 i18n zh-CN/en；状态/偏好存 `localStorage ep.ui.*`，标签存 `sessionStorage ep.ui.tabs`。
- 测试：前端 **6 files / 40 tests**（http 10、auth store 10、tabs 5、menuRoutes 8、v-auth 3、Auth 4）；
  `pnpm lint`、`pnpm format:check`、`pnpm build` 通过。后端仍 **52 tests / 0 failures / 0 errors**（未改后端）。
  `.github/workflows/frontend.yml` 已增加 `pnpm --filter @enterprise-platform/frontend test`。
- 真实验收：MySQL+Redis 后端 + Playwright 1.65 headless Chromium **23/23 checks PASS**（8 条逐项 + D 项；见
  `docs/stage5-acceptance.md` 与 `docs/evidence/stage5/`）。短 TTL 验证：Access 10s 过期后
  `/auth/me 401 → /auth/refresh 200 → /auth/me 200` 且无 error toast；删 Redis refresh 键后 → `/login?reason=expired`。
- 本地残留（仅 data）：角色 `S5RT_MY0BT29Y_USERLIST` 1 条、用户 `s5rt_my0bt29y` 1 条、登录日志若干；无 DDL/迁移变更。
  Redis `auth:*` 验收后已清空；后端 8080 与 Vite 5173 已停止。

## 未完成 / 已知边界

- Stage 6 未开始：用户/部门/角色/菜单/字典/参数/审计/登录日志页面、SearchForm/ProTable/权限选择树/上传等尚未实现。
  当前路由命中的仍是 `RoutePlaceholder`（Stage 5 通用占位页），不是真实管理页。
- 后端现有接口只有 `/auth/*`、`/system/{users,roles,depts,menus,permissions}`、`/test/**`；用户/角色/菜单列表返回 **List（无分页）**；
  **字典、参数、审计、登录日志无正式查询接口**（仅种子表 / Stage 2 `/test/crud/configs`）。Stage 6 需要先定这些接口的归属/范围。
- **`@DataScope` 仍只接 crm_customer demo 的 `/test/data-scope/customers`**；`/system/users` 等管理列表只有 `@PreAuthorize` + tenant 校验，
  不按 dataScope 过滤；不要把 demo 行为当管理列表行为。
- 前端 `PageResult` 类型按后端 record 定义为 `{list,total,page,size}`；Long id 在 JSON 中为字符串，不要强转 number。
- 未引入 TanStack Query/VueUse/ECharts（仍留后续阶段）；i18n 为自写轻量框架，未引入 vue-i18n。
- 其他 Stage 4 边界（`@DataScope` 手写 Wrapper 注入、关系表硬删重插、用户名/角色码软删后不能复用、`/test/**` 仅开关开启、
  MapperScan 需含 rbac/datascope、Flyway V1–V4 不可改）仍在 `HANDOFF.md` Stage 4 记录与踩坑里。

## 下一步：Stage 6（准备项）

1. 从干净 `main` 建 `stage-6`；读 HANDOFF、STAGES Stage 6、permission-matrix。
2. 真实视图放到 `frontend/src/views/{componentPath}.vue`（如 `system/user/index.vue`）即可被 `viewLoader` 自动映射；
   删除/替换 `RoutePlaceholder` 的页面覆盖时不要在前端登记菜单或权限；路由名 `Menu_{menuId}`、`meta.perms/buttons` 来自 `/auth/me`。
3. 先列出 Stage 6 所需后端接口清单（分页/字典/审计/日志可能缺失）；若要改后端先单列任务并保持 52 测试基线。用户管理等现有列表是 List，无分页。
4. 管理 API 权限码按 `docs/permission-matrix.md`（`system:*`，不是 `sys:*`）；前端用 `v-auth`/`<Auth>` + `/auth/me` F 节点，不硬编码。
5. 不要把 `@DataScope` 假定在管理列表生效；需要行级过滤时在查询服务显式接 `@DataScope` + `DataScopeCriteria` 并补测试。
6. 不变量：Access 仅内存、Refresh 仅 sessionStorage、登录请求体 `uuid/code`、`tenantCode` 可省略默认 default；新页面沿用 request/auth/router/tabs 层。
7. 门禁：前端 40 tests + lint + format:check + build；后端 52 tests；CI 已含前端 test。PASS 后更新 HANDOFF → commit → `--no-ff` main → tag `stage-6-done`。

## 踩过的坑（Stage 5 新增）

- Element Plus `el-input` 的 `data-testid` 落在内部 `<input>` 自身（不是外层 div），E2E 选择器用 `[data-testid=username]` 而不是 `… input`。
- axios 1.23 的响应拦截器类型仍要求 `AxiosResponse`：`http.ts` 成功分支运行时返回 `Result.data`，通过类型断言 + `request.get<T>` 包装暴露；
  调用方只用 `request.*`，不要直接用裸 `http` 期望 data。
- `tabs` store 的 sessionStorage 持久化要同步（每个 action 里 `persist()`）；不要用默认异步 `watch`，否则 F5 紧邻操作时可能丢标签。
- 前端校验与后端 `@NotBlank/@Size` 对齐：async-validator 的 `required` 需配 `whitespace: true` 才会拦截纯空白；长度限制与消息用后端同文案。
- 真实过期验收用 env `PLATFORM_SECURITY_JWT_ACCESS_TOKEN_SECONDS=10` 重启后端；直接 `java -jar` 时必须用 `$JAVA_HOME/bin/java`（系统默认 java 可能不是 21）；
  启动后端用 `.env` 的 DB_*/REDIS_*/JWT_SECRET。Maven 用 `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`。
- 验收时浏览器 `sessionStorage` 只留 refresh + tabs；捕获 401/400 的 console 网络日志是预期，非应用错误；pageerror 必须为 0。
- Redis 清理：验收后删 `auth:refresh:*`/`auth:perm:*`/`auth:blacklist:*`；captcha 键自然过期；不要误删既有业务数据。
