# Stage 14 · 安全专项与数据保护

> 阶段：Stage 14 ｜ 日期：2026-12-25 ｜ 分支：`stage-14`
> 约束：V1–V13 冻结（新增仅 `V14__perf_indexes.sql`）；不引 Spring Cloud / XXL-JOB；`@DataScope` 未扩散；未为性能削弱 BCrypt / 权限校验；密钥不入库。
> 关联：[`stage14-acceptance.md`](./stage14-acceptance.md)、[`stage14-performance.md`](./stage14-performance.md)、证据 `docs/evidence/stage14/`。

## 0. 新增回归测试一览（H2 + MockMvc，`@ActiveProfiles("test")`）

| 测试类 | 用例数 | 覆盖 |
| --- | --- | --- |
| `Stage14SecurityIntegrationTests` | 5 | 安全响应头/HSTS；手机号加密+API 解密+审计脱敏；SQL 注入尝试；无 Cookie 的 stateless API（CSRF 面）；无权限角色跨模块 403 |
| `Stage14DataProtectionTests` | 2 | 租户销毁（归档→软删→物理清理 + 默认租户保护 + 权限/审计）；日志留存按窗口分批清理 |
| `Stage14RateLimitIntegrationTests` | 1 | captcha / login / payment-callback 的低配额 429 + Retry-After + 统一 Result |
| `Stage14CacheUnitTests` | 3 | 字典 L1 命中/失效；报表 L1 命中；8 线程并发 miss 单飞（击穿）+ 空结果负缓存（穿透） |

- 最终全量：**后端 138 tests / 0 fail**（Stage 13 基线 127 + 11 新单测）；集成 `Stage13TestcontainersIT` 6/6、`Stage14*` 均通过；前端 **34 files / 149 tests**（+`markdown.spec` 4 条 XSS 用例）；E2E 7/7（RID `E14E2E`）。
- 既有越权/注入回归：Stage 4 `Stage4RbacIntegrationTests`（11：数据范围 5 角色、越权改、跨租户 404、tenantCode 登录等）、Stage 10 CRM、Stage 11 报表（数据集/看板/分享/行列权限/越权 403 等）、Stage 12 计费（跨租户 404、无权限 403、回调伪造签名 403、重放）、Stage 12-1 搜索/开放平台/知识库（越权 404、签名/重放/限流）、Stage 7 文件（签名 URL 时效/租户）**全部仍在 138 单测 + IT 中通过**。新增的无权限矩阵用例覆盖 report/file/billing/KB/CRM/workflow 8 个端点。

## 1. 注入

| 面 | 现有防护 | Stage 14 验证 |
| --- | --- | --- |
| 报表数据集 SQL | `ReportSqlValidator`：单条平铺 SELECT、JSqlParser AST、拒 `;`/注释/`${}`/`@`/UNION/WITH/DDL/DML/危险函数、表白名单 `allowed-table-prefixes`+`denied-tables`、`tenant_id` 注入、`:name` 绑定、超时/行数限制（Stage 11） | 新测试 `POST /report/datasets`：`… UNION SELECT id FROM sys_user` → **400**；`SELECT …; DELETE FROM crm_customer` → **400**；`DELETE FROM crm_customer` 原 Stage11 已覆盖 |
| 排序字段 | `AdminQuerySupport.applyOrder` 白名单（SORTS map）；非法字段拒绝/忽略 | 新测试 `GET /crm/customers?sortBy=id desc; drop table crm_customer` → 200/400，`crm_customer` 行数与表存在不变 |
| keyword/搜索 | MyBatis `#{}` 绑定参数（LIKE 参数化）；全局搜索 `SearchService` 参数化 + `permissionCode`/data-scope/KB ACL 过滤 | 新测试 `keyword="' OR 1=1 --"`（CRM）→ 0 行（<全部行）；`/search?keyword=' OR 1=1 --` → 200 且响应不含 `sys_user`/`admin@example.com` 泄漏 |
| 命令注入 | 代码库无 `Runtime.exec`/`ProcessBuilder`/Shell 调用（grep 验证 0 命中）；导入/导出用 Java API | grep |
| XSS（KB Markdown） | `utils/markdown.ts` 先 `escapeHtml` 再仅生成白名单标签（h1-6/pre/code/strong/em/a/blockquote/li/ul/br）；链接仅 `https?://` 或根相对路径，`rel=noopener noreferrer`；Vue 模板默认转义 | 新 `markdown.spec.ts`（4）：`<script>`、`<img onerror>` 均被转义不产生标签；`javascript:`/`data:` 链接不生成 `<a>`；代码块内 `<script>` 保持 `&lt;script&gt;` |
| CSRF | 纯 Bearer 无 Cookie；Access token 内存、Refresh token sessionStorage；Spring Security `csrf.disable()` + `STATELESS`（无 session 可挟持） | 新测试：仅 `JSESSIONID` Cookie 访问 `/auth/me` → **401**；登录响应无 `Set-Cookie`；Bearer 正常 200 |

