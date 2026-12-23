# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-23（Asia/Shanghai）
> 当前阶段：Stage 3 · 认证授权 ✅；下一步：Stage 4 · RBAC/组织/菜单/数据权限

## 阶段进度表（唯一事实来源：[docs/STAGES.md](./docs/STAGES.md)）

> 状态图例：⬜ 未开始 / 🟨 进行中 / ✅ 已完成。14 个开发阶段为 Stage 1–14，另保留 Stage 0 初始化阶段。

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 约束初始化 + 仓库骨架 | ✅ |
| Stage 1 | 数据库与 Flyway | ✅ |
| Stage 2 | 公共基础设施 | ✅ |
| Stage 3 | 认证授权 | ✅ |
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
- 后端：JDK 21 + Spring Boot 4.0.11 + Spring Security 7.0.10 + MyBatis-Plus 3.5.17 + MySQL 8.4 LTS + Redis 7 + Flyway 11.14.1 + springdoc-openapi 3.0.3 + MapStruct + Lombok
- 到 Stage 3 已接入：Web MVC、Actuator、springdoc、MyBatis-Plus、Flyway、mysql-connector-j、Validation、AspectJ（Boot 4 starter 名 `spring-boot-starter-aspectj`）、Jackson 3、Spring Security 7、Spring Data Redis（Lettuce 6.8.2）、JJWT 0.13.0
- 前端 Vue 3.5、Pinia、Vue Router 4.6.5、Element Plus、axios；MapStruct、Lombok 仍留待对应阶段接入，技术栈不替换。

## 下一步：Stage 4 · RBAC/组织/菜单/数据权限

Stage 4 目标：RBAC + 数据权限 + 动态菜单；详见 `docs/STAGES.md` Stage 4。准备项：

1. 开始前确认 `git status` 干净，从 `main` 新建 `stage-4`；按 AGENTS 先复述理解 + ≤10 步计划。
2. Stage 3 的权限缓存失效入口已经存在并测试：`PermissionService.evictUserPermissions(tenantId, userId)`（删除 Redis `auth:perm:{tenantId}:{userId}`）。Stage 4 在角色/角色权限分配/用户角色变更成功（事务提交后）必须调用；`JwtAuthenticationFilter` 每个请求从 `PermissionService` 重新取权限（先读 Redis 缓存，miss 查 `sys_user_role → sys_role_permission → sys_permission`），所以失效后下一次请求即生效。当前 `permission-cache-seconds=300`。
3. 复用现有权限码 `模块:资源:动作`、`sys_menu`（含 `M/C/F` 三类，`/auth/me` 的菜单树目前包含三类的授权节点）、`sys_role_menu`、`sys_role_permission`。新增管理接口默认走 Stage 3 的 authenticated/403 契约，并在方法上使用 `@PreAuthorize`。
4. 数据权限/租户归属：Stage 3 的 IAM 查询 `IamAuthMapper` 显式带 `tenant_id` 并 `@InterceptorIgnore(tenantLine = "true")`（登录时还没有 TenantContext）；Stage 4 不要误依赖租户拦截器给这些查询自动补条件，其他业务查询仍走 MyBatis-Plus 租户插件（忽略表仍只有 `sys_tenant`、`flyway_schema_history`）。
5. **多租户登录限制（待 Stage 4 决策）**：当前 `/auth/login` 只有 username，没有 tenantCode。`IamAuthMapper.findUserByUsername` 在 `deleted=0` 中按 `id` 取第一条；`sys_user` 唯一约束是 `(tenant_id, username)`，所以不同租户同名用户不能同时正常登录。当前默认租户只有 `admin`，Stage 3 验收未受影响。Stage 4 建议增加可选 `tenantCode`/租户选择，或把登录用户名收敛为全局唯一，并在 HANDOFF 记录迁移影响。
6. 保护已有契约：`Result`/`ErrorCode`/`UserPrincipal`/`TenantContext`/`CurrentUserProvider`/审计接口与 `/auth/*` 响应字段不要破坏；Stage 3 最终基线为 32 个测试（10 个认证集成测试 + 22 个既有测试）。
7. `/placeholder` 自 Stage 3 起需要认证（不带 token 返回 401）；`/test/**` 仅 `platform.test.enabled=true` 时放行（dev 默认 true，test profile true）。测试 profile 的 H2 schema 已包含 `sys_user/sys_role/sys_user_role/sys_permission/sys_role_permission/sys_menu/sys_role_menu/sys_login_log` 与 admin/角色/权限/菜单种子。
8. PASS 后更新 HANDOFF，commit → `--no-ff` 合并 `main` → tag `stage-4-done`。

