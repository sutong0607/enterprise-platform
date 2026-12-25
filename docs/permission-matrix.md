# 权限矩阵 · Stage 4（RBAC / 组织 / 菜单 / 数据范围）

> 基准日期：2026-12-23（Asia/Shanghai）；Stage 6 更新：2026-12-24；Stage 7 更新：2026-12-24；Stage 8 更新：2026-12-24；Stage 9 更新：2026-12-24；Stage 11 更新：2026-12-25（Asia/Shanghai）。权限、菜单与角色的**唯一数据库来源**分别是
> `sys_permission`、`sys_menu` / `sys_role_menu`、`sys_role` / `sys_user_role` / `sys_role_permission`。
> 本文档是设计基线，不替代数据库。
>
> 注意：任务说明中的 `sys:user:list` 等是前缀简称；**V4 种子里的真实权限码是 `system:user:list`**。
> Stage 4 全部 `@PreAuthorize` 都使用种子里已有的 `system:*` 码，没有杜撰权限码。
>
> **Stage 15-1 更新（2026-12-25）**：V15 将 5 个旧占位菜单（1003/1026/1116/1117/1122）设 `visible=0` 并移除其在 `sys_role_menu` 的授权行；`search:global:query`（5109）、`openplatform:*`（5110–5113）、`knowledge:document:*`（5115–5118）共 9 条权限保留且授权不改，仅在 `sys_permission.description` 标 `DEPRECATED`。新功能请使用 `search:global:use` / `open:*` / `kb:*`。详见 `docs/stage15a-placeholder-cleanup.md`。
>
> **Stage 15-2 更新（2026-12-25）**：V16 恢复 1003 租户管理 / 1026 权限点管理（`visible=1` + SUPER_ADMIN 8 行 role_menu 授权）并落地真实页面；1116/1117/1122 仍隐藏。新增 `/system/tenants` 与 `/system/permissions` CRUD，**不新增权限码**（复用 V4 已有 `system:tenant:list/create/update/delete`、`system:permission:list/create/update/delete`）；`sys_tenant` 加 `package_code` + `tenant_package` 字典。详见 §16 与 `docs/stage15b-tenant-permission.md`。

## 1. 角色 × 权限点 × 数据范围（总览）

`data_scope` 以本次 Stage 4 契约为准（Flyway V5 已修正 DDL 注释与 `data_scope` 字典标签）：

| 值 | DataScopeType | 含义 | 行过滤规则（适用于被 `@DataScope` 标注的查询/按 id 修改） |
| --- | --- | --- | --- |
| 1 | ALL | 全部 | 不追加数据范围条件（跳过） |
| 2 | DEPT | 本部门 | `dept_id = 当前用户的 sys_user.dept_id` |
| 3 | DEPT_AND_CHILDREN | 本部门及下级 | 先按当前部门 `path` 的 `path LIKE '{path}%'` 查子树部门 id，再 `dept_id IN (subtree ids)` |
| 4 | SELF | 本人 | `created_by = 当前 SecurityContext userId` |
| 5 | CUSTOM | 自定义部门集合 | `dept_id IN (该用户所有 data_scope=5 的启用角色在 sys_role_dept 中配置的 dept_id 并集)` |

- **默认最小**：没有启用角色/无有效 data_scope → `SELF`；角色不传 `dataScope` 新建 → `data_scope=4 (SELF)`。
- **多角色**：按最宽原则 `ALL > DEPT_AND_CHILDREN > CUSTOM > DEPT > SELF`（`DataScopePolicy`）。当前验收用例均为单角色。
- **空集合/无部门**：`deptId` 为空或部门集合为空时生成 `1 = 0`（宁可无数据，不越权）；无 `DataScopeContext` 同样拒绝全部。
- **先租户后数据范围**：`TenantLineInnerInterceptor` 仍先为 SQL 追加 `tenant_id` 条件，Mapper 层
  `QueryWrapper` 再注入以上行过滤条件；数据范围条件不会替代租户隔离。

实际角色行为：

| 角色 / 类别 | 来源 | data_scope | 权限点 | 菜单 |
| --- | --- | --- | --- | --- |
| `SUPER_ADMIN` | V4 种子 + V6/V7/V9/V10/V11 追加 | `1` ALL | 138 / 138 全部权限（含 43 个 `system:*`、20 个 `ops:*`、7 个 `form:*`、15 个 `workflow:*`、22 个 `crm:*`、20 个 `rpt:*`） | 全部 149 个有效菜单节点 |
| 新建角色（不传 dataScope，不配授权） | `POST /system/roles` 默认 | `4` SELF | 0（需显式调用授权接口） | 0（需显式分配菜单） |
| Stage 4 数据范围验收角色（`S4RT-*_SCOPE_{ALL,DEPT,CHILD,SELF,CUSTOM}`） | 验收 API 创建，仅 demo 登录用 | 1 / 2 / 3 / 4 / 5 | 0（demo 接口仅要求 authenticated）；用于证明结果集差异 | 无需菜单 |
| Stage 4 授权缓存验收角色（`S4RT-*_GRANT`） | 验收 API 创建 | `4` SELF | 初始 0；grant 后 `system:user:list`，revoke 后回到 0 | 无 |
| Stage 6 用户列表数据范围验收角色（`S6E2E_*_SCOPE_{DEPT,CHILD,SELF,CUSTOM}`） | 验收 API 创建，仅数据范围验证用 | 2 / 3 / 4 / 5 | 基础：`dashboard:overview:view`、`system:user:list`、`system:dictdata:list`（SELF 另 + `system:user:create`） | 1001 工作台 / 1002 系统管理 / 1007 用户管理 |

> 表中 `S4RT-*`、`S6E2E_*` 是本地验收留下的演示角色（`platform.test.enabled=false` 时不提供 demo 接口）。角色模板不是种子；
> 是否保留、改名或清理由本地环境决定。

## 2. 建议角色模板（非种子，供后续阶段参考）

> **边界提醒（Stage 6 更新）**：`@DataScope` 目前只接入两处：
> ① `DataScopeDemoService` 的 `crm_customer` demo 列表/按 id 查询/修改；
> ② `/system/users` 的 **`list()` 列表**（`UserAdminService.list` 使用 `@DataScope` + `DataScopeCriteria`，
> 以 `sys_user.dept_id` 做 DEPT / DEPT_AND_CHILDREN / CUSTOM 过滤；ALL 不追加；SELF 沿用既有 `created_by = 当前用户`
> 语义）。`/system/depts`、`/system/roles`、`/system/menus`、字典/参数/日志等管理列表仍是 `@PreAuthorize` + 显式
> `tenant_id` 归属校验，**不做 dataScope 过滤**；不要误读为其他列表也按部门过滤。
>
> 打开含 `DictSelect` / `DictTag` 的页面需要 `system:dictdata:list`（V6 新增）以调用
> `GET /system/dicts/options/{dictType}`；否则字典下拉为空且该接口返回 403。

| 角色模板 | data_scope | 建议权限点 | 说明 |
| --- | --- | --- | --- |
| 租户管理员 | 1 ALL | 全部 43 个 `system:*` + `dashboard:overview:view` | 本租户管理全权；不要给租户外权限 |
| 部门主管 | 3 DEPT_AND_CHILDREN | `dashboard:overview:view`、`system:user:list/create/update/reset`、`system:dictdata:list`、`system:dept:list`、`system:role:list`、`system:menu:list` | 不授用户删除、角色授权、菜单/权限维护；**只有 `/system/users` 列表按 dataScope 过滤，其他管理列表仍不做数据范围过滤**；`system:dictdata:list` 用于页面字典下拉/标签 |
| 普通员工 | 4 SELF | `dashboard:overview:view` + 后续业务模块只读码 | 不授任何 `system:*` 管理码；新角色默认最小 |
| 新建角色（默认） | 4 SELF | 无 | 创建后必须显式分配菜单/权限码；无角色数据则只能看本人自己的 `@DataScope` 数据 |

## 3. Stage 4 / 6 管理权限点矩阵

每个被保护接口的 `@PreAuthorize` 均要求下表中**完全一致**的 authority 字符串；菜单可见性还需要同时有
`sys_role_menu` 行以及该菜单的 `permission_code`（菜单 F 节点响应同时含 `permissionCode` 与 `perms` 别名）。

