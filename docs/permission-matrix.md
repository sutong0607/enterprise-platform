# 权限矩阵 · Stage 4（RBAC / 组织 / 菜单 / 数据范围）

> 基准日期：2026-12-23（Asia/Shanghai）；Stage 6 更新：2026-12-24（Asia/Shanghai）。权限、菜单与角色的**唯一数据库来源**分别是
> `sys_permission`、`sys_menu` / `sys_role_menu`、`sys_role` / `sys_user_role` / `sys_role_permission`。
> 本文档是设计基线，不替代数据库。
>
> 注意：任务说明中的 `sys:user:list` 等是前缀简称；**V4 种子里的真实权限码是 `system:user:list`**。
> Stage 4 全部 `@PreAuthorize` 都使用种子里已有的 `system:*` 码，没有杜撰权限码。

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
| `SUPER_ADMIN` | V4 种子 + Stage 6 V6 追加 | `1` ALL | 122 / 122 全部权限（含全部 43 个 `system:*`） | 全部 128 个菜单节点 |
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
| 审计/登录日志导出（Stage 7 预留） | `system:audit:export`、`system:loginlog:export` | ✅ | — | — | — |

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
- `SUPER_ADMIN` 的 128 个菜单/122 个权限来自 V4 种子 + V6 追加（V6 新增 4 个 `system:dictdata:*` 权限与 3 个字典项 F 菜单）；`/auth/me` 的 role_menu → permission_code 双过滤对它的全量
  权限成立。`/system/roles/{id}` 详情返回 `menuIds`、`permissionIds`、`deptIds`，用于前端权限树回显。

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

## 6. 完整权限点清单（122 个，按 module）

> `SUPER_ADMIN` 拥有下表全部；其他角色只应通过 `/system/roles/{id}/permissions` 显式授予。权限码格式始终
> `module:resource:action`。Stage 4 基线 118 个；Stage 6 由 Flyway `V6__admin_pages_rbac.sql` 新增 4 个 `system:dictdata:*`，共 122 个，并授予 `SUPER_ADMIN`。