## Stage 3 交付记录

### 依赖与配置

- `module-iam`：`spring-boot-starter-security`、`spring-boot-starter-data-redis`、`spring-boot-starter-webmvc`、`spring-boot-starter-validation`、`springdoc-openapi-starter-webmvc-api`；`admin-api` 新增 `module-iam` 依赖与 `spring-security-test` 测试依赖。
- JWT 选择 **JJWT 0.13.0**（`jjwt-api` / `jjwt-impl` / `jjwt-jackson`），未选 spring-security-oauth2-jose：自包含 HMAC-SHA256 访问令牌签发/验签，不需要 OAuth2 Resource Server/JWK/issuer 自动配置；与自定义 `SecurityFilterChain`、黑名单 jti、权限缓存完全可控。`jjwt-jackson` 使用 Jackson 2 运行时桥接（springdoc 已在依赖中提供 Jackson 2）。
- Redis 连接沿用 Stage 0 在 `application-dev.yml` 预留的 `spring.data.redis.host/port/password`（分别 `${REDIS_HOST}` / `${REDIS_PORT}` / `${REDIS_PASSWORD}`，database 0）；Stage 3 接入 Redis starter 后生效。
- `application.yml` 新增 `platform.security`：`jwt.secret=${JWT_SECRET}`、`access-token-seconds=1800`、`refresh-token-seconds=604800`、`captcha-ttl-seconds=120`、`login-max-failures=5`、`login-failure-window-seconds=900`、`login-lock-seconds=900`、`permission-cache-seconds=300`。`JWT_SECRET` 至少 32 字节；`.env`（忽略、不提交）已写入本地随机值，`.env.example` 新增占位。`application-test.yml` 覆盖测试 secret 并关闭 Redis health indicator。
- Boot 4 默认的 `UserDetailsServiceAutoConfiguration` 已排除（不再生成无用的默认内存用户/密码日志）。
- `common` 新增 `spring-security-core` 只为 `GlobalExceptionHandler` 能识别 `AccessDeniedException`/`AuthenticationException` 并统一转 403/401；未改 `Result`/`tenant`/`audit` 契约。

### 安全过滤链