| 管理能力 | 权限点 | SUPER_ADMIN | 部门主管模板（建议） | 普通员工模板（建议） | 新建角色默认 |
| --- | --- | --- | --- | --- | --- |
| 用户列表/详情 | `system:user:list` | ✅ | ✅ | — | — |
| 用户新增/角色绑定 | `system:user:create` | ✅ | ✅ | — | — |
| 用户修改/启禁用/角色绑定 | `system:user:update` | ✅ | ✅ | — | — |
| 用户删除 | `system:user:delete` | ✅ | — | — | — |
| 用户重置密码 | `system:user:reset` | ✅ | ✅ | — | — |
| 角色列表/详情 | `system:role:list` | ✅ | ✅ | — | — |
| 角色新增 | `system:role:create` | ✅ | — | — | — |
| 角色修改/dataScope | `system:role:update` | ✅ | — | — | — |
| 角色删除 | `system:role:delete` | ✅ | — | — | — |
| 角色菜单/权限/自定义部门分配 | `system:role:assign` | ✅ | — | — | — |
| 菜单树/详情 | `system:menu:list` | ✅ | ✅ | — | — |
| 菜单新增 | `system:menu:create` | ✅ | — | — | — |
| 菜单修改 | `system:menu:update` | ✅ | — | — | — |
| 菜单删除 | `system:menu:delete` | ✅ | — | — | — |
| 部门树 | `system:dept:list` | ✅ | ✅ | — | — |
| 部门新增 | `system:dept:create` | ✅ | — | — | — |
| 部门修改/移动 path | `system:dept:update` | ✅ | — | — | — |
| 部门删除 | `system:dept:delete` | ✅ | — | — | — |
| 权限点列表/按模块查询 | `system:permission:list` | ✅ | — | — | — |
| 字典类型查看/新增/修改/删除 | `system:dict:list`、`system:dict:create`、`system:dict:update`、`system:dict:delete` | ✅ | — | — | — |
| 字典数据查看 | `system:dictdata:list` | ✅ | ✅ | — | — |
| 字典数据新增/修改/删除 | `system:dictdata:create`、`system:dictdata:update`、`system:dictdata:delete` | ✅ | — | — | — |
| 参数配置查看/新增/修改/删除 | `system:config:list`、`system:config:create`、`system:config:update`、`system:config:delete` | ✅ | — | — | — |
| 审计日志查询 | `system:audit:list` | ✅ | — | — | — |
| 登录日志查询 | `system:loginlog:list` | ✅ | — | — | — |
| 审计/登录日志导出（Stage 7 已实现，同步流式 XLSX） | `system:audit:export`、`system:loginlog:export` | ✅ | — | — | — |
| 文件管理查看/上传/下载/删除（Stage 7） | `ops:file:list`、`ops:file:upload`、`ops:file:download`、`ops:file:delete` | ✅ | — | — | — |
| 文件回收站恢复/彻底删除（Stage 7 V7 新） | `ops:file:restore`、`ops:file:purge` | ✅ | — | — | — |
| 消息通知查看/发送/标记已读（Stage 7） | `ops:notification:list`、`ops:notification:send`、`ops:notification:read` | ✅ | — | — | — |
| 通知设置页（Stage 7 V7 新） | `ops:notification:settings` | ✅ | — | — | — |
| 通知模板查看/新增/修改/删除（Stage 7） | `ops:template:list`、`ops:template:create`、`ops:template:update`、`ops:template:delete` | ✅ | — | — | — |
| 定时任务查看/新增/修改/删除/执行/日志（Stage 7） | `ops:job:list`、`ops:job:create`、`ops:job:update`、`ops:job:delete`、`ops:job:execute`、`ops:job:log` | ✅ | — | — | — |

接口与权限点对应：

| 方法与路径 | 权限点（方法级 @PreAuthorize） |
| --- | --- |
| `GET /system/depts` | `system:dept:list` |
| `POST /system/depts` | `system:dept:create` |
| `PUT /system/depts/{id}` | `system:dept:update` |
| `DELETE /system/depts/{id}` | `system:dept:delete` |
| `GET /system/users`, `GET /system/users/{id}` | `system:user:list` |
| `POST /system/users` | `system:user:create` |
| `PUT /system/users/{id}`, `PUT /system/users/{id}/status` | `system:user:update` |
| `DELETE /system/users/{id}` | `system:user:delete` |
| `POST /system/users/{id}/reset-password` | `system:user:reset` |
| `GET /system/roles`, `GET /system/roles/{id}` | `system:role:list` |
| `POST /system/roles` | `system:role:create` |
| `PUT /system/roles/{id}` | `system:role:update` |
| `DELETE /system/roles/{id}` | `system:role:delete` |
| `PUT /system/roles/{id}/assign|menus|permissions|depts` | `system:role:assign` |
| `GET /system/menus` | `system:menu:list` |
| `POST /system/menus` | `system:menu:create` |
| `PUT /system/menus/{id}` | `system:menu:update` |
| `DELETE /system/menus/{id}` | `system:menu:delete` |
| `GET /system/permissions?module=...` | `system:permission:list` |
| `GET /system/dicts/types`, `GET /system/dicts/types/{id}` | `system:dict:list` |
| `POST /system/dicts/types` | `system:dict:create` |
| `PUT /system/dicts/types/{id}` | `system:dict:update` |
| `DELETE /system/dicts/types/{id}` | `system:dict:delete` |
| `GET /system/dicts/data`, `GET /system/dicts/data/{id}` | `system:dictdata:list` |
| `GET /system/dicts/options/{dictType}`（启用项，DictSelect） | `system:dictdata:list` |
| `POST /system/dicts/data` | `system:dictdata:create` |
| `PUT /system/dicts/data/{id}` | `system:dictdata:update` |
| `DELETE /system/dicts/data/{id}` | `system:dictdata:delete` |
| `GET /system/configs`, `GET /system/configs/{id}` | `system:config:list` |
| `POST /system/configs` | `system:config:create` |
| `PUT /system/configs/{id}` | `system:config:update` |
| `DELETE /system/configs/{id}` | `system:config:delete` |
| `GET /system/audit-logs`（分页/筛选/排序，只读） | `system:audit:list` |
| `GET /system/login-logs`（分页/筛选/排序，只读） | `system:loginlog:list` |
| `GET|POST /test/data-scope/customers`, `GET|PUT /test/data-scope/customers/{id}` | 仅 `isAuthenticated()`（`platform.test.enabled=true` 才注册；用于验证 dataScope，不是正式业务接口） |

## 4. 动态菜单与按钮权限

- `/auth/me` 返回的菜单树来自 `sys_menu`，先按当前用户启用角色在 `sys_role_menu` 中授权，再要求：
  **菜单 `permission_code IS NULL` 或该用户权限码集合包含它**；否则节点被移除。角色被停用/逻辑删除时其菜单不返回。
- 节点字段：`id,parentId,menuName,menuType,routePath,componentPath,icon,permissionCode,perms,sortNo,visible,children`。
  `F` 按钮节点沿用 `permissionCode`（旧契约）并新增 `perms` 别名；`/system/menus` 额外返回 `redirect,status`。
- 角色分配菜单使用 `PUT /system/roles/{id}/menus` 或 `/assign` 的 `menuIds`；菜单与权限**分别**分配，若只给菜单
  不给 `sys_role_permission` 中对应权限码，带该权限码的菜单/按钮不会出现在 `/auth/me`（已有集成测试覆盖）。
- `SUPER_ADMIN` 的 **149 个有效菜单 / 138 个权限**来自 V4 种子 + V6/V7/V9/V10/V11 追加（V6 新增 4 个 `system:dictdata:*` 权限与 3 个字典项 F 菜单；V7 新增 3 个 `ops` 权限与 3 个菜单：1129 通知设置 C、1130/1131 文件恢复/彻底删 F；V9 新增 3 个权限（`form:instance:list`、`form:instance:detail`、`workflow:task:editform`）与 3 个菜单：1132 表单实例 C、1133 详情 F、1134 修改表单 F；V10 新增 4 个 `crm:*` 权限与 6 个 CRM 菜单；**V11 把 V4 的 14 个 `report:*` 重命名为 `rpt:*`，新增 6 个 `rpt:*` 权限与 9 个报表菜单**）；`/auth/me` 的 role_menu → permission_code 双过滤对它的全量
  权限成立（`sys_menu` deleted=0 计 149；表内总行 158，另 9 个是 Stage 4–6 验收的软删菜单）。`/system/roles/{id}` 详情返回 `menuIds`、`permissionIds`、`deptIds`，用于前端权限树回显。

## 5. 缓存失效与租户校验

- `PermissionService.evictUserPermissions(tenantId,userId)` 删除 Redis `auth:perm:{tenantId}:{userId}`。
- Stage 4 服务使用 `evictUserPermissionsAfterCommit(tenantId, userIds)`：先确认受影响用户，在 `@Transactional`
  提交后逐个调用上面的删除；没有事务时立即删除。角色更新/删除/菜单/权限/部门分配、用户创建/更新/删除/状态/
  角色绑定都会调用；这是“角色/用户角色/角色权限变更后生效”的 Hook。
