# Stage 15-1 · 清理旧占位菜单（RoutePlaceholder）

日期：2026-12-25（Asia/Shanghai） · 分支：`stage-15` · tag：`stage-15a-done`

> **后续更新（Stage 15-2，2026-12-25）**：V16 恢复 1003/1026 并落地真实页面；`/system/tenant` 与 `/system/permission` 两条临时 dashboard redirect 已从 `legacyRedirects.ts` 移除；1116/1117/1122 仍隐藏。详见 [stage15b-tenant-permission.md](./stage15b-tenant-permission.md)。

## 结论

| 项 | 结果 |
| --- | --- |
| 目标 | 盘点出的 5 个 RoutePlaceholder 菜单退出 `/auth/me` 菜单树，旧书签不再 404 |
| 约束 | 只改配置（V15 迁移）与前端静态路由；不改业务代码；不删 `sys_menu` / `sys_permission` 行；V1–V14 不动 |
| Flyway | 真实 MySQL 由 V14 升到 **V15 success=1**（`Successfully validated 15 migrations`） |
| `/auth/me` | admin 菜单节点 **164 → 147**；C 节点 **42 → 37**；权限仍 **178**（未变） |
| 真实页面 | 37 个 C 节点全部映射到现有 `frontend/src/views/**.vue`；Playwright 逐个打开 **37/37** |
| 旧路径 | 5 条旧路径全部自动跳转到现有页面，未出现占位页 / 404 |
| 门禁 | 后端 `spotless:check verify` 138 tests 0 fail；前端 35 files / 150 tests、lint、format:check、build 全通过；Stage 15-1 E2E 2/2 |

证据目录：[`docs/evidence/stage15a/`](./evidence/stage15a/)（`cleanup-summary.json`、`menu-tree-before.json`、`menu-tree-after.json`、`browser-verification.json`、`gates.json`、6 张截图）。

## 1. 数据库：V15__cleanup_placeholder_menus.sql

迁移文件：[`backend/admin-api/src/main/resources/db/migration/V15__cleanup_placeholder_menus.sql`](../backend/admin-api/src/main/resources/db/migration/V15__cleanup_placeholder_menus.sql)

- `UPDATE sys_menu SET visible=0 WHERE id IN (1003, 1026, 1116, 1117, 1122)`；
- `DELETE FROM sys_role_menu` 删除这些 C 菜单及其 12 个 F 子按钮的授权行，共 **17 行**（5 C + 12 F）。只删 5 行会留下无父节点的 F 按钮根节点，因此一并清理子节点授权；
- 9 条旧权限的 `sys_permission.description` 写入 `DEPRECATED (Stage 15-1): ...` 备注（`search:global:query`、`openplatform:*` 4 条、`knowledge:document:*` 4 条）；
- **没有删除任何 `sys_menu` 行或 `sys_permission` 行**；`sys_role_permission` 也未动（admin 权限仍 178）。

### 5 个被隐藏的菜单

| id | 名称 | path | component | perms | visible 前→后 | role_menu 前→后 |
| ---: | --- | --- | --- | --- | --- | --- |
| 1003 | 租户管理 | `/system/tenant` | `system/tenant/index` | `system:tenant:list` | 1→0 | 有→无 |
| 1026 | 权限点管理 | `/system/permission` | `system/permission/index` | `system:permission:list` | 1→0 | 有→无 |
| 1116 | 统一搜索 | `/extend/search` | `extend/search/index` | `search:global:query` | 1→0 | 有→无 |
| 1117 | 开放平台 | `/extend/openplatform` | `extend/openplatform/index` | `openplatform:app:list` | 1→0 | 有→无 |
| 1122 | 知识库 | `/extend/knowledge` | `knowledge/document/index` | `knowledge:document:list` | 1→0 | 有→无 |

（5 行的 `sys_menu` 记录、`status=1` 与全部权限记录保留，可追溯。）

### 前后计数

| 指标 | 前 | 后 | 变化 |
| --- | ---: | ---: | ---: |
| `/auth/me` 菜单节点 | 164 | 147 | −17 |
| ├ C 页面 | 42 | 37 | −5 |
| ├ M 目录 | 10 | 10 | 0 |
| └ F 按钮 | 112 | 100 | −12 |
| `/auth/me` 根菜单 | 11 | 11 | 0 |
| `/auth/me` 权限 | 178 | 178 | 0 |
| `sys_menu` 总行数 | 173 | 173 | 0 |
| `sys_menu.visible=1` 行数 | 59 | 54 | −5 |
| `sys_role_menu` 有效行（全角色） | 190 | 173 | −17 |
| `sys_role_menu` 有效行（role 1 = SUPER_ADMIN） | 164 | 147 | −17 |
| `sys_permission` 有效行 | 178 | 178 | 0 |
| `sys_role_permission`（role 1） | 178 | 178 | 0 |