- `module-iam` 提供 `SecurityConfig`：`@EnableWebSecurity`、`@EnableMethodSecurity`、CSRF 关闭、`SessionCreationPolicy.STATELESS`、form/basic/logout 关闭、默认 `anyRequest().authenticated()`。
- 放行：`/auth/login`、`/auth/captcha`、`/auth/refresh`、`/actuator/health`、`/swagger-ui.html`、`/swagger-ui/**`、`/v3/api-docs`、`/v3/api-docs/**`、`/webjars/**`、`/error`；`/test/**` 仅在 `platform.test.enabled=true` 时放行。`/auth/logout` 与 `/auth/me` 不在放行列表，必须带有效 Access Token。
- `JwtAuthenticationFilter`（`SecurityConfig` 内实例化，避免被 Boot 当普通 servlet filter 二次注册）：读取 `Authorization: Bearer ...` → `JwtService` 验签/验 exp/验 `tokenType=access` → 检查 `auth:blacklist:{jti}` → 从 `PermissionService` 读最新权限 → 写 `SecurityContext` + `TenantContext`，请求结束在 finally 恢复之前的 TenantContext。无效/过期/黑名单 token 不抛 500，继续到授权阶段由 EntryPoint 转 401。
- 自定义 `RestAuthenticationEntryPoint` / `RestAccessDeniedHandler`：401/403 写标准 `Result{code,message,data=null,traceId}` JSON；`TraceIdFilter` 仍最高优先级，所以 401/403 也有 `X-Trace-Id` 与 body `traceId`。`GlobalExceptionHandler` 新增Spring Security 异常处理，支持 `@PreAuthorize` 方法级 403 走同一 Result。
- `SecurityContextCurrentUserProvider` 实现 `CurrentUserProvider`，从 SecurityContext 的 `UserPrincipal` 取 `CurrentUser(userId, tenantId, username)`；无认证返回 null。Stage 2 的 `CurrentUserPlaceholderConfig` 和 `CurrentUserContextFilter` 已删除。`TenantContext` / `CurrentUserProvider` / 审计契约保持。
- `UserPrincipal` 实现 `UserDetails`，含 `userId`、`tenantId`、`username`、权限列表、jti、token 过期时间；权限码同时作为 GrantedAuthority。
- IAM 查询用 `IamAuthMapper`：显式 `tenant_id` 条件，并标注 `@InterceptorIgnore(tenantLine = "true")`；`IamMapperConfig` 扫描 `com.enterprise.platform.iam.mapper`，`AdminMapperConfig` 显式扫描 `com.enterprise.platform.admin.test`（显式 `@MapperScan` 会让 MyBatis-Plus 自动 Mapper 扫描退让，二者必须并存）。

### Access / Refresh Token、验证码、锁定、权限缓存

- Access Token：JWT HMAC-SHA256，30 分钟（1800s）；claims 含 `sub`、`userId`、`tenantId`、`username`、`jti`、`permissions`、`permDigest`（对排序权限码做 SHA-256）、`tokenType=access`、`iat`、`exp`。`JwtService` 提供签发与验签。
- Refresh Token：32 字节 `SecureRandom` → Base64URL；Redis 只存其 SHA-256 键，不存明文 raw token；TTL 7 天（604800s）；值为 `RefreshSession{userId,tenantId,username}` JSON。Refresh 用 Redis `GETDEL` 原子消费，旧 token 立即失效并发新 pair；重放旧 refresh 返回 401。
- 登出：对当前 Access 的 jti 写 `auth:blacklist:{jti}`，TTL = 剩余 Access 生命周期；若请求体带 `refreshToken` 亦删除对应 refresh key（`GETDEL`）。之后再用旧 Access 访问受保护接口为 401。
- 图形验证码：`CaptchaService` 生成 4 位码（排除易混字符），AWT PNG 转 base64；`auth:captcha:{uuid}` 保存答案，TTL 120s；登录 `GETDEL` 一次性消费，大小写不敏感；UUID 为标识。
- 登录：BCrypt 校验 `sys_user.password`；用户名不存在/密码错误/账号禁用统一返回 401 code=401 message=`用户名或密码错误`（HTTP 401 + 标准 Result，body 不含用户名/不存在提示），并记录登录日志。验证码错误：HTTP 400 code=400 message=`验证码错误或已过期`，不计密码失败次数。
- 失败锁定：按规范化小写 username 计数，900s 窗口；连续（累计）5 次失败设置 `auth:login:lock:{username}`（900s），返回 `账号已锁定，请稍后再试`（复用 `ErrorCode.UNAUTHORIZED` 401）；锁定期间即使密码正确也返回锁定文案；成功登录清失败计数。
- 登录日志：`LoginLogService` 写 `sys_login_log`（`id,tenant_id,user_id,username,login_type=PASSWORD,success,ip,user_agent,message`，created_at 等由 DB 默认）；成功/失败均写，日志不包含密码、验证码、token 明文；日志写失败只 WARN 不阻断登录。运行时证据：admin 成功 1 条、失败 7 条（含未知账号/锁定验证）。
- 权限缓存：`PermissionService` 按 `sys_user_role → sys_role_permission → sys_permission` 取有效权限码（role/permission status=1、deleted=0、tenant_id 显式过滤），Redis key `auth:perm:{tenantId}:{userId}` TTL 300s。`/auth/me` 返回角色码、权限码、按角色通过 `sys_role_menu` 过滤的 `sys_menu` 树（含目录/菜单/按钮节点）。`JwtAuthenticationFilter` 每请求重新读权限，因此角色变更后调用 `evictUserPermissions` 即生效；Stage 3 尚无角色变更 API，Stage 4 必须接入该入口。
- `/auth/me` 用户信息字段：id、tenantId、username、nickname、realName、deptId、mobile、email、avatar、status；**永不返回 password**。响应中的 `id`/`tenantId` 等 Long 由 Stage 2 Jackson 配置序列化为字符串。
- 前端 Stage 3 未改；Stage 5 接入时必须只在内存保存 accessToken，禁止 localStorage。