- `JwtAuthenticationFilter` 每请求按 `(tenantId,userId)` 查一次 `sys_user`（存在且启用）并重新从 `PermissionService`
  取权限；因此用户被禁用/删除后旧 Access Token 也不能继续访问，权限变更在提交后下一次请求即生效。
- 所有管理 service 的按 id 查询均是 `WHERE tenant_id = 当前租户 AND id = ?`（BaseMapper 租户插件 + 显式 tenant 条件）；
  关系分配/删除 SQL 也都显式带 `tenant_id`，并使用 `@InterceptorIgnore(tenantLine="true")` 避免依赖未登录时的上下文。
  跨租户读取/修改返回 404（不暴露对方资源是否存在）；`RbacRelationMapper` 关系表使用硬删除替换，规避 Stage 1
  唯一键不含 `deleted` 的冲突。
- `sys_user` 已有 `UNIQUE (tenant_id, username)`（Stage 1 的 `uk_user_tenant_username`）；本阶段未新增重复约束，
  并在登录查询/测试中按 `(tenant_id, username)` 使用它。

## 6. 完整权限点清单（138 个，按 module）

> `SUPER_ADMIN` 拥有下表全部；其他角色只应通过 `/system/roles/{id}/permissions` 显式授予。权限码格式始终
> `module:resource:action`。Stage 4 基线 118 个；Stage 6 V6 新增 4 个 `system:dictdata:*`（122）；Stage 7 V7 新增 3 个：`ops:file:restore`、`ops:file:purge`、`ops:notification:settings`（125）；**Stage 9 V9 新增 3 个：`form:instance:list`、`form:instance:detail`、`workflow:task:editform`（128）**；**Stage 10 V10 新增 4 个 crm 权限：`crm:customer:import`、`crm:customer:transfer`、`crm:opportunity:stage`、`crm:opportunity:approval`（132）**；**Stage 11 V11 将 V4 的 14 个 `report:*` 占位码统一重命名为 `rpt:*`，并新增 6 个 `rpt:*` 能力权限（138）**，均授予 `SUPER_ADMIN`。

| module | 数量 | 权限码 |
| --- | --- | --- |
| billing | 1 | `billing:bill:list` |
| crm | 22 | `crm:contact:create`, `crm:contact:delete`, `crm:contact:list`, `crm:contact:update`, `crm:customer:assign`, `crm:customer:create`, `crm:customer:delete`, `crm:customer:export`, `crm:customer:import`, `crm:customer:list`, `crm:customer:transfer`, `crm:customer:update`, `crm:followup:create`, `crm:followup:delete`, `crm:followup:list`, `crm:followup:update`, `crm:opportunity:approval`, `crm:opportunity:create`, `crm:opportunity:delete`, `crm:opportunity:list`, `crm:opportunity:stage`, `crm:opportunity:update` |
| dashboard | 1 | `dashboard:overview:view` |
| form | 7 | `form:definition:create`, `form:definition:delete`, `form:definition:list`, `form:definition:publish`, `form:definition:update`, `form:instance:detail`, `form:instance:list` |
| knowledge | 4 | `knowledge:document:create`, `knowledge:document:delete`, `knowledge:document:list`, `knowledge:document:update` |
| openplatform | 4 | `openplatform:app:create`, `openplatform:app:delete`, `openplatform:app:list`, `openplatform:app:update` |
| ops | 20 | `ops:file:delete`, `ops:file:download`, `ops:file:list`, `ops:file:purge`, `ops:file:restore`, `ops:file:upload`, `ops:job:create`, `ops:job:delete`, `ops:job:execute`, `ops:job:list`, `ops:job:log`, `ops:job:update`, `ops:notification:list`, `ops:notification:read`, `ops:notification:send`, `ops:notification:settings`, `ops:template:create`, `ops:template:delete`, `ops:template:list`, `ops:template:update` |
| report | 20 | `rpt:dashboard:create`, `rpt:dashboard:delete`, `rpt:dashboard:list`, `rpt:dashboard:publish`, `rpt:dashboard:share`, `rpt:dashboard:update`, `rpt:dashboard:view`, `rpt:dataset:create`, `rpt:dataset:delete`, `rpt:dataset:execute`, `rpt:dataset:list`, `rpt:dataset:rule`, `rpt:dataset:update`, `rpt:export:excel`, `rpt:export:pdf`, `rpt:subscription:create`, `rpt:subscription:delete`, `rpt:subscription:list`, `rpt:subscription:run`, `rpt:subscription:update` |
| search | 1 | `search:global:query` |
| system | 43 | `system:audit:export`, `system:audit:list`, `system:config:create`, `system:config:delete`, `system:config:list`, `system:config:update`, `system:dept:create`, `system:dept:delete`, `system:dept:list`, `system:dept:update`, `system:dict:create`, `system:dict:delete`, `system:dict:list`, `system:dict:update`, `system:dictdata:create`, `system:dictdata:delete`, `system:dictdata:list`, `system:dictdata:update`, `system:loginlog:export`, `system:loginlog:list`, `system:menu:create`, `system:menu:delete`, `system:menu:list`, `system:menu:update`, `system:permission:create`, `system:permission:delete`, `system:permission:list`, `system:permission:update`, `system:role:assign`, `system:role:create`, `system:role:delete`, `system:role:list`, `system:role:update`, `system:tenant:create`, `system:tenant:delete`, `system:tenant:list`, `system:tenant:update`, `system:user:create`, `system:user:delete`, `system:user:export`, `system:user:list`, `system:user:reset`, `system:user:update` |
| workflow | 15 | `workflow:definition:create`, `workflow:definition:delete`, `workflow:definition:list`, `workflow:definition:publish`, `workflow:definition:update`, `workflow:instance:cancel`, `workflow:instance:list`, `workflow:instance:start`, `workflow:task:addsign`, `workflow:task:approve`, `workflow:task:editform`, `workflow:task:list`, `workflow:task:reject`, `workflow:task:transfer`, `workflow:task:withdraw` |

## 7. 验收对照

| # | 验收 | 证据（详见 HANDOFF Stage 4） |
| --- | --- | --- |
| 1 | 两角色 `/auth/me` 菜单树不同 | `Stage4RbacIntegrationTests.roleMenuAssignmentProducesDifferentMenuTreesAndPermissionSets`；真实 MySQL 角色 A/B PASS |
| 2 | 无权限角色调 `@PreAuthorize` 接口 403 标准 Result | `noPermissionRoleGets403StandardResult`；真实 MySQL F2 PASS |
| 3 | 不同 dataScope 角色查同一 demo 列表 → 范围不同 | 真实 MySQL：ALL=4、DEPT=2、DEPT_AND_CHILDREN=3、SELF=1、CUSTOM=2；`roleDataScopesProduceDifferentCustomerResultSets` |
| 4 | 跨租户 A token 访问 B 资源 id → 403/404 | H2：`crossTenantReadAndUpdateAreDenied`（GET/PUT 均 404，数据未变） |
| 5 | 越权修改非本人/非本部门 → 被拒 | `outOfScopeUpdatesAreRejectedAndDataStaysUnchanged`（两个 404 场景）；真实 MySQL F5 PASS |
| 6 | 新建角色不配权限 → 只可看本人 SELF | `roleDataScopesProduceDifferentCustomerResultSets` 中默认角色 dataScope=4/权限 0，SELF 只回 C1；真实 MySQL F6 PASS |
| 7 | `mvn test` 全绿 | 52 tests / 0 failures（32 既有 + 11 Stage4 集成 + 9 数据范围单元）；越权相关用例单列：3 个（`noPermissionRoleGets403StandardResult`、`outOfScopeUpdatesAreRejectedAndDataStaysUnchanged`、`crossTenantReadAndUpdateAreDenied`） |
| 8 | 权限矩阵文档 | 本文件 |

**总体：PASS。最小修复清单：无。**


## 8. Stage 6 追加：管理页面与字典/参数/日志接口

