# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-23（Asia/Shanghai）
> 当前阶段：Stage 1 · 数据库与 Flyway ✅

## 阶段进度表（唯一事实来源：[docs/STAGES.md](./docs/STAGES.md)）

> 状态图例：⬜ 未开始 / 🟨 进行中 / ✅ 已完成。14 个开发阶段为 Stage 1–14，另保留 Stage 0 初始化阶段。

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 约束初始化 + 仓库骨架 | ✅ |
| Stage 1 | 数据库与 Flyway | ✅ |
| Stage 2 | 公共基础设施 | ⬜ |
| Stage 3 | 认证授权 | ⬜ |
| Stage 4 | RBAC/组织/菜单/数据权限 | ⬜ |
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
- 后端：JDK 21 + Spring Boot 4.0.x + Spring Security 7 + MyBatis-Plus + MySQL 8.4 LTS + Redis 7 + Flyway + springdoc-openapi + MapStruct + Lombok
- 部署：Docker Compose → 可选 K8s；CI 用 GitHub Actions

到 Stage 1 为止已接入：后端 Spring Boot 4.0.11 Web MVC、Actuator、springdoc、MyBatis-Plus 3.5.17（分页 + 乐观锁插件）、Flyway 11.14.1、mysql-connector-j 26.10.0；前端 Vue 3.5、Pinia、Vue Router 4.6.5、Element Plus、axios。Security 7、MapStruct、Lombok、Redis 客户端等留待对应阶段接入，技术栈不替换。

## 下一步：Stage 2 · 公共基础设施

准备项（详见 `docs/STAGES.md` Stage 2）：

1. 先读 `HANDOFF.md` 与 `docs/STAGES.md`，确认 git 干净后从 `main` 建 `stage-2`；先给 ≤10 步计划，确认后再写代码。
2. 在 `common` / `admin-api` 配置层补齐统一返回与异常：`Result{code,message,data,traceId}`、`PageResult<T>`、`ErrorCode`、`BusinessException`、全局异常处理器、Jakarta Validation。
3. `TenantContext` + 多租户拦截与清理；`MetaObjectHandler` 自动填充；逻辑删除配置；把租户拦截接入现有 `MybatisPlusConfig` 的分页/乐观锁插件链（后两者已在 Stage 1 注册）。
4. `@AuditLog` AOP（脱敏、异步）、`TraceIdFilter`、Jackson 配置、springdoc 分组/鉴权；补单元与集成测试。
5. 按 Stage 2 验收清单逐项自检 PASS 后：更新 HANDOFF → commit → `--no-ff` 合并 `main` → tag `stage-2-done`。

## Stage 1 交付记录

### 依赖与 Flyway 配置

- 父 POM：`mybatis-plus.version=3.5.17`，用 dependencyManagement 管理 MyBatis-Plus。
- `admin-api` 依赖：`spring-boot-starter-flyway`（Boot 4 的 Flyway 自动配置所在 starter）、
  `flyway-core` / `flyway-mysql` 11.14.1、`mysql-connector-j` 26.10.0（runtime）、
  `mybatis-plus-spring-boot4-starter` 3.5.17、`mybatis-plus-jsqlparser` 3.5.17、`h2`（test）。
- `application-dev.yml`：数据源读取 `.env` 的 `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD`；
  `spring.flyway.enabled=true`、`locations=classpath:db/migration`、`baseline-on-migrate=true`。
- `application.yml`：profile 改为 `spring.profiles.default: dev`（支持 `SPRING_PROFILES_ACTIVE=prod` 覆盖，测试 profile 也不再叠加 dev）。
- 新增 `MybatisPlusConfig`：`PaginationInnerInterceptor(DbType.MYSQL, maxLimit=500)` + `OptimisticLockerInnerInterceptor`。
- 测试：`application-test.yml` 使用 H2 内存库并关闭 Flyway，测试类 `@ActiveProfiles("test")`，`mvn test` 不依赖本机 MySQL。

### 迁移脚本清单（`backend/admin-api/src/main/resources/db/migration/`）