### `/auth` 接口契约

| 方法与路径 | 认证 | 请求 | 成功 `data` |
| --- | --- | --- | --- |
| `GET /auth/captcha` | 放行 | 无 | `{uuid, imageBase64}`（PNG） |
| `POST /auth/login` | 放行 | JSON `{username,password,uuid,code}` | `{accessToken,refreshToken,tokenType:"Bearer",expiresIn:1800,user,permissions}` |
| `POST /auth/refresh` | 放行 | JSON `{refreshToken}` | 同 login 响应（新 pair，旧 refresh 失效） |
| `POST /auth/logout` | Bearer | 可选 JSON `{refreshToken}` | `null`；当前 access jti 拉黑 |
| `GET /auth/me` | Bearer | 无 | `{user,roles,permissions,menus}`；menus 为 `MenuNode{id,parentId,menuName,menuType,routePath,componentPath,icon,permissionCode,sortNo,visible,children}` 树 |

- 错误统一 `{code,message,data,traceId}`：未认证 401、无权限 403、错密/锁定/refresh 无效 401、验证码错误 400、参数校验 400。未在 `ErrorCode` 新增枚举值。
- login 失败路径使用 `ErrorCode.UNAUTHORIZED`；lock 也用 401（`ErrorCode.UNAUTHORIZED`）+ 固定锁定文案；refresh 无效也用 401。前端应按 `message` 区分。

### Redis key 约定（Stage 3）

| Key | 值 | TTL / 消费 |
| --- | --- | --- |
| `auth:captcha:{uuid}` | 4 位答案（大写） | 120s；登录时 `GETDEL` 一次性消费 |
| `auth:login:fail:{normalizedUsername}` | 失败整数计数 | 首次递增设置 900s；成功登录删除 |
| `auth:login:lock:{normalizedUsername}` | `"1"` | 900s；命中时直接拒绝登录 |
| `auth:refresh:{sha256(rawRefreshToken)}` | `RefreshSession` JSON | 604800s；Refresh 轮换/登出 `GETDEL` 消费 |
| `auth:blacklist:{jti}` | `"1"` | 剩余 Access TTL（秒，精确到 exp）；每次 JWT 校验查 |
| `auth:perm:{tenantId}:{userId}` | 排序权限码，`\n` 连接 | 300s；角色变更调用 `evictUserPermissions` 删除 |

- 生产/dev：`RedisAuthStore`（`@Profile("!test")`，`StringRedisTemplate`）；test：`InMemoryAuthStore`（`@Profile("test")`，同一 key 规范 + 惰性 TTL 过期，不依赖外部 Redis）。`@ActiveProfiles("test")` 下不连 Redis。
- 本地验收后执行了 `auth:*` 键清理（解锁 admin、清 refresh/captcha/perm 缓存）；`sys_login_log` 保留 7 失败 + 1 成功运行时记录。未手改数据库结构。

### 测试