| module | 数量 | 权限码 |
| --- | --- | --- |
| billing | 1 | `billing:bill:list` |
| crm | 18 | `crm:contact:create`, `crm:contact:delete`, `crm:contact:list`, `crm:contact:update`, `crm:customer:assign`, `crm:customer:create`, `crm:customer:delete`, `crm:customer:export`, `crm:customer:list`, `crm:customer:update`, `crm:followup:create`, `crm:followup:delete`, `crm:followup:list`, `crm:followup:update`, `crm:opportunity:create`, `crm:opportunity:delete`, `crm:opportunity:list`, `crm:opportunity:update` |
| dashboard | 1 | `dashboard:overview:view` |
| form | 5 | `form:definition:create`, `form:definition:delete`, `form:definition:list`, `form:definition:publish`, `form:definition:update` |
| knowledge | 4 | `knowledge:document:create`, `knowledge:document:delete`, `knowledge:document:list`, `knowledge:document:update` |
| openplatform | 4 | `openplatform:app:create`, `openplatform:app:delete`, `openplatform:app:list`, `openplatform:app:update` |
| ops | 17 | `ops:file:delete`, `ops:file:download`, `ops:file:list`, `ops:file:upload`, `ops:job:create`, `ops:job:delete`, `ops:job:execute`, `ops:job:list`, `ops:job:log`, `ops:job:update`, `ops:notification:list`, `ops:notification:read`, `ops:notification:send`, `ops:template:create`, `ops:template:delete`, `ops:template:list`, `ops:template:update` |
| report | 14 | `report:dashboard:create`, `report:dashboard:delete`, `report:dashboard:list`, `report:dashboard:share`, `report:dashboard:update`, `report:dataset:create`, `report:dataset:delete`, `report:dataset:execute`, `report:dataset:list`, `report:dataset:update`, `report:subscription:create`, `report:subscription:delete`, `report:subscription:list`, `report:subscription:update` |
| search | 1 | `search:global:query` |
| system | 43 | `system:audit:export`, `system:audit:list`, `system:config:create`, `system:config:delete`, `system:config:list`, `system:config:update`, `system:dept:create`, `system:dept:delete`, `system:dept:list`, `system:dept:update`, `system:dict:create`, `system:dict:delete`, `system:dict:list`, `system:dict:update`, `system:dictdata:create`, `system:dictdata:delete`, `system:dictdata:list`, `system:dictdata:update`, `system:loginlog:export`, `system:loginlog:list`, `system:menu:create`, `system:menu:delete`, `system:menu:list`, `system:menu:update`, `system:permission:create`, `system:permission:delete`, `system:permission:list`, `system:permission:update`, `system:role:assign`, `system:role:create`, `system:role:delete`, `system:role:list`, `system:role:update`, `system:tenant:create`, `system:tenant:delete`, `system:tenant:list`, `system:tenant:update`, `system:user:create`, `system:user:delete`, `system:user:export`, `system:user:list`, `system:user:reset`, `system:user:update` |
| workflow | 14 | `workflow:definition:create`, `workflow:definition:delete`, `workflow:definition:list`, `workflow:definition:publish`, `workflow:definition:update`, `workflow:instance:cancel`, `workflow:instance:list`, `workflow:instance:start`, `workflow:task:addsign`, `workflow:task:approve`, `workflow:task:list`, `workflow:task:reject`, `workflow:task:transfer`, `workflow:task:withdraw` |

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
  - 审计日志：`GET /system/audit-logs`（`system:audit:list`，只读，分页 + module/username/userId/success/startTime/endTime；导出留 Stage 7）
  - 登录日志：`GET /system/login-logs`（`system:loginlog:list`，只读，分页 + username/userId/success/loginType/startTime/endTime；导出留 Stage 7）
  - 列表响应为后端 `PageResult{list,total,page,size}`；`page/size/sortBy/sortOrder` 排序字段有白名单；时间格式 `yyyy-MM-dd HH:mm:ss`。
- **用户列表数据范围（Stage 6 接入）**：`UserAdminService.list()` 加 `@DataScope` 并 `DataScopeCriteria.apply(wrapper)`；`/system/users` 的 **list 是唯一**接入 `@DataScope` 的管理列表，其余列表与 `/system/users/{id}`、写接口仍只有 `@PreAuthorize` + `tenant_id` 归属校验。真实 MySQL 验收（同批用户）：`ALL=21 / DEPT=4 / DEPT_AND_CHILDREN=5 / SELF=1 / CUSTOM=2`。其他管理列表未加 `@DataScope`。
- 前端：8 个 `system/*` 页面（user/dept/role/menu/dict/config/audit/loginlog）已替换 `RoutePlaceholder`；通用组件 `components/{SearchForm,ProTable,EditDialog,DictSelect,DictTag,PermissionTreeSelect,ConfirmDelete,UploadPlaceholder}.vue` 与 `stores/dict.ts`；字典下拉/标签全部来自 `GET /system/dicts/options/{dictType}`，不在页面硬编码枚举。
- 验收：见 [docs/stage6-acceptance.md](./stage6-acceptance.md) 与 `docs/evidence/stage6/`；八项（管理页 CRUD、分页/每页数/列头排序、批量二次确认、字典接口、角色菜单重登、空态/断网重试、无权限按钮隐藏、用户列表数据范围）全部 PASS。
- 测试：后端 **57 tests**（52 基线 + `Stage6AdminApiIntegrationTests` 5 条：字典 CRUD、参数 CRUD/分页排序筛选、审计/登录日志过滤与租户隔离、用户列表五类范围、无权限 403）；前端 **8 files / 48 tests**（40 基线 + ProTable 6 + DictSelect 2）。