- **Flyway V6**（`V6__admin_pages_rbac.sql`）新增 4 个权限点 `system:dictdata:list/create/update/delete`、3 个 F 菜单（1126 字典项新增 / 1127 修改 / 1128 删除，父菜单 1030 字典管理），并向 `SUPER_ADMIN`（role_id=1）授权；同时新增辅助字典 `log_result`（成功/失败）与 `yes_no`（是/否）种子。V1–V5 未改。
- 新接口（全部 `Result` 包装，`@PreAuthorize` + 显式 tenant 归属）：
  - 字典类型：`GET/POST /system/dicts/types`，`GET/PUT/DELETE /system/dicts/types/{id}`（现有 `system:dict:*`）
  - 字典数据：`GET/POST /system/dicts/data`，`GET/PUT/DELETE /system/dicts/data/{id}`、`GET /system/dicts/options/{dictType}`（`system:dictdata:*`；options 仅返回启用项并按 sortNo）
  - 参数配置：`GET/POST /system/configs`，`GET/PUT/DELETE /system/configs/{id}`（`system:config:*`）
  - 审计日志：`GET /system/audit-logs`（`system:audit:list`，只读，分页 + module/username/userId/success/startTime/endTime；导出端点为 Stage 7 的 `GET /system/audit-logs/export`，见 §9）
  - 登录日志：`GET /system/login-logs`（`system:loginlog:list`，只读，分页 + username/userId/success/loginType/startTime/endTime；导出端点为 Stage 7 的 `GET /system/login-logs/export`，见 §9）
  - 列表响应为后端 `PageResult{list,total,page,size}`；`page/size/sortBy/sortOrder` 排序字段有白名单；时间格式 `yyyy-MM-dd HH:mm:ss`。
- **用户列表数据范围（Stage 6 接入）**：`UserAdminService.list()` 加 `@DataScope` 并 `DataScopeCriteria.apply(wrapper)`；`/system/users` 的 **list 是唯一**接入 `@DataScope` 的管理列表，其余列表与 `/system/users/{id}`、写接口仍只有 `@PreAuthorize` + `tenant_id` 归属校验。真实 MySQL 验收（同批用户）：`ALL=21 / DEPT=4 / DEPT_AND_CHILDREN=5 / SELF=1 / CUSTOM=2`。其他管理列表未加 `@DataScope`。
- 前端：8 个 `system/*` 页面（user/dept/role/menu/dict/config/audit/loginlog）已替换 `RoutePlaceholder`；通用组件 `components/{SearchForm,ProTable,EditDialog,DictSelect,DictTag,PermissionTreeSelect,ConfirmDelete,UploadPlaceholder}.vue` 与 `stores/dict.ts`；字典下拉/标签全部来自 `GET /system/dicts/options/{dictType}`，不在页面硬编码枚举。
- 验收：见 [docs/stage6-acceptance.md](./stage6-acceptance.md) 与 `docs/evidence/stage6/`；八项（管理页 CRUD、分页/每页数/列头排序、批量二次确认、字典接口、角色菜单重登、空态/断网重试、无权限按钮隐藏、用户列表数据范围）全部 PASS。
- 测试：后端 **57 tests**（52 基线 + `Stage6AdminApiIntegrationTests` 5 条：字典 CRUD、参数 CRUD/分页排序筛选、审计/登录日志过滤与租户隔离、用户列表五类范围、无权限 403）；前端 **8 files / 48 tests**（40 基线 + ProTable 6 + DictSelect 2）。


## 9. Stage 7 追加：审计导出 / 文件 / 消息 / 调度

- **Flyway V7**（`V7__audit_file_message_job.sql`，真实 MySQL version=7 success=1；V1–V6 未改）：新表 `sys_file_upload`、`sys_notification_preference`；ALTER `sys_notification.link_url`、`sys_job.retry_count/retry_interval_seconds`、`sys_job_log.attempt/retry_of/trigger_type`；新权限 3 个（5123–5125，见 §6 ops 20）、新菜单 3 个（1129–1131，授 SUPER_ADMIN role_menu 129–131 / role_permission 123–125）；字典 `notification_type`（`SYSTEM`/`TODO`/`ANNOUNCEMENT`）；模板与任务种子各 2。
- 有效菜单 `deleted=0` 131（role1 `sys_role_menu` 131）；总权限 125（role1 `sys_role_permission` 125）；`system` 43、`ops` 20、其他不变。数据范围 `@DataScope` 未扩散（仍是 crm demo + `/system/users` 的 list）。
- **审计导出（同步流式）**：`GET /system/audit-logs/export` → `system:audit:export`；`GET /system/login-logs/export` → `system:loginlog:export`；筛选参数与对应 list 相同 + 排序白名单；单次 ≤50,000 行。HTTP 200 返回 XLSX 字节（Content-Type `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`，`Content-Disposition: attachment; filename="audit-logs|login-logs-<时间>.xlsx"`，`Cache-Control: no-store`），**不包 Result**；401/403/400 仍是 Result JSON。`requestParams`/`errorMsg`/`message` 复用 `SensitiveDataMasker.mask`；导出本身 `@AuditLog`。不采用异步任务/下载链接。
- **文件接口权限**：`POST /files/uploads/multipart|direct`、`GET /files/uploads/{id}`、`PUT /files/uploads/{id}/parts/{n}`、`POST /files/uploads/{id}/complete|abort` → `ops:file:upload`；`GET /files`、`/files/trash`、`/files/stats`、`/files/{id}`、`/files/{id}/download`、`/files/{id}/thumbnail` → list/download 各自；`DELETE /files/{id}` → `ops:file:delete`；`POST /files/{id}/restore` → `ops:file:restore`（V7）；`DELETE /files/{id}/purge` → `ops:file:purge`（V7）。
  `GET /files/signed-download` 为 **permitAll + HMAC 签名校验**（`FileUrlSigner`，HMAC-SHA256，签名覆盖 tenantId/fileId/variant/width/height/expires；过期或无效 → 403；`/api` 前缀供前端同源代理）。`GET /files/{id}/download` 返回此短时效 URL（默认 60s）。
- **消息接口权限**：个人 `GET /notifications`、`GET /notifications/unread-count`、`POST /notifications/{id}/read`、`POST /notifications/read-all`、`GET/PUT /notifications/preferences` → **仅登录（self-scope）**；
  `POST /notifications/send` → `ops:notification:send`；`GET /notifications/admin/list` → `ops:notification:list`；`POST /notifications/admin/{id}/read` → `ops:notification:read`；模板 CRUD → `ops:template:list/create/update/delete`；任务 → `ops:job:list/create/update/delete/execute/log`。
  页面：`/ops/file`（component `ops/file/index`）、`/ops/notification`（`ops/notification/index`）、`/ops/template`（`ops/template/index`）、`/ops/job`（`ops/job/index`）、`/ops/notification-settings`（V7 菜单 1129，`ops/notification-settings/index`，需 `ops:notification:settings`）。
- **WebSocket 鉴权**：`/ws/notifications?token=<AccessToken>`（或 Authorization 头）；`JwtHandshakeInterceptor` 复用 `JwtService.parseAccessToken` + `AuthStore.isAccessTokenBlacklisted`；无/非法/过期/黑名单 → HTTP 401，不 upgrade；`SecurityConfig` 仅 permitAll `/ws/**`（认证由 interceptor 完成）。推送默认经 Redis Pub/Sub 频道 `platform:ws:notification`（多实例广播），`@Profile("test")` 用本地 publisher；事件 type = connected/notification/unread/pong。详情见 `docs/stage7-acceptance.md`。
- 轻量调度：`JobScheduler`（单实例无分布式锁；`platform.message.scheduler-enabled` 可关闭），`JobHandlerRegistry` 白名单 `system.heartbeat` / `system.flaky`；`retry_count` 自动重试 + `POST /ops/jobs/logs/{logId}/retry` 手动重试仅失败日志；`trigger_type` MANUAL/SCHEDULE/RETRY、`attempt`、`retry_of`。
- 验收：`docs/stage7-acceptance.md` + `docs/evidence/stage7/`（E 七项全 PASS，58/58 API/WS + 13/13 UI）；后端 71 tests（57+14）、前端 57（48+9）。`@DataScope` 边界未变：文件/通知/模板/任务列表只用 `@PreAuthorize` + tenant 归属。


## 10. Stage 8 追加：审批流引擎（workflow:* 复用，无新增权限/菜单）

- **Flyway V8**（`V8__workflow_engine.sql`，真实 MySQL version=8 success=1；V1–V7 未改）：`wf_def.active_key` + `uk_wf_def_active`；新表 `wf_node_exec`；`wf_task.node_exec_id`；`wf_instance.uk_wf_instance_key_business(tenant_id, def_key, business_key)`；种子 `sys_job` id=3 `workflow.timeout.scan`；字典 `workflow_task_status`（type14/data41–45）。
- **无新增权限点/菜单**：复用 V4 的 14 个 `workflow:*` 权限码与 15 个 workflow 菜单节点（1060–1074），V4 已全部授 `SUPER_ADMIN`。总权限仍 **125**、有效菜单仍 **131**；role1 workflow 权限 14 / workflow 菜单 15。`docs/permission-matrix.md` §6 的 `workflow | 14` 计数不变。
- 权限/接口映射：