- `Stage3AuthIntegrationTests`（10 个用例）：验证码 PNG/Redis 存储、成功登录/claims/权限/登录日志、错密与未知账号统一文案、5 次失败锁定、无 token 401 标准 Result、带 token `/auth/me` 用户/权限/角色/菜单树、Refresh 轮换 + 旧 refresh 401、登出 access 拉黑 + refresh 失效、权限缓存失效钩子、方法级 403 标准 Result。
- 既有 22 个 Stage 2 测试全部保留并通过；更新 2 处安全化：`/placeholder` 改用 mock 认证（`.with(user("admin"))`），trace 生成用例改用放行的 `/test/trace`。
- H2 `test-schema.sql` 新增 `sys_user/sys_role/sys_user_role/sys_permission/sys_role_permission/sys_menu/sys_role_menu/sys_login_log`（含 admin BCrypt 种子、`SUPER_ADMIN`、4 个测试权限、菜单树）；不执行 Flyway。
- 最终命令：`cd backend && export JAVA_HOME=$(/usr/libexec/java_home -v 21) && mvn -B -ntp spotless:check test` → **32 tests, 0 failures, BUILD SUCCESS**（7 个测试类）。`Stage2InfrastructureIntegrationTests` 的 OpenAPI 断言新增 `/auth/login`、`/auth/me`，platform 分组路径包含 `/auth/**`。

### 验收证据（Stage 3，2026-12-23，真实 MySQL 26.7.0 + Compose Redis 7）

| # | 验收项 | 实测证据 | 结果 |
| --- | --- | --- | --- |
| 1 | `/auth/captcha` 返回标识/图片且 Redis 有值 | HTTP 200；`data.uuid=4f126927-3ae1-4992-8829-d69929cc96ea`；`imageBase64` 解码为合法 PNG；Redis `auth:captcha:{uuid}` 为 4 位答案，TTL 119s | ✅ |
| 2 | 正确登录 → 双令牌 + 用户 + 权限码 | HTTP 200；`tokenType=Bearer`、`expiresIn=1800`、`user.username=admin`；权限 118 个；JWT claims 有 userId/tenantId/jti/permissions/permDigest 等 | ✅ |
| 3 | 错密码统一错误，不泄露账号是否存在 | admin 错密与不存在用户均 HTTP 401、code 401、message=`用户名或密码错误`、data=null、有 traceId；响应不出现“不存在”或用户名 | ✅ |
| 4 | 连续错 N 次 → 锁定提示 | 错密后累计 5 次失败返回 `账号已锁定，请稍后再试`；锁定期正确密码仍被拒 | ✅ |
| 5 | 无 token `/auth/me` → 401 标准 JSON | HTTP 401，body 精确为 `{code,message,data,traceId}`，code=401，data=null，body traceId = `X-Trace-Id` | ✅ |
| 6 | 带 token `/auth/me` → 200 + 用户/权限/菜单树 | HTTP 200；user.username=admin，roles=`[SUPER_ADMIN]`，权限 118，8 个根菜单（工作台/系统管理/运营中心/审批流程/表单中心/客户关系/报表中心/平台扩展），含子节点 | ✅ |
| 7 | 轮换后旧 Refresh → 401 | 第一次 refresh 200 返回不同的 access/refresh；旧 refresh 再请求 401 code 401 message=`Refresh Token 无效或已过期` | ✅ |
| 8 | 登出后受保护接口 → 401 | logout 200；同一 access 再请求 `/auth/me` 401；该 refresh 再请求 `/auth/refresh` 401 | ✅ |
| 9 | `mvn test` 全绿（含测试数） | 最终 `mvn -B -ntp spotless:check test`：**32 tests, 0 failures, Errors 0, 7 classes** | ✅ |

**总评：PASS。最小修复清单：无。** 额外通过：方法级 `@PreAuthorize` 拒绝时走标准 403 Result、traceId 对齐；权限缓存可失效；OpenAPI platform 组包含 auth API；仅存在已知 Stage 4 设计项（多租户同名登录定位）。

### 当前代码/测试关键文件

