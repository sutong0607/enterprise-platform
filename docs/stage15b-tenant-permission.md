# Stage 15-2 · 补租户管理 + 权限点管理

日期：2026-12-25（Asia/Shanghai） · 分支：`stage-15b` · tag：`stage-15b-done`

## 结论

| 项 | 结果 |
| --- | --- |
| 目标 | 补齐 `/system/tenant`（`system/tenant/index`）与 `/system/permission`（`system/permission/index`）两个真实页面，替换 Stage 15-1 隐藏的两个 RoutePlaceholder |
| 迁移 | 真实 MySQL **V15 → V16 success=1**（`Successfully validated 16 migrations`）；V1–V15 未改 |
| 菜单 | V16 恢复 1003 租户管理、1026 权限点管理（`visible=1` + SUPER_ADMIN 8 行 role_menu 授权）；1116/1117/1122 继续隐藏 |
| `/auth/me`（admin） | 节点 **147 → 155**；C **37 → 39**；M 10；F **100 → 106**；权限仍 **178**（不变） |
| 页面 | 39 个 C 页面全部可进入（39/39、0 placeholder、0 pageerror）；新增 2 个页面正常渲染 |
| 验收 | 新建租户可登录（工作台）；权限点新增后可分配给角色，状态变更/删除会令命中用户权限缓存立即失效 |
| 门禁 | 后端 **142 tests / 0 fail**；前端 **37 files / 157 tests**；lint/format/build 全过；E2E **10/10**（含 Stage 15-2 3 条） |

证据：[`docs/evidence/stage15b/`](./evidence/stage15b/)（`gates.json`、`before-after.json`、`browser-verification.json`、`auth-me-after-v16-summary.json`、`db-counts-after.json`、截图）。

## 1. V16（V15+，只新增迁移）

文件：[`V16__tenant_permission_management.sql`](../backend/admin-api/src/main/resources/db/migration/V16__tenant_permission_management.sql)

- `sys_menu` 1003 / 1026 → `visible=1`；`INSERT IGNORE sys_role_menu` 恢复 8 行 SUPER_ADMIN 授权（3–6：租户 C + 3 F；26–29：权限点 C + 3 F）。
- `sys_tenant` 增加 `package_code VARCHAR(64) NOT NULL DEFAULT 'STANDARD'`（租户套餐展示/管理元数据，**不关联 `billing_plan` / 不强制配额**）。
- 新字典 `tenant_package`（id 22）+ 3 项：`BASIC` 基础版、`STANDARD` 标准版（默认）、`ENTERPRISE` 企业版。
- **不新增权限行**：`system:tenant:list/create/update/delete`、`system:permission:list/create/update/delete` 在 V4 已存在；不删除任何菜单/权限行。

## 2. 后端

### 2.1 租户 `/system/tenants`（`TenantAdminController` + `TenantAdminService`）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/system/tenants?page=&size=&keyword=&status=&packageCode=` | `system:tenant:list` | 平台全租户分页（JdbcTemplate 显式查所有租户，避开 tenant-line 只查当前租户）；带 `userCount` |
| GET | `/system/tenants/{id}` | `system:tenant:list` | 详情（含 userCount） |
| POST | `/system/tenants` | `system:tenant:create` | 新增租户 + 初始管理员（BCrypt） |
| PUT | `/system/tenants/{id}` | `system:tenant:update` | 编辑资料、启停、`maxUserCount`、`expireAt`、套餐 |
| PUT | `/system/tenants/{id}/status` | `system:tenant:update` | 启停（默认租户禁止停用） |
| POST | `/system/tenants/{id}/purge` | `system:tenant:delete` | 沿用 V14 的 JSON 归档→软删→物理清理；默认租户 400（未改） |

- **仅平台管理员**：每个 service 方法先校验 `tenantId==1 && roles contains SUPER_ADMIN`，再加上 `@PreAuthorize` 权限码；仅授予 `system:tenant:*` 的非 SUPER_ADMIN 角色请求 403（集成测试覆盖）。
- **创建**：字段 `tenantCode / tenantName / contactName / contactPhone / contactEmail / status / expireAt / maxUserCount / packageCode / remark` + `adminUsername`（默认 `admin`）/ `adminPassword`（必填 8–128）/ `adminNickname`。
  - 事务内写 `sys_tenant` + `sys_user`（BCrypt，不落明文）+ 租户默认 `TENANT_ADMIN` 角色 + `dashboard:overview:view` 权限 + 「工作台」菜单 + user_role / role_permission / role_menu 关系。
  - 新租户管理员登录 /auth/me 可拿到 **工作台**；未复制平台全量菜单/权限目录（见边界）。
- **启停/到期**：沿用 AuthMapper 已有登录条件 `status=1 AND (expire_at IS NULL OR expire_at > now)`；停用或过期后 tenantCode 登录被拒，启用/恢复后成功。
- **套餐**：`package_code` + `tenant_package` 字典（DictSelect）；仅管理/展示元数据，不影响 `max_user_count` 或计费计划。
- `@AuditLog`：tenant-create / tenant-update / tenant-status（purge 已有 `tenant-purge`）。
- 列表关键词：租户编码/名称/联系人；矩阵排序 `id DESC`，`size` 上限 100。