| 能力 | 权限点（`@PreAuthorize`） |
| --- | --- |
| 流程定义列表/详情 | `workflow:definition:list` |
| 流程定义新增/修改/删除 | `workflow:definition:create` / `workflow:definition:update` / `workflow:definition:delete` |
| 流程定义发布 **及停用（disable）** | `workflow:definition:publish`（V8 复用，未新增 `workflow:definition:disable`） |
| 流程实例列表/详情 | `workflow:instance:list` |
| 流程实例发起 | `workflow:instance:start` |
| 流程实例撤回（`POST /workflow/instances/{id}/withdraw`） | `workflow:instance:cancel` |
| 我的待办 / 已办 / counts | `workflow:task:list` |
| 任务通过 | `workflow:task:approve` |
| 任务驳回 | `workflow:task:reject` |
| 任务转交 | `workflow:task:transfer` |
| 任务后加签 | `workflow:task:addsign` |
| 任务撤回（`POST /workflow/tasks/{id}/withdraw`，仅发起人） | `workflow:task:withdraw` |

- 归属/范围：所有 `/workflow/**` 接口 `@PreAuthorize` + 租户插件/显式 tenant；按 id 查实例/任务 404 跨租户不泄漏；任务 approve/reject/transfer/add-sign 仅当前 PENDING 任务的 `assignee_id` 可操作（非 assignee 403）；撤回仅发起人（非发起人 403）；`@DataScope` **未使用/未扩散**。
- 完整接口与状态机/DSL/审批人规则文档：[docs/stage8-workflow.md](./stage8-workflow.md)；验收见 [docs/stage8-acceptance.md](./stage8-acceptance.md)（E2E 52/52，UI 13/13，后端 89 / 前端 63 tests）。

## 11. Stage 9 追加：表单引擎（V9 新增 3 权限 / 3 菜单）

- **Flyway V9**（`V9__form_engine.sql`，真实 MySQL version=9 success=1；V1–V8 未改）：`wf_form_def.active_key + uk_wf_form_active`、新表 `form_instance`/`form_instance_field`、`wf_instance.form_key/form_version/form_instance_id + idx`、新字典 `form_instance_status`（type 15/data 46）。首次真实迁移因 utf8mb4 索引（`value_text` 全列）超 3072 字节失败 → 改为前缀 `value_text(191)` 后重跑成功（清理本地失败迁移部分对象与 success=0 history 行；V1–V8 未改）。
- **新权限 3 个**：5126 `form:instance:list`、5127 `form:instance:detail`、5128 `workflow:task:editform`；**新菜单 3 个**：1132 表单实例 C `/form/instance` → `form/instance/index`（父 1075 表单中心、权限 `form:instance:list`）、1133 详情 F（父 1132、`form:instance:detail`）、1134 修改表单 F（父 1069 待办任务、`workflow:task:editform`）；均授 `SUPER_ADMIN`（role_permission 126–128 / role_menu 132–134）。
- **真实库计数**：`sys_permission` **128**（form 7、workflow 15）、有效菜单 **134**；role1 权限 128 / 菜单 134、form 权限 7 / workflow 权限 15。`docs/permission-matrix.md` §6 的 `form | 7`、`workflow | 15` 已同步。
- 权限/接口映射：

| 能力 | 权限点（`@PreAuthorize`） |
| --- | --- |
| 表单定义列表 / 详情 | `form:definition:list`（V4 复用） |
| 表单定义新增 / 修改 / 删除 | `form:definition:create` / `form:definition:update` / `form:definition:delete`（V4 复用） |
| 表单定义发布及停用（disable） | `form:definition:publish`（V4 复用；未新增 disable 权限） |
| 表单实例列表 | `form:instance:list`（V9 新增） |
| 表单实例详情 | `form:instance:detail`（V9 新增） |
| 待办审批中修改表单 `PUT /workflow/tasks/{id}/form-data` | `workflow:task:editform`（V9 新增） |
| 流程定义 / 实例 / 待办原有接口 | 沿用 V4 `workflow:*` 14 个权限码（Total 15 仅多 editform） |

- 归属/范围：`/form/**` 全部 `@PreAuthorize` + 显式 tenant（+ 租户拦截器）；实例列表支持 `mine=true` 仅本人（`created_by`），详情租户内存在性判断；跨租户按 id 404、无权限 403、未认证 401；定义写操作 `@AuditLog(module="form")`、任务改表单 `@AuditLog(module="workflow", action="task-edit-form")`；`@DataScope` **未使用/未扩散**（仍仅 crm demo + `/system/users` list）。
- 完整 schema 规范 / 接口 / 组件 API / 设计器说明见 [docs/stage9-form-engine.md](./stage9-form-engine.md)；验收见 [docs/stage9-acceptance.md](./stage9-acceptance.md)（API E2E 76/76、UI 30/30、后端 95 tests、前端 15 files/70 tests）。

## 12. Stage 10 追加：CRM 业务模块（V10 新增 4 权限 / 6 菜单）

- **Flyway V10**（`V10__crm_business.sql`，真实 MySQL version=10 success=1；V1–V9 未改）：`crm_opportunity` 增列 `dept_id`/`discount_rate`/`contract_no`/`contract_amount`/`approval_status`/`approval_instance_id` + `idx_opportunity_dept`；新表 `crm_customer_transfer`、`crm_opportunity_stage_log`、`crm_opportunity_approval`、`crm_async_job`、`crm_import_error`；新字典 6 个 type（`crm_customer_type`、`crm_customer_source`、`crm_follow_type`、`crm_job_status`、`crm_customer_status`、`crm_opportunity_status`）+ 21 data；无手改库。
- **新权限 4 个**（5129–5132）：`crm:customer:import`（客户管理-导入）、`crm:customer:transfer`（客户管理-转移）、`crm:opportunity:stage`（商机阶段流转）、`crm:opportunity:approval`（商机发起审批）；**新菜单 6 个**（1135–1140）：1135 `商机看板` C `/crm/opportunity-board` → `crm/opportunity/board`（父 1081，`crm:opportunity:list`）、1136 `任务中心` C `/crm/job` → `crm/job/index`（父 1081，`crm:customer:list`）、1137 `导入` F（1082，`crm:customer:import`）、1138 `转移` F（1082，`crm:customer:transfer`）、1139 `阶段流转` F（1092，`crm:opportunity:stage`）、1140 `发起审批` F（1092，`crm:opportunity:approval`）；role1 授权 role_permission 129–132 / role_menu 135–140。V4 的 18 个 `crm:*` 权限不变（list/create/update/delete/assign/export、contact 4、opportunity 4、followup 4）。
- **真实库计数**：`sys_permission` **132**（crm 22）、有效菜单 **140**；role1 权限 132 / 菜单 140；crm 权限 22（role1 均有）、crm 生效菜单 25（6 个 C 页面 + 18 个 F 按钮 + 1081 客户关系目录）。
- 权限/接口映射（全部 `@PreAuthorize` + tenant；`@DataScope` 只在 CRM 相关查询与既有 `/system/users` 列表）：

| 能力 | 权限点（`@PreAuthorize`） |
| --- | --- |
| 客户列表 / 详情 / 转移历史 / 联系人/跟进/商机子数据 | `crm:customer:list` |
| 客户新增 / 修改 / 删除 | `crm:customer:create` / `crm:customer:update` / `crm:customer:delete` |
| 客户分配 / 批量分配 | `crm:customer:assign`（V4 复用） |
| 客户转移 / 批量转移 | `crm:customer:transfer`（V10 新增） |
| 客户导出（`POST /crm/customers/export`，任务下载另需 export） | `crm:customer:export`（V4 复用） |
| 客户导入模板 / 上传（`GET /crm/customers/import/template`、`POST /crm/customers/import`） | `crm:customer:import`（V10 新增） |
| 批量删除 | `crm:customer:delete` |
| 联系人 list / create / update / delete | `crm:contact:list` / `crm:contact:create` / `crm:contact:update` / `crm:contact:delete` |
| 商机列表 / 看板 / 详情 / 审批记录查看 | `crm:opportunity:list` |
| 商机新增 / 修改 / 删除 | `crm:opportunity:create` / `crm:opportunity:update` / `crm:opportunity:delete` |
| 商机阶段流转（看板拖拽 / 阶段 dialog） | `crm:opportunity:stage`（V10 新增） |
| 商机发起合同/折扣审批（`POST /crm/opportunities/{id}/approvals`） | `crm:opportunity:approval`（V10 新增） |
| 跟进列表 / 时间线 / 详情 | `crm:followup:list` |
| 跟进新增 / 修改 / 删除 | `crm:followup:create` / `crm:followup:update` / `crm:followup:delete` |
| 任务列表 / 详情 / 错误明细 | `hasAnyAuthority('crm:customer:import','crm:customer:export')` |
| 导出任务文件下载（`GET /crm/jobs/{id}/download`） | `crm:customer:export` |
| CRM 选项（`/crm/options/{customers,users,depts,user-dept}`） | `hasAnyAuthority(任一 CRM list 权限)` |

