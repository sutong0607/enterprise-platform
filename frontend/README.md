# Enterprise Platform Frontend

Vue 3.5 + TypeScript + Vite + Pinia + Vue Router 4 + Element Plus（Stage 5 前端骨架与权限接入）。
仓库级说明、后端与基础设施启动命令见根目录 [README](../README.md)，完整阶段进度见 [HANDOFF](../HANDOFF.md)。

## 启动

```bash
# 仓库根目录
pnpm install
pnpm dev                    # http://localhost:5173 ，/api 代理到 http://localhost:8080
```

后端需先启动。登录页租户默认 `default`（可折叠切换），本地超管 `admin` / `Admin@123456`。
验证码来自 `GET /api/auth/captcha`；登录为 `POST /api/auth/login`（可选 `tenantCode`），
登录成功后调 `/auth/me` 获取权限码与菜单树。

## 脚本

```bash
pnpm test          # Vitest（6 files / 40 tests）
pnpm lint          # ESLint --max-warnings=0
pnpm format:check  # Prettier
pnpm build         # vue-tsc -b && vite build
pnpm dev
```

## 目录与约定

```text
src/
├── api/http.ts        # axios 单例、Result 解包、ApiError、401 单飞 refresh + 重试一次
├── api/auth.ts        # /auth/captcha|login|refresh|logout|me
├── stores/auth.ts     # accessToken 仅内存；refreshToken 仅 sessionStorage；hasPerm；login/refresh/loadMe/logout
├── stores/tabs.ts     # 多标签（sessionStorage ep.ui.tabs）
├── stores/app.ts      # 暗黑/主题色/折叠（localStorage ep.ui.prefs）
├── router/            # index 守卫；menuRoutes（菜单树→路由）；viewLoader（glob 懒加载）
├── layouts/           # DefaultLayout + 侧边栏/顶栏/标签/递归菜单
├── views/             # login / dashboard / placeholder / error（403/404/500）
├── components/Auth.vue  directives/auth.ts（v-auth）
├── i18n/              # zh-CN / en 轻量骨架
└── types/ utils/ test/
```

- **不硬编码菜单/权限**：`/auth/me` 的 `menus`（M 目录 / C 页面 / F 按钮）与 `permissions` 是唯一来源。
  `componentPath`（如 `system/user/index`）映射到 `src/views/system/user/index.vue`；未建页面回退
  `views/placeholder/index.vue`（`RoutePlaceholder`），Stage 6 新增真实视图后自动生效。
- **Token 策略**：Access Token 只存在 Pinia 内存，禁止 localStorage/sessionStorage；Refresh Token 只在
  `sessionStorage['ep.auth.refreshToken']`（一次性轮换）。F5 后守卫用 Refresh 调 `/auth/refresh` → `/auth/me` →
  重建动态路由；刷新失败清态并跳 `/login?reason=expired&redirect=…`。
- **路由守卫**：公开白名单 `/login /403 /404 /500`；未登录 → `/login`；`meta.perms` 再校验（不足 → `/403`）；
  未知路径由 catch-all 404 兜底；`safeRedirect` 只接受站内绝对路径。
- **按钮权限**：`v-auth="'system:user:create'"`（或字符串数组 any-of）与 `<Auth :perm="…">`；
  隐藏使用 `display:none` + `data-auth-hidden`。前端只是显示层，后端 `@PreAuthorize` 仍是最终门。
- 请求层：成功统一解包 `Result{code,message,data,traceId}`；`ApiError` 带 `code/httpStatus/traceId`；错误提示统一经
  `utils/notify.ts`（登录页用 `silent` 内联展示后端 message）；`skipAuth`/`skipAuthRefresh` 避免登录与刷新接口递归。
- Stage 5 仅接 `/auth/*` 与健康检查；管理列表 API 留 Stage 6，调用时按 `docs/permission-matrix.md` 的 `system:*` 权限点，
  且不要假定 `@DataScope` 已作用于管理列表。

## 验收

参见 [docs/stage5-acceptance.md](../docs/stage5-acceptance.md) 与 `docs/evidence/stage5/`（真实 MySQL+Redis +
Playwright headless 的 23/23 结果 JSON 与截图）。
