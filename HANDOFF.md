# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-23（Asia/Shanghai）
> 当前阶段：Stage 2 · 公共基础设施 ✅

## 阶段进度表（唯一事实来源：[docs/STAGES.md](./docs/STAGES.md)）

> 状态图例：⬜ 未开始 / 🟨 进行中 / ✅ 已完成。14 个开发阶段为 Stage 1–14，另保留 Stage 0 初始化阶段。

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 约束初始化 + 仓库骨架 | ✅ |
| Stage 1 | 数据库与 Flyway | ✅ |
| Stage 2 | 公共基础设施 | ✅ |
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

到 Stage 2 为止已接入：Spring Boot 4.0.11 Web MVC、Actuator、springdoc、MyBatis-Plus 3.5.17、Flyway 11.14.1、mysql-connector-j 26.10.0、Spring Validation、AspectJ（Boot 4 starter 名 `spring-boot-starter-aspectj`）、Jackson 3。前端 Vue 3.5、Pinia、Vue Router 4.6.5、Element Plus、axios。Spring Security 7、Redis 客户端、MapStruct、Lombok 留待对应阶段接入，技术栈不替换。

## 下一步：Stage 3 · 认证授权

Stage 3 目标：Spring Security 7 + JWT 双令牌；详见 `docs/STAGES.md` Stage 3。准备项：

1. 开始前确认 `git status` 干净，从 `main` 新建 `stage-3`；按 AGENTS 先复述理解 + ≤10 步计划再动手。
2. 移除/替换 `CurrentUserPlaceholderConfig`：用 Spring Security 的 `UserPrincipal`/SecurityContext 提供 `CurrentUserProvider`；保留并适配现有 `TenantContext` 过滤器与清理逻辑。
3. 引入 Spring Security 7、Redis 客户端；`SecurityConfig` 无状态、放行 `/auth/login`、captcha、springdoc/health（按需），方法级安全。
4. 实现登录 + 图形验证码、BCrypt 校验（复用 `sys_user`，超管仍 `admin` / `Admin@123456`）、Access 30min + Refresh 7d（Redis 可吊销）、Refresh 轮换、登出黑名单、失败锁定、登录日志、`UserPrincipal`/`JwtFilter`、401/403 统一 JSON、权限缓存、`/auth/login|refresh|logout|captcha|me` 与集成测试。
5. 复用 Stage 2 的 `Result`/`ErrorCode`/异常处理器与审计；阶段 PASS 后更新 HANDOFF，commit → `--no-ff` 合并 `main` → tag `stage-3-done`。

## Stage 2 交付记录

### common 包清单（`com.enterprise.platform.common`）

- `api`：`Result<T>`（code/message/data/traceId）、`PageResult<T>`（list/total/page/size）。
- `exception`：`ErrorCode`、`BusinessException`、`UnauthenticatedException`、`ForbiddenException`、`GlobalExceptionHandler`（业务/校验/401/403/404/405/未知异常统一 Result；校验返回字段级 `data` 映射；未知异常 500、只返回通用文案并记录日志）。
- `tenant`：`CurrentUser`、`CurrentUserProvider`、`TenantContext`（ThreadLocal + `Snapshot`/`capture`/`runWith`/`callWith`/`wrap` 显式异步传递）。
- `audit`：`@AuditLog`、`AuditEvent`、`AuditLogRecorder`、`SensitiveDataMasker`、`AuditLogAspect`。
- `web`：`TraceContext`、`TraceIdFilter`、`CurrentUserContextFilter`。
- `json`：`JacksonConfiguration`、`LongToStringSerializer`（包装类型 Long → String；`LocalDateTime` 格式 `yyyy-MM-dd HH:mm:ss.SSS`；忽略未知字段）。
- `mybatis`：`PlatformTenantLineHandler`、`PlatformMetaObjectHandler`。

### 多租户 / 自动填充 / 插件

- **租户忽略表白名单**：仅 `sys_tenant`、`flyway_schema_history`；其余 28 张业务表均含 `tenant_id`，全部走租户拦截。当前没有其他无租户业务表。
- `MybatisPlusConfig` 插件顺序：`TenantLineInnerInterceptor` → `PaginationInnerInterceptor`（maxLimit 500）→ `OptimisticLockerInnerInterceptor`。
- `PlatformMetaObjectHandler` 自动填 `createdBy`、`createdAt`、`updatedBy`、`updatedAt`；`tenant_id` 由租户 INSERT 拦截自动写入。
- 逻辑删除、默认雪花 ID 通过 `mybatis-plus.global-config.db-config` 配置；`deleted`、`version` 字段使用 `@TableLogic`/`@Version`。
- 请求入口 `CurrentUserContextFilter` 用 `CurrentUserProvider` 初始化/清理 `TenantContext`；未传测试头时占位 Provider 返回 `admin`（用户 1 / 租户 1）。`TestContextFilter` 在 dev/test 下可用请求头覆盖。

### 自测接口开关（dev/test）