- **`@DataScope` 边界（未扩散）**：新增 AOP 注解仅在 `module-crm`：`CrmCustomerService`（list/get/exportViews/options/create/update/delete/assign/transfer/batch*/transfers）、`CrmOpportunityService`（list/board/get/create/update/delete/moveStage）、`CrmContactService`/`CrmFollowUpService`/`CrmApprovalService` 的相关方法；`crm_opportunity` 新增 `dept_id` 以支持部门范围；联系人/跟进通过 `CrmScopeSupport.applyCustomerScope` 的 IN 子查询跟随所属客户范围；数据范围角色差异见 `docs/stage10-acceptance.md` §1 F1。没有给其他管理列表加 `@DataScope`。
- **跨模块**：CRM 的负责人/部门校验与名称走 IAM `UserDirectoryService`；审批发起走 `WorkflowEngineService.start`，回写走 `WorkflowEvent` 监听；不跨模块查表。审计 `@AuditLog(module="crm")` 覆盖全部 CRM 写接口。
- 完整设计/接口/导入导出/审批联动见 [docs/stage10-crm.md](./stage10-crm.md)；验收见 [docs/stage10-acceptance.md](./stage10-acceptance.md)（API E2E 75/75、UI 27/27、后端 102 tests、前端 18 files / 79 tests）。


## 13. Stage 11 追加：报表与数据看板（V11 新增 6 权限 / 9 菜单）

- **Flyway V11**（`V11__report_dashboard.sql`，真实 MySQL version=11 success=1；V1–V10 未改）：新表 `report_dataset`、
  `report_access_rule`、`report_dashboard`、`report_widget`、`report_subscription`、`report_snapshot`（均含 tenant/审计/
  逻辑删/乐观锁；表索引 ≤2）；无手改库。
- **权限码标准化**：V4 种子的 14 个 `report:*` 占位权限在 V11 以 `UPDATE sys_permission` / `UPDATE sys_menu` 统一改成
  **`rpt:*`**（权限 ID 5095–5108、role1 既有授权与菜单元数据不变；`report:*` 已为 0）；**新增 6 个**（5133–5138）：
  `rpt:dataset:rule`（行列权限配置）、`rpt:dashboard:view`（看板浏览）、`rpt:dashboard:publish`（发布）、
  `rpt:subscription:run`（立即运行）、`rpt:export:excel`、`rpt:export:pdf`；role1 授 role_permission 133–138。
- **新菜单 9 个**（1141–1149，role1 role_menu 141–149）：1141 看板设计器 C（hidden `/report/dashboard/design` →
  `report/dashboard/design`，`rpt:dashboard:list`，父 1100）、1142 看板浏览 C（hidden `/report/dashboard/view` →
  `report/dashboard/view`，`rpt:dashboard:view`，父 1100）、1143 发布 F（1106，`rpt:dashboard:publish`）、
  1144/1145 导出 Excel/PDF F（1106，`rpt:export:excel/pdf`）、1146 行列权限 F（1101，`rpt:dataset:rule`）、
  1147 立即运行 F（1111，`rpt:subscription:run`）、1148/1149 数据集页导出 Excel/PDF F（1101，`rpt:export:*`）。
- **真实库计数**：`sys_permission` **138**（`rpt:*` 20，其余模块不变）、有效菜单 **149**；role1 权限 138 / 菜单 149；
  `sys_menu` 表内 158 行（9 个历史软删）；`report:*` 0。
- **接口权限映射**（全部 `@PreAuthorize` + 显式 tenant；`@DataScope` **未用于 report**，行列权限是 report 自己的
  `report_access_rule` 语义）：

| 能力 | 权限点 |
| --- | --- |
| 数据集列表/详情 `GET /report/datasets`、`/{id}` | `rpt:dataset:list` |
| 数据集新增 / 修改 / 删除 | `rpt:dataset:create` / `rpt:dataset:update` / `rpt:dataset:delete` |
| 数据集参数化执行 `POST /report/datasets/{id}/test-run` | `rpt:dataset:execute` |
| 行列权限配置 `GET/PUT /report/datasets/{id}/rules` | `rpt:dataset:rule` |
| 看板列表/详情 `GET /report/dashboards`、`/{id}` | `rpt:dashboard:list` |
| 看板新增 / 修改 / 保存组件 / 删除 | `rpt:dashboard:create` / `update` / `delete` |
| 发布 / 下线 | `rpt:dashboard:publish` |
| 分享开关/生成 token | `rpt:dashboard:share` |
| 可浏览列表 / 浏览（viewer）/ 分享 token 查看 | `hasAnyAuthority('rpt:dashboard:view','rpt:dashboard:list')`（view 还要求 PUBLISHED + 角色可见；share token 跳过角色可见） |
| 设计预览（含未保存组件 `POST /report/dashboards/preview`） | `hasAnyAuthority('rpt:dashboard:update','rpt:dashboard:create')` |
| 订阅列表/详情/运行记录 | `rpt:subscription:list` |
| 订阅新增 / 修改 / 删除 | `rpt:subscription:create` / `update` / `delete` |
| 立即运行 | `rpt:subscription:run` |
| 导出 Excel / PDF | `rpt:export:excel` / `rpt:export:pdf` |
| `/report/options`（角色/用户/数据集/看板 + dataSource） | `hasAnyAuthority('rpt:dataset:list','rpt:dashboard:list','rpt:subscription:list')` |

- **行/列权限**：`report_access_rule` 按 `dataset_id × role_id` 配置 `ALL/SELF/DEPT/CUSTOM`（行过滤 `:currentUserId` /
  `:userDeptIds` 子树 / CUSTOM 表达式）与 `hidden_columns`；无规则默认放开，有规则但角色未命中 403，命中规则 OR 合并，
  隐藏列并集。与 `@DataScope`（CRM/用户列表）相互独立，未改任何既有 `@DataScope` 使用点。
- **跨模块**：订阅调度复用 `module-message` 的 `JobService` / `JobScheduler` / `JobHandler` / `NotificationService`
  （每条订阅一条 `sys_job`，`invoke_target=report.subscription`，`job_group=REPORT_SUBSCRIPTION`）；用户/角色/部门解析走
  IAM `UserDirectoryService`（Stage 11 新增 `findRoleIds` / `findActiveUserIdsByRoleId` / `findActiveUserIdsByEmail` /
  `listActiveRoles`）。`SysJobEntity.nextRunAt` 增加 update strategy ALWAYS（禁用任务时清 `next_run_at` 的真实缺陷修复）。
- 完整设计（SQL 护栏 / 租户谓词注入 / 只读数据源 / 看板/ECharts / 订阅快照 / 导出）见
  [docs/stage11-report.md](./stage11-report.md)；验收见 [docs/stage11-acceptance.md](./stage11-acceptance.md)
  （API E2E **131/131**、UI smoke **28/28**、后端 **113 tests**、前端 **21 files / 88 tests**）。


## 14. Stage 12-1 追加：统一搜索 / 开放平台 / 知识库（V12 新增 20 权限 / 5 菜单）

- **Flyway V12**（`V12__search_open_kb.sql`，真实 MySQL version=12 success=1；V1–V11 未改）：9 新表
  `search_document`（FULLTEXT ngram）、`open_app`、`open_oauth_code`、`open_oauth_token`、`open_webhook`、
  `open_webhook_delivery`、`kb_space`、`kb_doc`、`kb_doc_version`；均 tenant/audit/deleted/version，无物理外键。
- **新权限 20 个（5139–5158，全部授 SUPER_ADMIN role1，role_permission 139–158）**：

