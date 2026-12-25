# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-25（Asia/Shanghai）

## 当前目标

**Stage 15-1（清理旧占位菜单）已完成：PASS**，已合并 `main` 并打 tag `stage-15a-done`。
**Stage 0–14 + Stage 15-1 全部完成，无待办阶段，等用户下一条指令**。新 DDL 只可 V16+（V1–V15 冻结）。

## Stage 15-1 完成（清理旧占位菜单）

- **分支/提交**：`stage-15`（从 `main` `7444d1a` 切出）→ commit → merge `main --no-ff` → tag `stage-15a-done`。
- **对象（盘点 5 个 RoutePlaceholder C 菜单）**：1003 租户管理、1026 权限点管理、1116 统一搜索、1117 开放平台、1122 知识库。
- **V15**：`V15__cleanup_placeholder_menus.sql`（V1–V14 未动）——5 个 `sys_menu.visible` 1→0；删除 `sys_role_menu` **17 行**（5 C + 12 F 子按钮，避免 /auth/me 孤儿 F 根节点）；9 条旧权限 `description` 标 `DEPRECATED (Stage 15-1)`（`search:global:query` / `openplatform:*`×4 / `knowledge:document:*`×4）。**菜单行与权限行均未删**，`sys_role_permission` 未动。真实 MySQL Flyway **V15 success=1**。
- **前后**：admin `/auth/me` 节点 **164→147**（C **42→37**、M 10、F **112→100**、roots 11）；权限 **178→178**；`sys_menu` 总 173 不变、visible=1 **59→54**；`sys_role_menu` active **190→173**（role1 164→147）；`sys_permission` 178 不变；dashboard 可见菜单 52→47。
- **前端兼容**：`frontend/src/router/legacyRedirects.ts` 静态路由（catch-all 之前，resetDynamicRoutes 不移除）：`/extend/openplatform`→`/open/app`，`/extend/knowledge`→`/kb/doc`，`/extend/search`→`/dashboard`，`/system/tenant`→`/dashboard`，`/system/permission`→`/dashboard`。单测 `legacyRedirects.spec.ts`。
- **验证**：admin 重新登录 `/auth/me` 5 旧 id 不在树中，37 个 C 全部对应真实 `.vue`；Playwright 真栈逐个打开 **37/37**（placeholder 0、pageerror 0），5 条旧路径均自动跳转；`docs/evidence/stage15a/**`（gates 12 项全 pass、前后菜单树、6 张截图、`browser-verification.json`）。
- **门禁**：后端 `mvn -B -ntp -f backend/pom.xml spotless:check verify` → BUILD SUCCESS，**138 tests / 0 fail**；前端 `pnpm lint` / `format:check` / `build` exit 0，**35 files / 150 tests**；新增 E2E `stage15a-placeholder-cleanup.spec.ts` → **2 passed / 34.0s**。
- **报告**：`docs/stage15a-placeholder-cleanup.md`；证据 `docs/evidence/stage15a/`。
- **边界**：1003 租户管理 / 1026 权限点管理仍无实现（仅隐藏 + 旧书签兜底，不伪造页面）；旧权限只标 DEPRECATED 且仍授予；菜单 20s Caffeine 缓存通过重启清掉；`1115 平台扩展` M 节点仍在 /auth/me 但无可见子项，侧边栏自动跳过空目录。
- **改动文件**：V15 SQL、`frontend/src/router/{legacyRedirects.ts,index.ts,__tests__/legacyRedirects.spec.ts}`、`e2e/specs/stage15a-placeholder-cleanup.spec.ts`、`docs/stage15a-placeholder-cleanup.md`、`docs/evidence/stage15a/**`、`HANDOFF.md`、`docs/STATE.md`。无业务代码改动。

## 未完成 / 已知边界

- **无待办阶段**。后续选项见 `HANDOFF.md`。
- 既有约定不变：统一 Result/PageResult、Long→String、Access 仅内存、Refresh 仅 sessionStorage、无 Spring Cloud/XXL-JOB、`@DataScope` 仍只在 CRM 与 `/system/users` 列表；**V1–V15 冻结，新 DDL 只写 V16+**。生产必须 `BILLING_CALLBACK_SECRET`、`FIELD_ENCRYPTION_KEY`；计费上线需 `POST /billing/jobs/ensure`。
- 概览文档：`HANDOFF.md`（Stage 15-1 交付记录）、`README.md`、`docs/stage15a-placeholder-cleanup.md`、`docs/stage14-acceptance.md`。