说明：dashboard 的“可见菜单”指数为 M+C，前后为 52 → 47。`1115 平台扩展` 目录节点仍留在 `/auth/me`（未删配置），但其子菜单已全部退出；`SidebarMenuItem` 的 `visibleChildren.length===0` 会跳过空目录，截图中侧边栏已不显示“平台扩展”。

## 2. 前端：静态旧路径兼容

[`frontend/src/router/legacyRedirects.ts`](../frontend/src/router/legacyRedirects.ts) 新增 5 条静态路由，`frontend/src/router/index.ts` 在 catch-all 之前注册，`resetDynamicRoutes()` 不会移除：

| 旧路径 | 跳转目标 | 说明 |
| --- | --- | --- |
| `/extend/openplatform` | `/open/app` | 真实页面已存在：菜单 1151 `open/app/index`（另有 `/open/webhook`） |
| `/extend/knowledge` | `/kb/doc` | 真实页面已存在：菜单 1161 `kb/index` |
| `/extend/search` | `/dashboard` | 统一搜索已是顶栏 `GlobalSearch` 对话框（按钮 / ⌘K），无独立 view |
| `/system/tenant` | `/dashboard` | 该页确实未实现，旧书签兜底到工作台而非 404 |
| `/system/permission` | `/dashboard` | 同上 |

新增单测 `frontend/src/router/__tests__/legacyRedirects.spec.ts`。

## 3. 验证（全部实际执行）

1. **Flyway**：重启 admin-api 应用 V15，日志 `Current version ... 14` → `Migrating schema ... to version "15 - cleanup placeholder menus"` → `Successfully applied 1 migration ... now at version v15`；`flyway_schema_history` 中 version=15 success=1。
2. **admin 重新登录后 `/auth/me`**（真实 `/auth/captcha` → `/auth/login`）：C=37（42−5），节点 147，权限 178；5 个旧 id 不在树中；37 个 C 的 `componentPath` 逐个对应到 `frontend/src/views/<component>.vue` 文件存在。
3. **Playwright（真实 Vite + 后端 + MySQL + Redis，admin UI 验证码登录）**：37 个 C 路由逐个 `page.goto`，URL 保持、`.placeholder-page` 计数 0、0 pageerror → `realPagesChecked=37 / realPagesPassed=37`；5 条旧路径均落到目标 pathname 且无占位页（`browser-verification.json`）。截图：`after-login-sidebar.png`、`redirect-openplatform.png`、`redirect-knowledge.png`、`redirect-search.png`、`redirect-tenant.png`、`redirect-permission.png`。
4. **前端门禁**：`pnpm lint`、`pnpm format:check`、`pnpm build` exit 0；`pnpm test` → 35 files / **150 tests**（Stage 14 基线 34/149 + 新 legacyRedirects 1 file/1 test）。
5. **后端门禁**：`mvn -B -ntp -f backend/pom.xml spotless:check verify` → BUILD SUCCESS；surefire 汇总 **138 tests / 0 failures / 0 errors / 0 skipped**（无 Java 业务改动）。
6. **E2E**：`e2e/specs/stage15a-placeholder-cleanup.spec.ts` → **2 passed（34.0s）**。该 spec 已入库，后续回归会同时检查 `/auth/me` 清理与 5 条旧路径跳转。

## 4. 边界与说明

- 1003 租户管理、1026 权限点管理**仍无实现**（本次仅隐藏 + 旧书签兜底，不伪造页面）；以后实现时新增菜单/权限并加回 role_menu 即可。
- 旧权限码只是 `description` 标 DEPRECATED，`status` 仍为 1 且 `sys_role_permission` 仍授予；历史审计引用不断。新页面使用 `open:*` / `kb:*` / `search:global:use`。
- 菜单树有 20s Caffeine 缓存（key 不含 menu 结构 hash）。本次通过**重启后端**应用迁移同时清缓存；生产升级后同理需在发布窗口重启，或等待 TTL。
- 本阶段改动文件：`V15__cleanup_placeholder_menus.sql`、`router/legacyRedirects.ts`、`router/index.ts`、`router/__tests__/legacyRedirects.spec.ts`、`e2e/specs/stage15a-placeholder-cleanup.spec.ts`、本报告、`docs/evidence/stage15a/**`、`HANDOFF.md`、`docs/STATE.md`。无业务代码改动。
