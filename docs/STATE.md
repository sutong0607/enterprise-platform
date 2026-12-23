# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-23（Asia/Shanghai）

## 当前目标

Stage 3（认证授权 / module-iam）已完成并通过验收；Stage 4（RBAC/组织/菜单/数据权限）待开始。

## 已完成

- Stage 1：V1–V4 Flyway 迁移；28 张业务表 + `flyway_schema_history`；admin/Admin@123456（本地）BCrypt 种子、
  SUPER_ADMIN、125 菜单、118 权限。
- Stage 2：common 的 Result/PageResult/ErrorCode/异常处理、TenantContext、MyBatis-Plus 租户/自动填充/分页/乐观锁/
  逻辑删除、@AuditLog 虚拟线程审计与脱敏、TraceId、Jackson 3、springdoc 分组 + Bearer、dev/test 自测入口。
- Stage 3：Spring Security 7 无状态过滤链（默认拒绝，放行 captcha/login/refresh/health/docs，`/test/**` 受开关控制）；
  `JwtAuthenticationFilter` + `UserPrincipal` + `SecurityContextCurrentUserProvider`；BCrypt 登录 + 4 位 PNG 验证码；
  Access JWT 30min（userId/tenantId/jti/permissions/permDigest）、Refresh 随机 token 7d、Redis GETDEL 轮换、登出 jti
  黑名单（TTL=剩余 access 寿命）；5 次失败锁 15 分钟、sys_login_log、权限 Redis 缓存（300s）与失效入口；
  `/auth/captcha|login|refresh|logout|me`；401/403 统一 Result + traceId；方法级 403。
- 测试：`mvn -B -ntp spotless:check test` → **32 tests，0 failures，7 classes**（Stage3AuthIntegrationTests 10 个；
  Stage 2 原有 22 个全部保留通过；测试 schema 已含 IAM 表与种子，test profile 用 InMemoryAuthStore，不连 Redis）。
- 真实联调（MySQL 26.7.0 + Compose Redis 7）：F 1–9 全部 PASS；captcha TTL 119s 且 Redis 有答案；登录返回 118
  权限；错密/未知用户同文案；第 5 次失败锁；无 token 401；/auth/me 200 + roles/权限/菜单树；旧 refresh 401；
  登出后旧 access 401；消息结构均带 traceId。验收后清理了 Redis `auth:*` 测试键（admin 已解锁），登录日志
  留下 7 失败 + 1 成功记录。详见 `HANDOFF.md` 的验收表。
- 依赖：Boot 4.0.11、Security 7.0.10、Redis starter（Lettuce 6.8.2）、JJWT 0.13.0、springdoc 3.0.3。
  JWT 选择 JJWT 的原因：自包含 HMAC 签发/验签，避免 oauth2 Resource Server/JWK 自动配置，便于 jti 黑名单和权限缓存。
- 超管仍为 `admin` / `Admin@123456`（BCrypt `$2a$10$`），无新迁移、未手改表结构。

## 未完成 / 已知限制

- Stage 4 未开始。角色/菜单/用户 CRUD、@DataScope、越权校验、权限矩阵文档都留给 Stage 4。
- 角色变更目前仅提供缓存失效入口 `PermissionService.evictUserPermissions(tenantId,userId)` 并已测试；尚无角色变更
  API，Stage 4 的写操作必须在提交后调用它，`JwtAuthenticationFilter` 每请求重新取权限，失效后即可生效。
- 登录只有 username、没有 tenantCode；`findUserByUsername` 按 id 取第一条，而 `sys_user` 唯一键是
  `(tenant_id,username)`，同名跨租户暂不能同时正常登录。Stage 4 需增加 tenantCode 或把登录用户名收敛为全局唯一。
- Stage 3 未改前端；Stage 5 接入时 accessToken 只能放内存，禁止 localStorage。
- `/placeholder` 现在无 token 为 401；`/test/**` 仅开关开启时可用；dev/test 模拟上下文仍需 `X-Test-Tenant-Id` +
  `X-Test-User-Id`（已无占位 admin 回退，建议两个头同时给）。
- 本地仍有 Stage 2 验收留下的 3 条软删 sys_config、7 条 sys_audit_log；Stage 3 验收留下 7 条失败 +1 条成功
  sys_login_log。Redis 的 auth:* 已清空。
- Compose 的 mysql 容器因本机 MySQL 26.7.0 占用 3306 未启动；Redis 在 Compose 中运行。

## 下一步

1. 从干净的 `main` 建 `stage-4`，先读 `docs/STAGES.md` Stage 4 和 HANDOFF 的 Stage 4 准备项，输出 ≤10 步计划。
2. 做部门树/用户/角色/菜单/权限/数据权限；所有变更成功后调用 `evictUserPermissions`；接口按权限码加
   `@PreAuthorize`，越权/跨租户用例与权限矩阵文档一起交付。
3. 决定并实现多租户登录定位（tenantCode 或全局唯一用户名），保持 `/auth/*` 现有响应字段和 32 个测试基线。

## 踩过的坑

- 改 `common` 后必须 `mvn -f backend/pom.xml install -DskipTests` 再 `-pl admin-api spring-boot:run`，否则加载旧 common。
- Boot 4 的 AOP starter 名是 `spring-boot-starter-aspectj`，不是 `spring-boot-starter-aop`；测试 MockMvc 注解在
  `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`；`starter-webmvc-test` 才有。
- Jackson 3：HTTP `JsonMapper` 是 `tools.jackson.databind.json.JsonMapper`；请求时间用 `LocalDateTime` 格式化。
- 测试 profile 只用 `test-schema.sql`（当前含 sys_config/sys_audit_log + 8 张 IAM 表）；Flyway 关闭，避免 MySQL 分区语法。
  测试 `@ActiveProfiles("test")` 不叠加 dev；`application-test.yml` 覆盖 JWT secret；关闭 Redis health indicator。
- 新增 `@MapperScan` 会让 MyBatis-Plus 自动 Mapper 扫描退让：`IamMapperConfig` 扫 IAM 包，`AdminMapperConfig` 显式扫
  `com.enterprise.platform.admin.test`，否则 TestConfigMapper 会 NoSuchBeanDefinition。
- Boot 4 安全自动配置在 `org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration`；
  已从 AdminApiApplication 排除，否则启动日志会生成默认内存用户密码（不用于我们的 JWT 链）。
- Spring Security 7 的 `AccessDeniedException` 会被 common `@RestControllerAdvice` 的 `Exception` 捕获为 500，除非在
  `GlobalExceptionHandler` 显式处理；已添加 AuthenticationException→401、AccessDeniedException→403。
- H2 自定义 mapper 结果行依赖 `map-underscore-to-camel-case: true`；新增 IAM `@Select` 都用该映射。
- 方法级 `@PreAuthorize` 入口用 `@AuthenticationPrincipal UserPrincipal`；`/auth/logout` 是受保护接口，非放行列表。
- Redis 在 Compose 容器内；本机无 redis-cli。读取用
  `docker compose exec -T redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --raw GET "key"'`，清理用 scan+DEL。
- Stage 2 trace 生成测试原用 `/placeholder`，Stage 3 已改为允许的 `/test/trace`；`/placeholder` 不再免认证。