> 说明：`/system/users` 列表不接受 keyword 参数（其仅按租户列用户 + 包级权限），因此没有 keyword SQL 面；排序白名单已覆盖。CSV/Excel 导出内容经 `SensitiveDataMasker` 处理并转义（Stage 7 既有测试）。

## 2. 越权（水平 / 垂直）

- 复用 Stage 4：`roleDataScopesProduceDifferentCustomerResultSets`（ALL/DEPT/DEPT_AND_CHILDREN/SELF/CUSTOM 五范围）、`outOfScopeUpdatesAreRejectedAndDataStaysUnchanged`、`crossTenantReadAndUpdateAreDenied`、`tenantCodeSelectsTenantAndOldLoginContractStillWorks` 全部通过（138 中）。
- Stage 14 新增垂直越权矩阵：创建**无任何权限**的角色 + 用户并登录 → `GET /report/datasets`、`/report/dashboards/available`、`/files`、`/billing/bills`、`/billing/plans`、`/kb/spaces`、`/crm/customers`、`/workflow/tasks/todo` 全部 **403**；同端点 SUPER_ADMIN 200。
- 跨租户：Stage 13 IT（真实 MySQL）租户 1 读租户 2 用户 404/列表不可见/越权更新 404 且数据不变；计费/报表/文件/KB 的跨租户 404 与权限 403 在对应既有测试中保持通过。
- 关键接口仍全部 `@PreAuthorize` + tenant 过滤；`@DataScope` 使用范围未扩大（CRM 与 `/system/users` 列表）。
- `/kb` 分享/文档访问：`KbAccess` 与搜索共用 helper（原有，通过）。`/report` 看板 `visibleRoleIds`、分享 token 失效逻辑（原有，通过）。
- 新增破坏性端点 `POST /system/tenants/{id}/purge`：仅 `system:tenant:delete`（默认仅 SUPER_ADMIN，V4 已有权限 ID 5005）；默认租户 1 → 400；未知租户 404；缺 reason 400；无权限角色 403（走矩阵）。

## 3. 敏感字段（加密存储 + 输出脱敏）

| 数据 | 存储 | 说明 |
| --- | --- | --- |
| 登录密码 | BCrypt（cost 10） | 既有；未降低强度 |
| Open AppSecret / Webhook secret | AES-256-GCM（`OPEN_MASTER_KEY`，`v1:` 前缀），仅创建/轮换返回一次 | 既有（Stage 12-1） |
| OAuth2 code / access token | SHA-256 摘要存储 | 既有（Stage 12-1） |
| `sys_user.mobile` | **新增 AES-256-GCM 字段加密**：`enc:v1:<base64(iv12‖ciphertext‖tag16)>`；随机 IV（同明文两次密文不同） | Stage 14：`common.crypto.FieldCipher`；key = SHA-256(`FIELD_ENCRYPTION_KEY`，空则回退 JWT secret 仅本地/测试)；`UserAdminService` 写入前加密/读取时解密（`/system/users` 列表、`/auth/me`）；V14 将 mobile 列扩为 VARCHAR(255)。**兼容历史明文**：无 `enc:v1:` 前缀按明文读；新写入/更新均加密 |
| 日志/审计/导出中的敏感值 | `SensitiveDataMasker`：JSON 敏感键（password/passwd/pwd/token/secret/mobile/phone）→ `"***"`；中文手机号正则 → `***`；审计切面持久化前、审计/登录日志 Excel 导出时调用 | 既有 + Stage 14 新测试：创建 CRM 客户 `phone=13912345678` → `sys_audit_log.request_params` 不含原手机号、含 `***`、全表 `LIKE '%13912345678%'` 计数为 0 |