- `V1__init_platform.sql`：19 张平台表（`sys_tenant`、`sys_user`、`sys_dept`、`sys_role`、`sys_user_role`、`sys_role_menu`、`sys_menu`、`sys_permission`、`sys_role_permission`、`sys_audit_log`、`sys_login_log`、`sys_dict_type`、`sys_dict_data`、`sys_config`、`sys_file`、`sys_notification`、`sys_notification_template`、`sys_job`、`sys_job_log`）。
- `V2__init_workflow.sql`：5 张流程表（`wf_def`、`wf_instance`、`wf_task`、`wf_task_record`、`wf_form_def`）。
- `V3__init_crm.sql`：4 张 CRM 表（`crm_customer`、`crm_contact`、`crm_opportunity`、`crm_follow_up`）。
- `V4__init_seed.sql`：默认租户/总部/超管用户/超管角色、125 个菜单（含按钮）、118 个权限点、全量角色菜单与角色权限映射、10 类字典 33 条字典数据。
- 全部表：InnoDB、`utf8mb4_0900_ai_ci`、BIGINT 主键（无 AUTO_INCREMENT）、统一 7 个审计字段、COMMENT 齐全、无物理外键、单表索引 ≤ 6、金额仅 `DECIMAL(18,4)`、时间统一 `DATETIME(3)`；`sys_audit_log` 使用 `PARTITION BY RANGE COLUMNS(created_at)` 月度分区（p202612–p202812 + pmax，共 26 个）。

### 超管（仅本地开发）

- 用户名：`admin`
- 明文口令：`Admin@123456`
- 存储：BCrypt，`$2a$10$` 前缀、60 字符哈希；生产环境必须更换。
- 角色：`SUPER_ADMIN`，关联全部 125 个菜单与 118 个权限点。

### 验证证据（2026-12-23，本机 MySQL 26.7.0 / `enterprise_platform`）

- Flyway：`flyway_schema_history` 4 条（V1–V4），全部 `success=1`；启动日志
  `Successfully applied 4 migrations ... now at version v4`。
- 表清单：28 张业务表 + `flyway_schema_history` = 29 张，与迁移脚本解析出的期望集合完全一致。
- 审计字段：全部 28 张表均含 `tenant_id`、`created_by`、`created_at`、`updated_by`、`updated_at`、`deleted`、`version`。
- 物理外键：`KEY_COLUMN_USAGE` / `REFERENTIAL_CONSTRAINTS` 计数均为 0。
- 索引：`STATISTICS` 统计每表 ≤ 6（最大 6，`crm_opportunity`）。
- 分区：`SHOW CREATE TABLE sys_audit_log` 含 `PARTITION BY RANGE COLUMNS(created_at)`，26 个分区（25 个月度 + pmax）。
- 种子：`sys_menu` 125、`sys_permission` 118、`sys_role_menu` 125、`sys_role_permission` 118、`sys_tenant` 1、`sys_user` 1、`sys_role` 1、`sys_user_role` 1、`sys_dict_type` 10、`sys_dict_data` 33。
- 权限码：118 个 `sys_permission.permission_code` 全部匹配 `^[a-z0-9]+:[a-z0-9]+:[a-z0-9]+$`；菜单中 118 个带权限码的菜单也全部匹配且都能关联到 `sys_permission`。
- 空库重放：`enterprise_platform_stage1_fresh` 临时空库重新启动后，Flyway 验证并成功应用 4 个脚本，`flyway_schema_history` 4 条 success=1、29 张表、种子计数一致；验证后已删除临时库。
- `mvn -f backend/pom.xml spotless:check test`：3 tests，0 failures；测试使用 H2 test profile，不依赖 MySQL。
- 启动（加载 `.env`）：`/actuator/health` 返回 HTTP 200，响应体 `{"status":"UP"}`；启动日志无 ERROR、无缺失 bean。
- Flyway 11.14.1 提示 MySQL 26.7 新于其已验证的 8.1（WARN，不阻止迁移成功，因此未升级 Flyway）；MySQL 26.7 对 `TINYINT(1)` 的 display width 提示为 WARN，不影响 success。

## 已知限制 / 环境

- 本机使用 Homebrew MySQL 26.7.0（3306 被它占用，Compose 的 `mysql` 容器仍未启动）；开发/验收按上轮修订口径使用本机 MySQL，Redis 使用已启动的 Compose 容器。
- `spring.data.redis` 配置已引用 `.env`，但 Stage 1 未加入 Redis 客户端依赖；后续阶段接入。
- MinIO 官方社区镜像不可用，compose 使用 MinIO 兼容的 Silo（`pgsty/silo`）分支。
- 与当前 AGENTS 技术栈不符的旧草稿仍在 `git stash`（`stash@{0}`），未纳入当前代码。
- 生产 profile 默认关闭 springdoc；staging/prod 需按需用环境变量开启。