| 模块 | 权限码（ID） |
| --- | --- |
| search（2） | `search:global:use`（5139）、`search:index:rebuild`（5140）。V4 既有 `search:global:query`（5109）与旧菜单 1116 `/extend/search` 保留未用。 |
| open app（4） | `open:app:list`（5141）、`open:app:create`（5142）、`open:app:update`（5143；启停/轮换/编辑）、`open:app:delete`（5144）。 |
| open webhook（4） | `open:webhook:list`（5145；含投递日志）、`open:webhook:create`（5146）、`open:webhook:update`（5147；启停/重试/编辑）、`open:webhook:delete`（5148）。 |
| kb space（4） | `kb:space:list`（5149）、`kb:space:create`（5150）、`kb:space:update`（5151）、`kb:space:delete`（5152）。 |
| kb doc（6） | `kb:doc:list`（5153）、`kb:doc:read`（5154）、`kb:doc:edit`（5155）、`kb:doc:publish`（5156）、`kb:doc:rollback`（5157）、`kb:doc:delete`（5158）。 |

- **新菜单 5 个（1150–1152、1160–1161；role1 role_menu 150–154）**：1150 开放平台目录 M `/open`；1151 应用管理 C `/open/app → open/app/index`（open:app:list）；1152 Webhook C `/open/webhook → open/webhook/index`（open:webhook:list）；1160 知识库目录 M `/kb`；1161 知识库 C `/kb/doc → kb/index`（kb:doc:list）。
- **真实库计数**：`sys_permission` **158**（role1 持有 158）、有效菜单 **154**（role1 菜单 154）、新增 20 权限 / 5 菜单；V4 旧 `search:global:query` 占位仍在 → `search` module 权限数为 3。
- **接口权限映射**（全部 `@PreAuthorize` + tenant；`@DataScope` **未用于** search/open/kb）：

| 能力 | 权限点 |
| --- | --- |
| 全局搜索 `GET /search`（分组结果 / engine / tookMs） | `search:global:use` |
| 重建搜索索引 `POST /search/rebuild`（审计 `search:index-rebuild`） | `search:index:rebuild` |
| 开放应用列表/详情 `GET /open/apps`、`/{id}` | `open:app:list` |
| 应用新建 / 编辑·启停·轮换密钥 / 删除 | `open:app:create` / `open:app:update` / `open:app:delete` |
| 签名 API `/open/api/v1/**`（ping/whoami） | 不走 JWT/权限码；由 `OpenApiSignatureFilter` 校验 AppKey + HMAC + timestamp + nonce + Redis 限流（启用中的 app） |
| OAuth2 `/open/oauth/authorize` | 需登录 JWT（app 同 tenant、回调白名单/scope 校验） |
| `/open/oauth/token`、`/open/oauth/userinfo` | 不走权限码；client secret + code / bearer token（按 AppKey / AppKey+user 限流） |
| 公开文档 `GET /open/docs`、`/open/docs/openapi.json` | 无需登录，permitAll |
| Webhook 列表/详情/投递日志 | `open:webhook:list` |
| Webhook 新建 / 编辑·启停·重试 / 删除 | `open:webhook:create` / `open:webhook:update` / `open:webhook:delete` |
| KB 空间列表/详情 / 新建 / 修改 / 删除 | `kb:space:list` / `kb:space:create` / `kb:space:update` / `kb:space:delete` |
| KB 文档树列表 `GET /kb/docs?spaceId=&keyword=&status=` | `kb:doc:list`（结果仍按空间/文档可见性过滤） |
| KB 文档详情 / 版本历史 | `kb:doc:read`（越权统一 404） |
| KB 文档新建 / 修改 | `kb:doc:edit` |
| KB 文档发布 / 回滚 / 删除 | `kb:doc:publish` / `kb:doc:rollback` / `kb:doc:delete` |
| `/kb/options` 角色选项 | `hasAnyAuthority('kb:space:list','kb:doc:list','kb:doc:edit')` |

- **搜索数据过滤（不是权限码替代）**：搜索先要求命中资源权限码（`crm:customer:list`/`crm:opportunity:list`/`kb:doc:read`），再按 `SearchVisibility`：
  CRM 数据范围 `ALL` / `SELF(resource_created_by)` / `DEPT(dept_id)` / `DEPT_AND_CHILDREN|CUSTOM(deptIds)`（与 CRM 列表的 `DataScopeCriteria` 相同，但不在搜索模块新增注解）；KB 空间 PUBLIC/ROLES/PRIVATE + 文档 INHERIT/RESTRICTED/PRIVATE；DRAFT 不入索引/普通读者 404。`KbAccess` 与全局搜索共用同一 helper。
- **安全说明**：`open:*`/`kb:*` 写操作 `@AuditLog(module="open"|"kb")`；`search:index:rebuild` audit module=search；AppSecret/Webhook secret AES-256-GCM 存储、只创建/轮换返回一次；OAuth code/access token 只存 SHA-256；nonce/限流 Redis（失败回单机内存）；`@DataScope` 未扩散。设计/验收见 [docs/stage12a-search-open-kb.md](./stage12a-search-open-kb.md)、[docs/stage12a-acceptance.md](./stage12a-acceptance.md)。

## 15. Stage 12-2 追加：计费（module-billing，V13）

- **Flyway V13**（`V13__billing.sql`，真实 MySQL version=13 success=1；V1–V12 未改）：11 新表 `billing_plan`、`billing_plan_quota`、`billing_subscription`、`billing_subscription_quota`、`billing_usage`、`billing_bill`、`billing_bill_item`、`billing_invoice`、`billing_payment`、`billing_payment_callback_log`、`billing_event`；均 tenant/audit/deleted/version、金额 DECIMAL(18,4)、无物理外键。唯一索引：`billing_plan(tenant_id,plan_code)`、`billing_subscription(tenant_id,subscription_no)`、`billing_subscription(tenant_id,active_flag)`（有效订阅唯一）、`billing_usage(tenant_id,dedupe_key)`、`billing_bill(tenant_id,bill_no)`、`billing_bill(tenant_id,subscription_id,period_start,period_end)`（账期唯一）、`billing_invoice(tenant_id,invoice_no)`、`billing_payment(tenant_id,payment_no)`、`billing_payment(tenant_id,idempotency_key)`、`billing_payment(tenant_id,channel,provider_txn_id)`、`billing_payment_callback_log(idempotency_key)`、`billing_event(tenant_id,biz_key)`。
- **权限 21 个（其中 20 个新增；`billing:bill:list` 复用 V4 占位 5114，全部授 SUPER_ADMIN role1，role1 持 21）**：

| 资源 | 权限码（ID） |
| --- | --- |
| plan（4） | `billing:plan:list`（5159）、`billing:plan:create`（5160）、`billing:plan:update`（5161）、`billing:plan:delete`（5162） |
| subscription（3） | `billing:subscription:list`（5163）、`billing:subscription:create`（5164）、`billing:subscription:update`（5165：激活/续费/取消/变更套餐） |
| usage（2） | `billing:usage:list`（5166）、`billing:usage:report`（5167） |
| bill（3） | `billing:bill:list`（**既有 5114**）、`billing:bill:generate`（5169）、`billing:bill:download`（5170） |
| invoice（4） | `billing:invoice:list`（5171）、`billing:invoice:apply`（5172）、`billing:invoice:issue`（5173）、`billing:invoice:update`（5174：驳回/撤销） |
| payment（3） | `billing:payment:list`（5175）、`billing:payment:create`（5176）、`billing:payment:refund`（5177） |
| event（1） | `billing:event:list`（5178） |
| job（1） | `billing:job:manage`（5179） |

- role_permission 新增 159–179（20 条，168 留空；5114 由既有 role_permission 114 授权）。
- **菜单**：复用 V4 旧菜单 1121 → 改名「账单与发票」、父级改 1162 计费中心、route `/billing/bill`；新增 10 行：1162 计费中心（M `/billing`）、1163 套餐管理（C `/billing/plan` → `billing/plan/index`，`billing:plan:list`）、1164 订阅管理（C `/billing/subscription` → `billing/subscription/index`，`billing:subscription:list`）、1166 支付与流水（C `/billing/payment` → `billing/payment/index`，`billing:payment:list`）、按钮 1167 生成账单（parent 1121，`billing:bill:generate`）、1168 开具发票（1121，`billing:invoice:issue`）、1169 创建支付单（1166，`billing:payment:create`）、1170 订阅操作（1164，`billing:subscription:update`）、1171 用量上报（1164，`billing:usage:report`）、1172 支付退款（1166，`billing:payment:refund`）；role1 role_menu 155–165（158 留空，1121 由既有 121 授权）。
- **真实库计数**：`sys_permission` **178**（billing 21；role1 持有 178）、有效菜单 **164**（role1 164；新增 10 行 + 复用/改名 1 行 + 原 154 中 1121 保留）。
- **接口权限映射**（全部 `@PreAuthorize` + tenant；`@DataScope` **未用于** billing）：

