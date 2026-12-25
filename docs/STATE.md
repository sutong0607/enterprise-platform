# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-25（Asia/Shanghai）

## 当前目标

**Stage 15-2（补租户管理 + 权限点管理）已完成：PASS**，已合并 `main` 并打 tag `stage-15b-done`。
**Stage 0–14 + 15-1 + 15-2 全部完成，无待办阶段，等用户下一条指令**。新 DDL 只可 V17+（V1–V16 冻结）。

## Stage 15-2 完成（补租户管理 + 权限点管理）

- **分支/提交**：`stage-15b`（从 `main` `a85414a` 切出）→ commit → merge `main --no-ff` → tag `stage-15b-done`。
- **V16**：`V16__tenant_permission_management.sql` —— 恢复 1003 租户管理 / 1026 权限点管理 `visible=1` + 8 行 SUPER_ADMIN `sys_role_menu`（3–6/26–29）；`sys_tenant.package_code`（DEFAULT `STANDARD`）；`tenant_package` 字典 22（BASIC/STANDARD/ENTERPRISE 3 项）；不新增权限行、不删菜单/权限行；1116/1117/1122 仍隐藏。真实 MySQL Flyway **V16 success=1**。
- **租户**：`/system/tenants` 分页/详情/新增/编辑/启停/配额(`maxUserCount`)+到期(`expireAt`)；新增含初始 admin（BCrypt）+ 默认 `TENANT_ADMIN` + `dashboard:overview:view` + 工作台菜单/role/user 绑定；默认租户不可停用/不可 purge；销毁沿用 V14 `POST /{id}/purge`；**service guard tenantId=1 && SUPER_ADMIN**（在 @PreAuthorize 外）。
- **权限点**：`/system/permissions` GET list/detail、POST 新增（三段码自动拆 module/resource/action）、PUT（名称/描述/status，码不可改）、DELETE（清 role_permission + 逻辑删；被菜单引用 400）；CRUD 也要求 SUPER_ADMIN（list 沿用 `system:permission:list` 给角色分配用）；`PermissionService.evictUserPermissionsAfterCommit` 在 update/delete 后清 L1+Redis；新增 `selectUserIdsByPermission`/`deleteRolePermissionsByPermission` 等。
- **前端**：`views/system/tenant/index.vue`（ProTable + EditDialog + DictSelect `tenant_status`/`tenant_package`、初始 admin 字段、启停、销毁原因弹窗）；`views/system/permission/index.vue`（按 module 分组列表 + 增改删 + 筛选）；API/types 补齐；`legacyRedirects` 删 `/system/tenant`、`/system/permission` 两条旧兜底（保留 3 条 extend）；单测 4+3（新 tests），E2E `stage15b-tenant-permission.spec.ts` 3 条（替代 stage15a spec）。
- **计数**：admin `/auth/me` **147→155** 节点（C **37→39**、M 10、F **100→106**，roots 11，权限 **178 不变**）；`sys_role_menu` active 173→181（role1 147→155）；`sys_menu` 总 173 不变、visible=1（含 9 已删行）54→56；`sys_permission` 178 不变。
- **验证**：39/39 C 页面有 .vue 且 Playwright 全部可进（placeholder 0、pageerror 0）、3 条 extend redirect OK；真实 API 新租户可登录（工作台）、新增权限点可分配角色且 status 0/删除立即从用户 `/auth/me` 消失；`Stage15bTenantPermissionIntegrationTests` **4/4**；后端 `spotless:check verify` **142 tests / 0 fail**；前端 **37 files / 157 tests** + lint/format/build 过；E2E 全量（带 E2E_MYSQL_*）**10 passed / 53.2s**。
- **报告/证据**：`docs/stage15b-tenant-permission.md`；`docs/evidence/stage15b/`（gates 13 项、before-after、browser-verification、auth-me summary、db-counts、6 张截图）。
- **改动文件**：V16 SQL；`iam/tenant/TenantAdmin{Controller,Dtos,Service}.java`；`rbac/{controller/PermissionAdminController,service/PermissionAdminService,dto/PermissionDtos,mapper/SysPermissionMapper,mapper/RbacRelationMapper}.java`；`admin-api/src/test/.../Stage15bTenantPermissionIntegrationTests.java`；`admin-api/src/test/resources/test-schema.sql`；`frontend/src/views/system/{tenant,permission}/**`；`frontend/src/api/system.ts`、`types/system.ts`；router redirects + test；E2E spec；docs/evidence/HANDOFF/STATE/权限矩阵/README。

## 未完成 / 已知边界

- **无待办阶段**。后续选项见 `HANDOFF.md`。
- 新租户只 bootstrap 工作台（不复制平台 178 权限/164 菜单的租户级目录）；`max_user_count` 是管理/显示字段、未做用户创建配额拦截（status/expire 已由既有登录查询强制）；`package_code` 仅展示元数据不联动 billing_plan；`permissionCode` 不可改，被菜单引用的权限不可删；`1115 平台扩展` 仍空 M；权限列表全量加载后前端分组筛选（无分页）。
- 既有约定不变：统一 Result/PageResult、Long→String、Access 仅内存、Refresh 仅 sessionStorage、无 Spring Cloud/XXL-JOB、`@DataScope` 未扩散；**V1–V16 冻结，新 DDL 只写 V17+**。生产必须 `BILLING_CALLBACK_SECRET`、`FIELD_ENCRYPTION_KEY`；计费上线需 `POST /billing/jobs/ensure`。
- 本地 E2E 残留：`s15b_*` 用户/权限/角色（逻辑删 deleted=1）和 `sys_tenant_archive` 的 Stage15B 归档记录；active 权限/菜单计数不受影响。
- 概览文档：`HANDOFF.md`（Stage 15-2 交付记录）、`README.md`、`docs/stage15b-tenant-permission.md`。
