# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-23（Asia/Shanghai）

## 当前目标

Stage 4（RBAC / 组织 / 菜单 / 数据权限）已完成并通过验收；Stage 5（前端骨架与权限接入）待开始。

## 已完成

- Stage 1：V1–V4 Flyway；28 张业务表 + history；admin/Admin@123456（本地 BCrypt）种子、SUPER_ADMIN、125 菜单、118 权限。
- Stage 2：common 统一 Result/异常/校验、TenantContext、MyBatis-Plus 租户/自动填充/分页/乐观锁/逻辑删除、
  @AuditLog 虚拟线程审计与脱敏、TraceId、Jackson 3、springdoc；dev/test 自测入口（本轮 H2 schema 扩全）。
- Stage 3：Security 7 无状态链、JWT Access 30min/Refresh 7d 轮换、验证码、BCrypt、失败锁定、登出黑名单、权限缓存、
  `/auth/*`；Stage4 tenantCode 可选（缺省 default 租户）、按 (tenant_id,username) 登录、租户化失败 key、禁用/删除用户旧 token 失效。
- Stage 4：Flyway V5（`sys_role_dept`、`crm_customer.dept_id`、data_scope 注释/字典校正），部门树+物化 path 移动子树，
  用户/角色/菜单/权限管理 API，角色菜单+权限码双过滤动态菜单，`@DataScope` 五种范围（AOP 解析 + QueryWrapper 注入）、
  dataScope demo `/test/data-scope/customers`，角色/用户角色/权限变更后 afterCommit 缓存失效，租户隔离/越权测试。
- 权限矩阵文档：`docs/permission-matrix.md`（角色 × 权限点 × 数据范围 + 118 权限点模块清单 + 边界）。
- 测试：**52 tests / 0 failures / 0 errors / 9 test classes**；32 既有 + Stage4 集成 11 + 数据范围单元 9。
  越权相关 3 个集成用例单列（无权限 403、非本部门/本人修改 404 数据不变、跨租户读/改 404）。
- 真实 MySQL 26.7.0 + Compose Redis 7 验收 PASS：F1/F2/F3(5 种范围)/F5/F6 真机；F4 由 H2 双租户 fixture；F7 52 tests；
  F8 矩阵文档。tenantCode 显式 default/非法、真实 Redis 授权→200→撤销→403、OpenAPI `/system/**` 也已验。
  V5 由 Flyway 成功应用（version 5 success=1）；未手改 schema。
- 本地验收残留：API 创建的 `S4RT-*` 角色 10、用户 10、部门 3、crm_customer 4 行、S4RT 用户登录日志 10 条；
  Redis `auth:*` 验收后已清空（admin 未锁定）。既有 Stage2/3 测试日志与残留保留。

## 未完成 / 已知边界

- Stage 5 未开始（前端登录/动态路由/v-auth/统一请求层/权限接入，Access 仅内存）。
- **`@DataScope` 目前只接入 demo 的 crm_customer `list/get/update`**；`/system/users` 等管理列表仍是 @PreAuthorize +
  tenant 归属校验，不按 dataScope 过滤（permission-matrix 已明确）。Stage6 如要管理列表数据范围需自行接入。
- 多租户登录：optional `tenantCode` 已解决同名跨租户（缺省 default；无效租户 400）；失败 key 已按 tenantId 隔离。
- 角色/用户菜单/角色权限/自定义部门的分配接口已存在；**角色权限树/菜单树配合前端**留 Stage5/6。
- 权限点只提供列表/按模块查询，不提供 CRUD（按任务要求）；权限矩阵中的 20 个 system 管理码由种子提供。
- 关系表用硬删除替换（Stage1 唯一键不含 deleted）；角色/用户名软删除后不能立即复用同 code/username（建新前注意）。
- `/test/data-scope/customers` 仅 `platform.test.enabled=true` 时存在（`/test/**` 同时由开关放行），它只做 isAuthenticated，
  不是正式业务接口；生产应关闭。
- 本地 H2 与 MySQL 的 data_scope 2/3 旧注释/字典已按 Stage4 要求校正为：2 本部门、3 本部门及下级。Stage4 前旧文档/旧记录中若出现
  2/3 对调，以 HANDOFF 的 Stage4 契约与 V5 为准。

## 下一步：Stage 5

1. 从干净 main 建 `stage-5`，读 STAGES Stage5/HANDOFF，先输出 ≤10 步计划。
2. 前端 axios 请求层解包 Result、401 refresh 一次重试、403/500；Pinia auth store 的 Access **只放内存**，禁止 localStorage。
3. 登录页（tenantCode 可选）、`/auth/me` 动态路由 + 权限码；路由守卫/403/404/500、布局多级菜单、v-auth/<Auth>、暗黑/i18n。
4. 用真实后端验证：登录→工作台；换角色菜单；无权限按钮不显示；Access 过期自动刷新；Refresh 失效跳登录；单测全绿。
5. 不要假定 `@DataScope` 会过滤管理列表；不要改 Stage4 52 测试基线（可加不破）。

## 踩过的坑（Stage4 新增）

- `@MapperScan` 是全局替代自动扫描：必须显式列出 `com.enterprise.platform.iam.mapper`、`...iam.rbac.mapper`、`...iam.datascope`
  和 `com.enterprise.platform.admin.test`；漏一个会在 Spring 启动时 NoSuchBeanDefinition。admin test 的 Mapper 仍由 `AdminMapperConfig` 独立扫描。
- V1 的 data_scope 注释/V4 字典旧标签与任务要求 2/3 对调；V5 用 `ALTER ... MODIFY ... COMMENT` + `UPDATE sys_dict_data` 校正，
  不要直接改已应用 V1–V4（Flyway checksum）。
- MySQL `sys_user` 唯一 `(tenant_id,username)` 已存在；不要重复加；登录必须带 tenant 条件；Redis 失败计数 key 已加 tenantId。
- Stage4 `@DataScope` 选择 Wrapper 注入而非全局拦截器：显式、可单测、不碰 JSqlParser 别名；租户插件仍独立先加 tenant 条件。
- `DataScopeResolver` 用 `@InterceptorIgnore(tenantLine="true")` 的 IAM 查询（登录/解析在 TenantContext 之前/之外也需要）；
  这些 SQL 必须显式带 tenant_id，不要误以为拦截器会自动补。
- 数据范围空集合要生成 `1=0` 而不是无条件；多角色最宽序 ALL>DEPT_AND_CHILDREN>CUSTOM>DEPT>SELF；无角色 SELF。
- 管理列表的权限与行级数据范围不是同一件事；`/system/users` 未 scope 过滤，别把 demo 当作管理列表。
- 关系分配用硬删除+重插（`RbacRelationMapper`），否则唯一键不含 deleted 会冲突；关系的 tenant_id 都要显式。
- `RoleAdminService.assign` 会在事务提交后逐用户 evict；真实 Redis 已验 403→授权→200→撤销→403。仅测试 H2 内存不够。
- 测试 profile 新 H2 schema 包含 sys_tenant/sys_dept/sys_role_dept/crm_customer 等；任何新种子扩大都要同步，否则 Stage3 登录会挂。
- 真实运行时第二租户/租户管理 API 尚无，F4 跨租户由 H2 fixture 验证；本地验收后清了 auth:*，admin 未锁。
- 改了 module-iam 后先 `mvn install -DskipTests` 再 `spring-boot:run`（否则 ~/.m2 旧 jar；与 Stage2/3 同理）。