- test 证据：`Stage14SecurityIntegrationTests.mobileIsEncryptedAtRestDecryptedForApiAndPhoneMaskedInAuditLog`：创建用户 mobile=13812345678 → DB `mobile` 以 `enc:v1:` 开头且不含明文，`WHERE mobile='13812345678'` 计数 0（随机 IV ⇒ 不可等值检索）；API 返回解密后的明文；审计 phone 脱敏。
- **残留（如实）**：
  - `crm_contact.mobile` / `crm_customer.phone` 仍为明文存储（仅审计/导出脱敏）；`sys_user.mobile` 已加密但**历史存量行不回填**（读取兼容；下次更新才加密）→ 未新增启动回填，避免影响既有数据；建议后续用一次性迁移/后台任务加密回填。
  - 身份证号字段当前模型中不存在（无 `id_card` 列），因此无需加密；如后续新增需复用 `FieldCipher`。
  - `billing_payment_callback_log` 保留原始回调体（对账/重放需要），未加密/脱敏（其中不含卡号，只有支付单号/交易号/金额）；建议后续改为密文或限制访问。
  - 密钥轮换未实现（轮换需同时保留旧 key 解密）。
  - 字段加密未启用确定性加密 → 无法按手机号等值查询；`sys_user` 登录不依赖手机号（仅用户名），无影响。

## 4. 安全响应头 / CSP / HSTS

- **后端**：新增 `common.web.SecurityHeadersFilter`（order HIGHEST+20，每个响应）：`X-Content-Type-Options: nosniff`、`X-Frame-Options: DENY`、`Referrer-Policy: no-referrer`、`Permissions-Policy: geolocation=(), microphone=(), camera=()`、`Content-Security-Policy: default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'`；`Strict-Transport-Security: max-age=31536000; includeSubDomains` **仅在 HTTPS**（`request.isSecure()` 或 `X-Forwarded-Proto: https`，明文 HTTP 不发 HSTS）。
- **Nginx（Stage 13 已有，本阶段启用 HSTS）**：`deploy/nginx/snippets/security-headers.conf`（CSP 允许 Sentry ingest、ws/wss；`script-src 'self'`）、`https.conf.template` 的 TLS server 现在 **启用 HSTS**（仅 443 block；HTTP 80 无 HSTS）。Stage 13 已实测 security headers/SPA/反代/缓存，TLS 模板自签 4/4；本阶段只增 `Strict-Transport-Security` 一行（`nginx -t` 语法在 CI/image build 中验证）。
- 测试：`securityHeadersArePresentAndHstsOnlyOnHttps`：plain → 5 头 + 无 HSTS；`X-Forwarded-Proto: https` → HSTS；401 错误响应同样带头。

## 5. 限流防刷与失效锁定

- **新增 `AbuseRateLimitFilter` + `RateLimitCounter`**（module-iam，order HIGHEST+30，位于 JWT 前）：
  - 桶：`/auth/captcha` 120/min/IP、`/auth/login` 60/min/IP、`/billing/public/payment-callback` 120/min/IP（`RATE_LIMIT_*` 环境变量可调，dev/prod 默认启用；H2 测试 profile 默认关闭，不影响既有测试）。
  - 固定窗口 60s：Redis `INCR rl:{bucket}:{ip}:{window}` + 首次 `EXPIRE 60`（多实例共享；无 Redis 自动回退每实例内存窗口，fail-open 不因 Redis 故障阻断登录）；IP 取 `X-Real-IP`（Nginx 覆写为真实客户端地址）否则 `remoteAddr`。
  - 超限：HTTP **429** + `Retry-After`（秒）+ `X-RateLimit-Limit` + 统一 Result `{code:429,message:"请求过于频繁，请稍后重试",data:null,traceId}`；响应仍带安全头/traceId。
  - 测试 `Stage14RateLimitIntegrationTests`（低配额上下文 captcha=2/login=2/callback=2）：captcha 第 3 次 429、login 第 3 次 429、callback 第 3 次 429；前两次正常；`Retry-After`/`X-RateLimit-Limit` 非空。
