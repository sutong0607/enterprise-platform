# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-23（Asia/Shanghai）

## 当前目标

Stage 2 已完成并通过验收；Stage 3（认证授权）待开始。

## 已完成

- Stage 2：common 统一 Result/PageResult/ErrorCode/BusinessException/GlobalExceptionHandler；
  TenantContext + CurrentUser 占位；MyBatis-Plus 租户拦截（忽略 `sys_tenant`、`flyway_schema_history`）、
  MetaObjectHandler、逻辑删除/乐观锁/分页；@AuditLog AOP + 虚拟线程显式快照 + 脱敏；
  TraceIdFilter/MDC pattern；Jackson 3（Long→String、时间格式、忽略未知字段）；springdoc 分组 + Bearer；
  dev/test 可开关的 TestController（platform.test.enabled / TEST_ENDPOINTS_ENABLED）。
- 验收：`mvn spotless:check test` 22 tests，0 failures；真实 MySQL 上 E 1–8 项全部通过；
  日志 `X-Trace-Id` 与 MDC trace 一致；Swagger UI 有 Platform/Workflow/CRM 分组和 Authorize 按钮。
- 超管仍为 `admin` / `Admin@123456`（BCrypt `$2a$10$`），种子和 Stage 1 迁移未变。

## 未完成 / 已知问题

- Stage 3 之前：Spring Security 7、Redis 客户端均未引入（按约束）；`CurrentUserPlaceholderConfig`
  返回占位用户 admin / 用户 1 / 租户 1，Stage 3 必须替换为登录上下文 Provider。
- 本地验收通过 API 逻辑删除了 3 条 `sys_config` 测试行（deleted=1），`sys_audit_log` 保留 7 条测试审计。
- Compose 的 mysql 容器仍因本机 MySQL 26.7.0 占用 3306 未启动；Stage 2 验收使用本机 MySQL。

## 下一步

1. 读 `docs/STAGES.md` Stage 3；确认干净后从 `main` 建 `stage-3`。
2. 准备 Spring Security 7 + JWT 双令牌、Redis 客户端、验证码、Refresh 轮换/登出黑名单、失败锁定、
   登录日志、UserPrincipal/JwtFilter、统一 401/403 Result、权限缓存与 `/auth/*` 集成测试。
3. 替换 CurrentUser 占位 Provider 并保持 Stage 2 的 TenantContext、审计、异常契约稳定。

## 踩过的坑

- Boot 4 的 AOP starter 是 `spring-boot-starter-aspectj`（不是 `spring-boot-starter-aop`）。
- Jackson 3 移除了 `SerializationFeature.WRITE_DATES_AS_TIMESTAMPS`；Boot 4 自定义器是
  `org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer`，HTTP 类型是 `tools.jackson`。
- 改完 `common` 后必须 `mvn -f backend/pom.xml install -DskipTests` 再 `-pl admin-api spring-boot:run`；
  否则会加载 `~/.m2` 里的旧 common（曾出现找不到 `AuditLogRecorder`）。
- 测试 profile 需要 `spring.sql.init.schema-locations=classpath:test-schema.sql`（仅
  `sys_config`、`sys_audit_log` 的 H2 简化表）；Flyway 在测试关闭，避免 MySQL 分区语法。
- `@ActiveProfiles("test")` 与 `spring.profiles.default: dev` 配合；不要把 dev profile 叠加进测试。
- 未知异常测试会按设计打印 `ERROR` 日志（含堆栈），但 HTTP 响应只返回通用 `系统内部错误`。
- MySQL 非交互验证用 `MYSQL_PWD`；Redis 仍在 Compose 容器内，本机没有 `redis-cli`。