| 能力 | 权限点 |
| --- | --- |
| 套餐列表/详情 `GET /billing/plans`、`/{id}` | `billing:plan:list` |
| 套餐新建 / 修改·版本+1 / 删除（有有效订阅时拒绝） | `billing:plan:create` / `update` / `delete` |
| 订阅列表/详情 `GET /billing/subscriptions`、`/{id}` | `billing:subscription:list` |
| 订阅开通 `POST /billing/subscriptions` | `billing:subscription:create` |
| 订阅激活/续费/取消/变更套餐 `POST …/activate|renew|cancel`、`PUT …/plan` | `billing:subscription:update` |
| 用量列表 `GET /billing/usage` | `billing:usage:list` |
| 用量上报 `POST /billing/usage/report`（配额策略 REJECT/OVERAGE、dedupeKey 幂等） | `billing:usage:report` |
| 账单列表/详情 `GET /billing/bills`、`/{id}` | `billing:bill:list` |
| 账单生成 `POST /billing/bills/generate`（手工/到期补生成） | `billing:bill:generate` |
| 账单下载 `GET /billing/bills/{id}/download-url` | `billing:bill:download` |
| 发票列表/详情 `GET /billing/invoices`、`/{id}`；已开具发票下载 `GET …/download-url` | `billing:invoice:list` |
| 发票申请 `POST /billing/invoices/apply` | `billing:invoice:apply` |
| 发票开具 `POST /billing/invoices/{id}/issue` | `billing:invoice:issue` |
| 发票驳回/撤销 `POST …/reject|cancel` | `billing:invoice:update` |
| 支付单列表/详情 `GET /billing/payments`、`/{id}` | `billing:payment:list` |
| 支付单创建 `POST /billing/payments`（idempotencyKey 唯一） | `billing:payment:create` |
| 退款 `POST /billing/payments/{id}/refund` | `billing:payment:refund` |
| 资金流水/事件 `GET /billing/events` | `billing:event:list` |
| 计费周期任务 `GET /billing/jobs`、`POST /billing/jobs/ensure` | `billing:job:manage` |
| `POST /billing/public/payment-callback` | **无权限码/JWT**；HMAC-SHA256 + timestamp（±300s）+ nonce 防重放 + 幂等键；permitAll（`SecurityConfig`） |
| `GET /billing/public/invoice-download`、`/bill-download` | **无权限码/JWT**；`FileUrlSigner` 短时效签名 URL（variant=invoice/bill，篡改/过期 403）；permitAll |

- **数据范围/租户**：billing 不使用 `@DataScope`；MyBatis-Plus 租户插件 + 显式 `tenant_id` 条件；跨租户按 id 统一 404（测试覆盖 plan/bill/refund/update）。同租户内按权限码控制（无创建人/部门行级范围）。公开回调仅以 `payment_no` 反查 tenant_id（`@InterceptorIgnore(tenantLine)`，仅返回 tenant_id），随后设置租户上下文。
- **安全与幂等**：回调 `paymentNo:callbackId` 唯一（`billing_payment_callback_log.idempotency_key`），重复只累加 `duplicate_count`；nonce Redis `billing:cb:nonce:{nonce}`（600s，Redis 不可用内存回退）；支付创建/用量/账单/资金事件各自唯一键；资金写操作 `@Transactional` + `@Version`；资金流水 `billing_event` 只追加、`biz_key` 唯一；写操作 `@AuditLog(module="billing")`；未改其他模块的 `@DataScope` 使用点（仅 `SecurityConfig` 加 `/billing/public/**` permitAll + 注入 `module-billing`）。
- 设计见 [docs/stage12b-billing.md](./stage12b-billing.md)；验收见 [docs/stage12b-acceptance.md](./stage12b-acceptance.md)（API E2E 58/58、UI smoke 22/22、后端 124 tests、前端 28 files/109 tests）。

## 16. Stage 15-2 追加：租户管理 / 权限点管理（V16）

- **V16**（V1–V15 冻结）：恢复 `sys_menu` 1003/1026 `visible=1` + `sys_role_menu` 8 行 SUPER_ADMIN 授权（id 3–6、26–29：C + 3 F 各）；`sys_tenant.package_code VARCHAR(64) NOT NULL DEFAULT 'STANDARD'`；新字典 `tenant_package`（22）+ 3 项 `BASIC/STANDARD/ENTERPRISE`。**不新增权限行、不删除菜单/权限行**；1116/1117/1122 继续隐藏，旧 9 条 deprecated 权限原样保留。
- **计数**：`/auth/me`（admin）节点 147→155（C 37→39、M 10、F 100→106，roots 11）；权限 178 不变；`sys_role_menu` active 173→181（role1 147→155）；`sys_permission` 178、role1 grants 178 不变；`sys_menu` total 173 不变、visible=1（含已删 9 行）54→56。

### 16.1 `/system/tenants`（平台级；`system:tenant:*`）

| 能力 | 权限点 | service guard |
| --- | --- | --- |
| `GET /system/tenants` 分页（page/size/keyword/status/packageCode；带 userCount） | `system:tenant:list` | `tenantId=1 && SUPER_ADMIN` |
| `GET /system/tenants/{id}` 详情 | `system:tenant:list` | 同上 |
| `POST /system/tenants` 新增租户 + 初始 admin（BCrypt；`adminUsername` 默认 admin / `adminPassword` 必填） | `system:tenant:create` | 同上 |
| `PUT /system/tenants/{id}` 编辑资料/启停/`maxUserCount`/`expireAt`/`packageCode` | `system:tenant:update` | 同上 |
| `PUT /system/tenants/{id}/status` 启停 | `system:tenant:update` | 同上（默认租户不可停用） |
| `POST /system/tenants/{id}/purge`（V14 归档→软删→物理清理） | `system:tenant:delete` | 同上（默认租户 400，既有） |

- 仅平台管理员：service 层在 `@PreAuthorize` 之外校验 TenantContext 的 `tenantId==1` 且 `PermissionService.roles(...)` 含 `SUPER_ADMIN`；仅授予 `system:tenant:*` 的非 SUPER_ADMIN 角色请求 403（`Stage15bTenantPermissionIntegrationTests` 覆盖）。
- 新增时事务内写 `sys_tenant` + 新租户 `sys_user` + 默认 `TENANT_ADMIN` 角色 + `dashboard:overview:view` 权限 + 工作台菜单 + user_role/role_permission/role_menu；新租户管理员登录 `/auth/me` 可见工作台（仅此一页，未复制全量租户级目录）。
- `status` / `expire_at` 沿用 AuthMapper 既有登录查询过滤（停用、过期 tenantCode 登录 400）；`max_user_count` 仅管理/展示（0=不限），不做用户创建配额拦截；`package_code` 为展示元数据、不联动 billing_plan。
- `@AuditLog`：tenant-create / tenant-update / tenant-status；purge 已有 tenant-purge。

### 16.2 `/system/permissions`（`system:permission:*`）

| 能力 | 权限点 | 说明 |
| --- | --- | --- |
| `GET /system/permissions?module=` / `GET /{id}` | `system:permission:list` | 既有列表/新详情；角色分配页复用（不加 SUPER_ADMIN guard） |
| `POST /system/permissions` | `system:permission:create` | 新增：`permissionCode` 必须 `module:resource:action` 小写三段（@Pattern）；自动拆 `module/resource/action`；名称/描述/status；service guard SUPER_ADMIN |
| `PUT /system/permissions/{id}` | `system:permission:update` | 改名称/描述/status；**permissionCode 创建后不可改**；service guard SUPER_ADMIN |
| `DELETE /system/permissions/{id}` | `system:permission:delete` | 硬删 `sys_role_permission` 授权 + 逻辑删权限；被 `sys_menu.permission_code` 引用 → 400「权限点已被菜单引用，不能删除」；service guard SUPER_ADMIN |

- **缓存失效**：`RbacRelationMapper.selectUserIdsByPermission` 找命中用户；update/delete 在事务内调 `PermissionService.evictUserPermissionsAfterCommit(tenantId, userIds)`（清 L1 + Redis，afterCommit）。create 尚无持有者无需 evict；新增后角色 assign 走既有 RoleAdminService evict。
- 校验：权限码全局按 tenant 唯一（含已删除行，软删后旧码不可复用）；新增重名 400。删除被菜单引用保护内置权限点；已删除角色的 role_permission 由新 mapper 方法物理删除（关系表无逻辑删唯一键）。
- `@AuditLog`：permission-create / permission-update / permission-delete。
- 权限数不变：`sys_permission` 178、role1 178；未改 `@DataScope` 使用点（仍仅 CRM + `/system/users` 列表）；未引 Spring Cloud / XXL-JOB。