- **失效锁定（既有）**：Stage 3 登录失败锁定（默认 5 次/15 分钟窗口，锁 900s，`platform.security.login-*`）；失败计数/锁定在 Redis/内存 AuthStore，测试在 Stage 3 集成测试中保持通过。
- **开放平台限流（既有）**：`OpenRateLimiter` 按 app/分钟 Redis 固定窗口 → 429 + `Retry-After` + `X-RateLimit-*`（Stage 12-1 测试通过）。
- **支付回调防重放（既有）**：HMAC-SHA256 + timestamp ±300s + Redis nonce SETNX（600s）+ `paymentNo:callbackId` 唯一幂等（Stage 12-2 E2E/IT 已验；伪造签名 403 + `INVALID/REJECTED` 日志）。
- 其它：Nginx 边缘 `/actuator/**` 404；`/test/**` 仅 `TEST_ENDPOINTS_ENABLED=true` 时启用，prod 默认 false；BCrypt 登录失败不返回用户是否存在（既有）。

## 6. 依赖漏洞

- `aquasec/trivy:0.62.1 fs --scanners vuln,secret --severity HIGH,CRITICAL --ignore-unfixed`（仓库，排除 `node_modules/dist/target/coverage/docs/evidence/perf/results`）：**19 个语言依赖文件**（pnpm-lock / pom.xml 等）→ **HIGH/CRITICAL 漏洞 0，secret 0**（`trivy-summary.json`、`trivy-fs.json`）。测试运行输出无高危。
- 新增 `.github/dependabot.yml`：maven（backend）、npm（根）、github-actions、docker（backend 与根）每周更新/分组，作为持续漏洞治理。
- CI（Stage 13 `.github/workflows/ci.yml`）的 `docker` job 仍执行 Trivy CRITICAL 门禁 + HIGH/CRITICAL 报告 + 镜像扫描（Trivy 镜像扫描本地未重跑；本次 fs 依赖扫描替代执行）。
- 说明：Trivy DB 首次下载 ~149MB 中途失败一次，重试成功（缓存）；扫描结果仅代表扫描时刻的漏洞库。

## 7. 文件上传

- 既有（module-file，Stage 7 测试保持通过）：
  - 扩展名白名单 `platform.file.allowed-extensions`（jpg/jpeg/png/gif/webp/bmp/pdf/txt/md/csv/xlsx/xls/docx/doc/pptx/ppt/zip/mp4/mp3/json/xml）+ Content-Type 白名单 `allowed-content-types`（去参数、小写、逐项比对）；
  - 大小上限 `max-size`（默认 1GB）、分片大小/数量/块序号校验、sha256 完整性（秒传/完成校验）、文件名非法字符校验；
  - 短时效签名 URL：下载 60s、上传 900s（`FileUrlSigner` HMAC）、上传会话 86400s；`/files/signed-download` 公开但短时签名校验（Stage 7/12 E2E 已验证）。
- **残留**：未做文件魔数（magic bytes）内容嗅探——类型判断基于扩展名 + 客户端声明 Content-Type 白名单 + 大小/分片校验（服务端未读取内容校验真实格式）。列为后续（Stage 15/backlog），对图片/文档类可增加 `ImageIO`/PDF magic 检查。

## 8. 数据保护与合规

### 8.1 租户销毁流程（软删 → 归档 → 物理清理）

- 接口：`POST /system/tenants/{id}/purge`，body `{reason}`（必填 ≤500），`@PreAuthorize("hasAuthority('system:tenant:delete')")`（默认 SUPER_ADMIN，V4 权限 5005），`@AuditLog(module="system", action="tenant-purge", resource="sys_tenant")`。
- `TenantLifecycleService.purge`（单事务）：
  1. 保护：`id==1` 默认租户 → 400「默认租户不可销毁」；租户不存在 → 404；缺 reason → 400；
  2. 发现所有含 `tenant_id` 列的表（`information_schema.columns`，`LOWER(table_schema)=LOWER(SCHEMA())`，排除 `sys_tenant_archive`），读取该租户全部行；
  3. 写归档：`sys_tenant_archive`（V14 新表）保存 `table_counts_json`（每表行数）+ `archive_json`（全量行 JSON + `_tenant` 元数据）+ `status=ARCHIVED` + `reason` + `created_at`（`IdWorker` 雪花 id）；归档在本事务内先落；
  4. **软删**：`UPDATE sys_tenant SET status=0, deleted=1, updated_at=now`；
  5. **物理清理**：对所有租户表 `DELETE … WHERE tenant_id=?`（含 sys_tenant 自身），累计 `deletedRows` 返回；日志 WARN 记录 tenantId/code/archivedRows/deletedRows/archiveId/traceId。