- IAM：`backend/module-iam/src/main/java/com/enterprise/platform/iam/{config,security,store,service,mapper,dto,controller,util}/`
- 公共安全异常处理：`backend/common/src/main/java/com/enterprise/platform/common/exception/GlobalExceptionHandler.java`
- 启动/最新迁移前结构：`backend/admin-api/src/main/java/com/enterprise/platform/admin/AdminApiApplication.java`（排除 UserDetails 自动配置）、`config/AdminMapperConfig.java`（显式扫描 test mapper）、`config/OpenApiConfig.java`（platform 加 `/auth/**`）
- 测试：`backend/admin-api/src/test/java/com/enterprise/platform/admin/Stage3AuthIntegrationTests.java`、`Stage2InfrastructureIntegrationTests.java`、`AdminApiApplicationTests.java`；`src/test/resources/{application-test.yml,test-schema.sql}`
- 启动命令（Stage 3 已再次验证）：`cd backend && set -a; . ../.env; set +a; export JAVA_HOME=$(/usr/libexec/java_home -v 21); mvn -B -ntp install -DskipTests; mvn -B -ntp -pl admin-api spring-boot:run`
- **改 `common` 后必须重新 `mvn install -DskipTests`**，否则 `spring-boot:run` 会加载 `~/.m2` 的旧版 common。当前验收结束后 8080 后端已停止。

## 前置阶段记录（保留要点）

- Stage 1：Flyway V1–V4 已应用；28 张业务表 + `flyway_schema_history`（29）；V1 19 张平台表、V2 5 张 workflow、V3 4 张 CRM、V4 默认租户/部门/超管/角色 + 125 菜单/118 权限/10 类 33 条字典；`sys_audit_log` 月度 RANGE 分区（PK `(id, created_at)`）。验收 PASS；空库重放通过。
- **超管仍为 `admin`，明文口令仍为 `Admin@123456`**（BCrypt `$2a$10$`，60 字符）；仅本地开发，生产必须更换。Stage 3 未改种子/迁移，没有新增迁移。
- 本机使用 Homebrew MySQL 26.7.0（3306 被它占用，Compose 的 mysql 容器未启动）；Redis 使用 Compose 容器（`docker compose exec -T redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping'` 返回 PONG）。`application-dev.yml` 的 JDBC/Redis 变量来自本地 `.env`（不提交）。
- Stage 2 公共契约仍在：`Result<T>`/`PageResult<T>`/`ErrorCode`/BusinessException/GlobalExceptionHandler；`TenantContext` + `CurrentUser`；`@AuditLog` AOP + 虚拟线程快照 + `SensitiveDataMasker`；`TraceIdFilter`/MDC；Jackson 3（Long→String、时间格式、忽略未知字段）；MyBatis-Plus 租户拦截（忽略 `sys_tenant`、`flyway_schema_history`）+ 自动填充 + 逻辑删除/乐观锁/分页。
- Stage 2 的 `CurrentUserContextFilter` 与 `CurrentUserPlaceholderConfig` 已由 Stage 3 替代：普通请求由 `JwtAuthenticationFilter` 设置 TenantContext（finally 恢复）；dev/test 的 `TestContextFilter` 仍可通过 `X-Test-Tenant-Id` / `X-Test-User-Id` 覆盖（两头建议同时给；没有占位 admin 回退）。`/placeholder` 现在必须认证；`/test/**` 仅开关开启时放行。
- Stage 2 审计验证记录仍有效：`sys_audit_log` 保留 7 条测试审计；`request_params` 的 password/token/mobile 值均为 `***`；异步审计不依赖 ThreadLocal 继承。
- 旧技术栈草稿仍在 `stash@{0}`，未纳入当前代码。
- 已知历史数据：本地 API 逻辑删除了 3 条 `sys_config` 测试行（deleted=1）；`sys_audit_log` 7 条测试审计；Stage 3 运行时留下 `sys_login_log` 7 失败 + 1 成功记录。