### 2.2 权限点 `/system/permissions`（扩展 `PermissionAdminController` / `PermissionAdminService`）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/system/permissions?module=` | `system:permission:list` | 现有按模块排序列表（角色分配复用） |
| GET | `/system/permissions/{id}` | `system:permission:list` | 详情 |
| POST | `/system/permissions` | `system:permission:create` | 新增：`permissionCode` 必须 `module:resource:action` 小写 3 段；module/resource/action 自动拆分；名称/描述/状态 |
| PUT | `/system/permissions/{id}` | `system:permission:update` | 改名称/描述/状态（**权限码不可改**） |
| DELETE | `/system/permissions/{id}` | `system:permission:delete` | 删除未用权限点：硬删 role_permission 授权、逻辑删权限；被菜单引用的权限拒绝删除（保护内置） |

- 权限 CRUD 变更在 `@PreAuthorize` 之外同样要求 `tenantId==1 && SUPER_ADMIN`（service 层 guard）；`list` 保留给角色分配页用，仅按已有权限码控制。
- **缓存失效**：`RbacRelationMapper.selectUserIdsByPermission` 查受影响用户 → 更新/删除调用 `PermissionService.evictUserPermissionsAfterCommit(tenantId, userIds)`（清 L1 + Redis，afterCommit）。create 没有持有者，无需失效；assign 仍由既有 `RoleAdminService` evict。
- 新增 `RbacRelationMapper.deleteRolePermissionsByPermission`、`SysPermissionMapper.countByCodeIncludingDeleted*`、`countMenuReferences`。
- `permissionCode` 创建后不可改：`@PreAuthorize` 字符串与 `sys_menu.permission_code` 直接引用它。删除新增权限点后可重新创建；已删除旧码因唯一键（含已删除行）只能用其它码。
- 删除被 `sys_menu.permission_code` 引用的权限点返回 400「权限点已被菜单引用，不能删除」。
- `@AuditLog`：permission-create / permission-update / permission-delete。

### 2.3 权限/菜单前后对比

| 指标 | Stage 15-1 后 | Stage 15-2 后 | 变化 |
| --- | ---: | ---: | ---: |
| admin `/auth/me` 节点 | 147 | 155 | +8（2 C + 6 F） |
| ├ C | 37 | **39** | +2（1003, 1026） |
| ├ M | 10 | 10 | 0 |
| └ F | 100 | 106 | +6 |
| `/auth/me` 权限 | 178 | 178 | 0 |
| `sys_menu` 总行数 | 173 | 173 | 0 |
| `sys_menu.visible=1`（含 9 个已删行） | 54 | 56 | +2 |
| `sys_role_menu` active（全角色） | 173 | 181 | +8 |
| role1 SUPER_ADMIN role_menu active | 147 | **155** | +8 |
| `sys_permission` active | 178 | 178 | 0 |
| role1 role_permission | 178 | 178 | 0 |
| `tenant_package` dict data | — | 3 | 新增 |

`/auth/me` 根菜单仍 11；`1115 平台扩展` 仍为空的已授权 M 节点，前端 `visibleChildren.length===0` 不渲染；侧边栏 System 展开后可见 租户管理/权限点管理，且已无 平台扩展。

## 3. 前端

- [`frontend/src/views/system/tenant/index.vue`](../frontend/src/views/system/tenant/index.vue)：
  - `ProTable` 分页（keyword / status / packageCode 筛选）；`EditDialog` 新建/编辑；`DictSelect`（`tenant_status` + `tenant_package`）；`DictTag`。
  - 表格列：租户编码/名称/套餐/状态/用户数配额/到期/联系人/电话/创建时间；操作：编辑、启停、销毁（默认租户隐藏销毁与停用）。
  - 新建 dialog 含初始管理员账号/密码/昵称；编辑 dialog 读取详情并禁用租户编码，含配额、到期、套餐、状态。
  - 销毁弹窗（必填原因）调用既有 V14 `POST /system/tenants/{id}/purge`。
- [`frontend/src/views/system/permission/index.vue`](../frontend/src/views/system/permission/index.vue)：
  - 按 `module` 分组的 `el-table` 列表（模块名 + 数量 badge）；关键字/模块筛选；新增/编辑 `EditDialog`；状态 `DictSelect` + `DictTag`；删除二次确认。
  - 权限码在新增时校验三段式，编辑时禁用（权限码不可改）；新增后清筛选并刷新（可在角色管理中分配）；删除/状态变更依赖后端缓存失效。
  - 页面提示 + 摘要（总权限点数 / 模块数）。