- 测试 `Stage14DataProtectionTests`：插入第二租户 + 用户 → 调 purge → 200，`tenantCode`、`totalArchivedRows≥2`、`tableCounts{sys_user,sys_tenant}`、`archiveId`；DB 中该租户所有行（含 sys_tenant）为 0；archive 行存在且含用户名/租户名 JSON、`created_by/created_at` 非空、状态 ARCHIVED；`sys_audit_log` 有 `tenant-purge` 行；默认租户 400、未知租户 404、缺 reason 400。
- 后端无物理外键（既有规范）→ 无需级联；`sys_tenant_archive` 不在租户表清理循环中（`LOWER(table_name) <> 'sys_tenant_archive'`）。
- 说明：归档为 DB 内 LONGTEXT 全量 JSON；超大租户建议改为对象存储分片导出（未实现，留扩展点）。审计/登录日志是全局表（tenant_id 会随行删除？`sys_audit_log` 含 tenant_id → 会被删除；合规上属于该租户数据，归档里包含）。`flyway_schema_history` 无 tenant_id，不受影响。

### 8.2 日志留存

- `LogRetentionService`（module-iam，`@Scheduled(cron="${platform.security.log-retention.cron:0 30 3 * * *}")`）+ 配置 `platform.security.log-retention.*`：`enabled`（dev/prod true，H2 默认 false）、`audit-days=180`、`login-days=90`、`batch-size=5000`、`cron`。
- `cleanup()`：按 `created_at < now - days` 分批（每批 5000，按 id 选再 IN 删除）删除 `sys_audit_log` / `sys_login_log`；返回每表删除数；定时任务失败只 WARN 不抛出。
- 测试 `Stage14DataProtectionTests.logRetentionDeletesOnlyRowsOlderThanTheConfiguredWindow`：插入 400 天前 / 当前 login log → cleanup 只删旧行，新行保留，重复执行幂等。
- 审计 / 登录日志 Excel 导出均经 `SensitiveDataMasker`（既有 Stage 7）→ 脱敏导出。
- 说明：审计日志是安全取证数据，留存窗口可配；生产按等保/合规要求调整（如 ≥180 天）；`cleanup()` 未做归档再删（日志可按需先导出归档）。

### 8.3 导出审计与其它

- 审计/登录日志导出接口在 `AuditLogAdminController` / `LoginLogAdminController`；导出经 `LogExcelExporter` 脱敏（`SensitiveDataMasker`）；`@PreAuthorize` 使用 `system:audit:export` / `system:loginlog:export`（SUPER_ADMIN）。导出非写操作，未单独 `@AuditLog`——若需“谁导出了哪些数据”可后续在导出方法加审计注解/计数（记为 backlog）。
- 登录日志记录 IP/UA/失败原因；登录失败信息不回显密码；`TEST_ENDPOINTS_ENABLED=false` 生产；H2 test 端点仅测试 profile。
- 密钥：`.env`/`.pem`/`.key` 均 gitignore（Stage 13 已设）；`FIELD_ENCRYPTION_KEY` 加入 `.env.example` 说明（生产必须独立设置）。

## 9. 已知边界 / 未闭环（如实）

1. `crm_contact.mobile`、`crm_customer.phone` 等 CRM 手机号仍明文存储（仅审计/导出脱敏）；`sys_user.mobile` 历史存量未回填加密。
2. 文件上传未做魔数内容嗅探；Content-Type 为客户端声明（白名单 + 扩展名 + 大小约束）。
3. 未接入外部 WAF/IDS；限流仅针对 captcha/login/payment-callback 桶 + 开放平台既有 limiter；未对全部 API 做统一全局限流（读接口依靠分页/超时）。
4. 无正式 CSRF token 机制（理由：纯 Bearer、无 Cookie 会话）；若未来增加 Cookie 认证需启用 CSRF 或 SameSite。
5. `billing_payment_callback_log` 原始回调体未加密；FieldCipher 密钥轮换未实现；无身份证字段。
6. 导出操作未记录审计事件（导出内容已脱敏）。
7. Trivy 镜像扫描仍只在 CI（Stage 13 配置）；本阶段新增的本地 `trivy fs` 依赖扫描无 HIGH/CRITICAL（19 个依赖文件）。Dependabot 需 GitHub 仓库启用后才生效。
8. 安全响应头 HSTS 生效需 HTTPS 终结（Nginx TLS 或上游代理）；HTTP-only 本地/开发不发 HSTS。
