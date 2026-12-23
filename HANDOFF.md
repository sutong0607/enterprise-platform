# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-23（Asia/Shanghai）
> 当前阶段：Stage 4 · RBAC / 组织 / 菜单 / 数据权限 ✅；下一步：Stage 5 · 前端骨架与权限接入

## 阶段进度表（唯一事实来源：[docs/STAGES.md](./docs/STAGES.md)）

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 约束初始化 + 仓库骨架 | ✅ |
| Stage 1 | 数据库与 Flyway | ✅ |
| Stage 2 | 公共基础设施 | ✅ |
| Stage 3 | 认证授权 | ✅ |
| Stage 4 | RBAC/组织/菜单/数据权限 | ✅ |
| Stage 5 | 前端骨架与权限接入 | ⬜ |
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

## 下一步：Stage 5 · 前端骨架与权限接入

Stage 5 目标：可登录、动态路由、按钮级权限、统一请求层；详见 `docs/STAGES.md` Stage 5。准备项：

1. 从干净的 `main` 新建 `stage-5`；先读 HANDOFF 与 STAGES.md Stage 5，输出 ≤10 步计划。
2. 登录使用 `POST /auth/login`（可选 `tenantCode`；省略时后端使用 `default` 租户），`data` 含
   `accessToken/refreshToken/tokenType/expiresIn/user/permissions`。**accessToken 仅放 Pinia 内存，禁止 localStorage/sessionStorage**；
   刷新按 Stage 5 安全方案处理，不要泄漏或记录 token。刷新用 `POST /auth/refresh`（Refresh 一次性轮换），登出用
   `POST /auth/logout`（Bearer + 可选 `{refreshToken}`）。
3. 请求层：统一解包 `Result{code,message,data,traceId}`；401 自动 refresh 一次并重试（旧 refresh 会失效）；403/500/刷新失败跳登录/错误页。
   `Long` 字段在 HTTP JSON 中可能是字符串（Stage 2 Jackson 配置），不要把 id 强转 number。
4. 权限/菜单：`GET /auth/me` 的 `menus` 是角色菜单 + 权限码双过滤后的树（M/C/F；F 节点 `permissionCode` 和 `perms` 都有）；
   动态路由、按钮 `v-auth/<Auth>` 都应以 `permissions`（权限码列表，如 `system:user:list`）和菜单 `perms` 为准。
   `/auth/me` 的 `roles` 含角色码（SUPER_ADMIN 等）；`user` 永不含密码。
5. 管理 API 已存在（路径与权限矩阵见 `docs/permission-matrix.md`）：部门/用户/角色/菜单/权限；后端 `@PreAuthorize` 使用
   **种子真实码 `system:user:list` 等（不是 `sys:user:list`）**。不要在前端绕过权限；新增菜单/权限分配需显式调用。
6. 数据范围边界：`@DataScope` 目前只接在 `crm_customer` 的 `/test/data-scope/customers` demo（`platform.test.enabled` 控制）；
   `/system/users` 等管理列表尚未按 dataScope 过滤，只有 `@PreAuthorize` + tenant 归属校验。Stage 5 前端展示不可把 demo 的
   范围行为假定为管理列表行为。Stage 6 若要管理列表数据范围，需在对应查询服务接 `@DataScope` + `DataScopeCriteria`。
7. 保护 Stage 4 基线：**52 tests**（32 既有 + 11 Stage4 集成 + 9 数据范围单元）全绿；`/placeholder` 无 token 401；`/test/**` 仅开关开启；
   测试 profile 的 H2 表/种子包括 `sys_tenant/sys_dept/sys_role_dept/crm_customer` 等扩展。不要破坏 `/auth/*` 旧字段。
8. PASS 后更新 HANDOFF，commit → `--no-ff` 合并 `main` → tag `stage-5-done`。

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