- API/类型：[`api/system.ts`](../frontend/src/api/system.ts) 新增 `listTenants / getTenant / createTenant / updateTenant / updateTenantStatus / purgeTenant`、`getPermission / createPermission / updatePermission / deletePermission` 与 `types/system.ts` 对应类型。
- 旧路由：`frontend/src/router/legacyRedirects.ts` 移除 Stage 15-1 的 `/system/tenant`、`/system/permission` 两条 dashboard 兜底（现在由动态菜单真实页面承接）；保留 3 条 extend 旧书签 redirect。
- 单测：`src/views/system/tenant/__tests__/TenantView.spec.ts`（4）、`src/views/system/permission/__tests__/PermissionView.spec.ts`（3）+ 更新 `legacyRedirects.spec.ts`。
- E2E：`e2e/specs/stage15b-tenant-permission.spec.ts`（旧 stage15a spec 由本文件替代）：`/auth/me` 39 C、39 页面可达、3 条 extend redirect、真实 API 新建租户可登录、权限点 role 分配 + 状态变更缓存失效。

## 4. 验证（实际执行）

1. **Flyway**：重启 admin-api 应用 V16：日志 `Migrating schema ... to version "16 - tenant permission management"` → `Successfully applied 1 migration ... now at version v16`；`flyway_schema_history` version=16 success=1（`Successfully validated 16 migrations`）。
2. **admin 重新登录**（真实 captcha → login）：`/auth/me` C=39、节点 155、权限 178；1003/1026 在树中，1116/1117/1122 不在；39/39 `componentPath` 对应 `.vue` 存在。
3. **Playwright 真实栈**：39 个 C 路由逐页 `goto`，均无 `.placeholder-page`、0 pageerror；`/system/tenant` 渲染 `tenant-page`，`/system/permission` 渲染 `permission-page`；3 条 extend 旧书签均跳转成功。证据 `browser-verification.json` + 截图：`after-login-sidebar.png`、`tenant-page.png`、`permission-page.png`、`redirect-{openplatform,knowledge,search}.png`。
4. **Stage15b 集成测试**（H2 真实 MockMvc）：`Stage15bTenantPermissionIntegrationTests` **4/4** —— 租户 CRUD/分页/详情/重复码/编辑配额+到期/停用+过期登录被拒/启用恢复/默认租户不可 purge/不可停用/新租户 purge 归档；新租户管理员登录后角色 TENANT_ADMIN + 工作台 + dashboard:overview:view；仅授予 tenant 权限的非 SUPER_ADMIN 请求 403（service guard）+ 未认证 401；权限点 CRUD、role 可分配、状态更新/删除后同一用户 token 的 `/auth/me` 权限即时变化、被菜单引用的权限不可删。
5. **后端全量**：`mvn -B -ntp -f backend/pom.xml spotless:check verify` → BUILD SUCCESS，surefire **142 tests / 0 failures / 0 errors / 0 skipped**（Stage 14 基线 138 + 4 新）。H2 test-schema 补：`sys_tenant` 6 字段 + package_code、`tenant_package` 字典、此前缺失的 6 个 `system:tenant/*` / `system:permission/*` 权限 seed（真实库 V4 已有）。
6. **前端全量**：`pnpm lint` / `format:check` / `build` exit 0；`pnpm test` → **37 files / 157 tests passed**（Stage 15-1 35/150 + 2 files/7 tests）。
7. **E2E 全量**：设置 `E2E_MYSQL_*` 后 `playwright test` → **10 passed (50.7s)**：原有 auth/billing/crm-report/tenant-isolation/ui-smoke/workflow-form + Stage15b 3 条。首次未设 `E2E_MYSQL_*` 时 tenant-isolation 1 skipped；已补环境重跑 10/10。

## 5. 边界/未做（如实）

- **新租户默认只有工作台**：只 bootstrap `TENANT_ADMIN` + `dashboard:overview:view` + 一个工作台菜单；不复制平台 178 权限/164 菜单的租户级目录（租户权限/菜单是独立 tenant_id 行）。如果新租户需要完整系统管理页面，后续需要租户初始化模板或克隆目录；当前不伪造。
- `max_user_count` 是管理字段（0=不限）并在列表显示 `userCount / max`，**未在用户创建/登录路径做配额强拦截**；`expire_at` 与 status 已由既有登录查询强制生效。
- `package_code` 是租户展示/管理套餐字典，不是 billing_plan 订阅套餐，不联动计费。
- `permissionCode` 创建后不可修改（因 `@PreAuthorize` 与菜单引用）；删除被菜单引用的权限被拒；新增后角色立即可以分配，状态变更/删除已 evict（create 无持有者无需 evict）。
- 已有 `1115 平台扩展` 空目录仍留在 auth/me（本次未删 M 节点，`visibleChildren.length===0` 自动不显示）。
- 权限点列表为前端加载全量后在浏览器内按模块分组/筛选（178 条，无分页）；与既有 `listPermissions` 契约一致。
- E2E 产生并清理的数据：租户 purge 后归档记录（`sys_tenant_archive`，stage15b E2E 生产/测试环境残留）以及 API 逻辑删除的 `s15b_*` 用户/权限/角色行（deleted=1）；本地 dev DB 保留，不影响当前菜单/权限计数（active 仍 178/155）。