- 开关：`platform.test.enabled`；`application-dev.yml` 读取 `TEST_ENDPOINTS_ENABLED`，默认 `true`，`TEST_ENDPOINTS_ENABLED=false` 即关闭。`TestController`、`TestContextFilter` 由该开关条件注册；生产 profile 不加载。
- 模拟头：`X-Test-Tenant-Id`、`X-Test-User-Id`；只读占位 Provider 仍返回 `admin` / 用户 1 / 租户 1。
- 自测端点：`GET /test/errors/{business|unknown|unauthorized|forbidden}`、`POST /test/validation`、`GET /test/trace`、`GET /test/serialization`、`POST|GET|PUT|DELETE /test/crud/configs`（`sys_config` 真实表，带 `@AuditLog`；写入后读取 `tenant_id`、`createdBy`；tenant 条件隔离；`@Version`、逻辑删除）。
- 测试 profile：H2 内存库 + `test-schema.sql`（仅 `sys_config`、`sys_audit_log`），Flyway 关闭。

### 审计、追踪、OpenAPI

- `@AuditLog(module, action, resource)` AOP 捕获用户/IP/UA/HTTP Method/路径/参数/成功或失败/耗时；参数按 JSON 字段名（password/passwd/pwd/token/secret/mobile/phone）与 11 位手机号脱敏；异步落 `sys_audit_log`。
- 异步使用虚拟线程执行器 `auditExecutor`；在请求线程先 `TenantContext.capture()`，异步任务内 `TenantContext.runWith(snapshot, ...)`；不依赖 ThreadLocal 继承。审计收集/提交/落库失败均捕获并只记 WARN，不影响主流程。
- `TraceIdFilter` 生成/接受安全 `X-Trace-Id`，写入 MDC 与响应头；日志 pattern 含 `%X{traceId:-}`。
- springdoc 分组：`platform`（`/placeholder/**`、`/test/**`）、`workflow`（`/workflow/**`）、`crm`（`/crm/**`）；全局 `bearerAuth` HTTP Bearer(JWT) 安全方案；Swagger UI 分组下拉 + Authorize 按钮已验证。
- 未新增 Redis 客户端、Spring Security 依赖（按约束留到 Stage 3）。

### 验收证据（2026-12-23，真实本机 MySQL 26.7.0）

- `mvn -f backend/pom.xml spotless:check test`：**22 tests，0 failures**（6 个测试类；H2 test profile，不依赖 MySQL）。
- 用真实 MySQL 启动后逐项实测：业务异常 400/code=1000；未知异常 500/code=500 且隐藏内部信息；未认证 401、无权限 403；字段级校验 400 且 `data` 含字段信息；不存在接口 404 均为标准 `{code,message,data,traceId}`。
- 插入 `sys_config`（tenant 5 / user 42）：返回及库内 `tenant_id=5`、`created_by=42`、`created_at/updated_at` 非空；更新后 `version=1`；逻辑删除后 `deleted=1` 且按租户查询返回 404。
- 跨租户：tenant 5 的数据 tenant 6 查询不到；相同 `config_key` 可由 tenant 6 独立创建；两边列表各自只有本租户记录。
- 审计：tenant 9 的 `config-create` 异步写入 `sys_audit_log`（7 条测试审计）；`request_params` 中 password/token/mobile 值全部为 `***`，不含明文；`trace_id` 与响应头一致；记录 user_id=99、路径、方法、成功、耗时、IP/UA。
- trace：`X-Trace-Id` 响应头 = 响应 body `traceId` = 日志行 `[traceId]`（已核对 `stage2-runtime-trace-*` 与 `stage2-final-unknown-trace`）。
- Swagger：`/v3/api-docs/swagger-config` 含 Platform/Workflow/CRM；`/v3/api-docs/platform` 含 `bearerAuth`（http/bearer/JWT）；无头 Chrome 渲染的 Swagger UI 出现分组名与 `Authorize` 按钮。
- 本地验收后 API 逻辑删除了 3 条 `sys_config` 测试行（`deleted=1`）；`sys_audit_log` 保留 7 条测试审计记录。

## 前置阶段记录（保留要点）

- Stage 1：Flyway 11.14.1 已应用 V1–V4，28 张业务表 + `flyway_schema_history`（29）；V1 19 张平台表、V2 5 张 workflow、V3 4 张 CRM、V4 默认租户/部门/超管/角色 + 125 菜单/118 权限/10 类 33 条字典；`sys_audit_log` 26 个 RANGE 月度分区。验收 PASS；空库重放通过。
- **超管账号仍为 `admin`，明文口令仍为 `Admin@123456`**（BCrypt `$2a$10$` 60 字符）；仅本地开发，生产必须更换。
- Flyway 对 MySQL 26.7 的“新于已验证 8.1”及 `TINYINT(1)` display width 仅打印 WARN；4 个脚本全部 success=1。Flyway 11.14.1 / MyBatis-Plus 3.5.17 / mysql-connector-j 26.10.0 / Boot 4.0.11。
- 本机使用 Homebrew MySQL 26.7.0（3306 被它占用，Compose 的 `mysql` 容器仍未启动）；Redis 使用已启动的 Compose 容器（容器内 `redis-cli ping` 返回 PONG）。
- `application-prod.yml` 默认关闭 springdoc；MinIO 官方镜像不可用，compose 使用 Silo 兼容分支；旧技术栈草稿仍在 `stash@{0}`，未纳入当前代码。
