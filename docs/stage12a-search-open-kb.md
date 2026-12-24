# Stage 12-1 · 统一搜索 / 开放平台 / 知识库 —— 设计、接口与安全说明

> 范围：Stage 12 子项 **12-1（搜索 + 开放平台 + 知识库）**。计费（12-2）不在本子项范围内，准备项见 `HANDOFF.md`。
>
> 约束：模块化单体；不引入 Spring Cloud / XXL-JOB；不修改 V1–V11 迁移；`@DataScope` **未扩散**（仍只在 CRM 与既有 `/system/users` 列表）；复用 `@AuditLog`、WebSocket 通知基础设施、`JobScheduler`、FileStorage、ProTable。

## 1. 模块与依赖

| 模块 | 职责 | 依赖 |
| --- | --- | --- |
| `module-search` | `SearchEngine` 抽象、MySQL FULLTEXT 实现、可选 Elasticsearch 镜像、事件后置索引、权限过滤全局搜索、索引重建 SPI | `common`、`module-iam` |
| `module-open` | AppKey/AppSecret 生命周期、HMAC 签名 API、防重放、Redis 限流、OAuth2 授权码、Webhook 订阅/投递/重试/日志、公开开发者文档 | `common`、`module-iam` |
| `module-kb` | 知识库空间、文档树（目录/Markdown 文档）、草稿/发布、版本历史/回滚、空间/角色/文档可见性、搜索同步 | `common`、`module-iam`、`module-search` |
| `module-crm` 增量 | 客户/商机写操作发布 `SearchDocumentChangedEvent`（after-commit 索引）+ `BusinessEvent`（Webhook）；实现 `SearchIndexContributor`（重建 CRM 索引）；不跨模块查表 | +`module-search` |
| `admin-api` | 引入上述三个模块；`SecurityConfig` 放行公开路径 `/open/api/**`、`/open/oauth/**`、`/open/docs[/**]`；其余管理接口仍需 JWT + `@PreAuthorize` | — |

没有新增 Maven 依赖（ES 适配器使用 JDK `HttpClient`，JSON 使用已有 Jackson 3 `JsonMapper`）；前端无新增依赖（Markdown 为自研安全渲染器）。

## 2. Flyway V12（`V12__search_open_kb.sql`；V1–V11 未动）

9 张新表（全部含 tenant / created_by / created_at / updated_by / updated_at / deleted / version；无物理外键；单表索引 ≤ 2 个普通索引 + 唯一/主键）：

| 表 | 关键字段 |
| --- | --- |
| `search_document` | `doc_type`(CUSTOMER/OPPORTUNITY/KB_DOC)、`doc_id`、`title`、`content`、`url`、`permission_code`、CRM 作用域列 `owner_id/dept_id/resource_created_by`、KB 可见性列 `space_id/space_owner_id/space_visibility/space_roles_json/doc_visibility/doc_roles_json`；`uk_search_doc(tenant_id,doc_type,doc_id)`；**`FULLTEXT KEY ft_search_content(title,content) WITH PARSER ngram`** |
| `open_app` | `app_name`、`app_key`（全局唯一）、`secret_cipher`（AES-256-GCM，`v1:` 前缀）、`secret_prefix`、`redirect_uris`、`scopes`、`rate_limit_per_minute`、`status`(ENABLED/DISABLED)、`owner_id` |
| `open_oauth_code` | `app_id`、`code_hash`(SHA-256)、`user_id`、`redirect_uri`、`scopes`、`expires_at`、`used`、`used_at`；`uk_open_code_hash` |
| `open_oauth_token` | `app_id`、`user_id`、`token_hash`(SHA-256)、`scopes`、`expires_at`、`revoked`；`uk_open_token_hash` |
| `open_webhook` | `app_id`、`webhook_name`、`url`、`event_types`（逗号分隔，`*` 为全部）、`secret_cipher`、`status` |
| `open_webhook_delivery` | `webhook_id`、`event_id`、`event_type`、`payload_json`、`status`(PENDING/SUCCESS/FAILED)、`attempts`、`max_attempts`、`next_retry_at`、`last_http_status`、`last_error`、`response_body`、`delivered_at`；`idx_open_delivery_webhook(tenant,webhook,created_at)`、`idx_open_delivery_retry(status,next_retry_at)` |
| `kb_space` | `space_name`、`description`、`visibility`(PUBLIC/ROLES/PRIVATE)、`visible_roles_json`、`owner_id` |
| `kb_doc` | `space_id`、`parent_id`(0=根)、`doc_name`、`doc_type`(DIR/DOC)、`content`(Markdown)、`visibility`(INHERIT/RESTRICTED/PRIVATE)、`visible_roles_json`、`status`(DRAFT/PUBLISHED)、`current_version`、`published_version`、`sort_no` |
| `kb_doc_version` | `doc_id`、`version_no`、`doc_name`、`content`、`remark`；`uk_kb_version_doc(tenant,doc,version)`（只追加） |

**权限 20 个（ID 5139–5158，全部授 SUPER_ADMIN role1，role_permission 139–158）**：

- search（2）：`search:global:use`、`search:index:rebuild`。（V4 既有 `search:global:query` 占位与旧菜单 `1116 /extend/search` 保留未改，本子项使用新码。）
- open（8）：`open:app:list/create/update/delete`、`open:webhook:list/create/update/delete`。
- kb（10）：`kb:space:list/create/update/delete`、`kb:doc:list/read/edit/publish/rollback/delete`。

**新菜单 5 个**：`1150` 开放平台目录 `/open`（M）、`1151` 应用管理 `/open/app` → `open/app/index`（open:app:list）、`1152` Webhook `/open/webhook` → `open/webhook/index`（open:webhook:list）、`1160` 知识库目录 `/kb`（M）、`1161` 知识库 `/kb/doc` → `kb/index`（kb:doc:list）；role_menu 150–154。真实库最终：`sys_permission` **158**（新增 20；search/open/kb module 分别为 3/8/10，其中 1 个 search 是 V4 旧码）、有效菜单 **154**、role1 权限/菜单 **158/154**、`sys_role_menu` 新增 5。

> 测试 H2 schema（`admin-api/src/test/resources/test-schema.sql`）同步追加 9 张表与 20 个权限（201–220，role1 201–220）；H2 下 `search_document` 是普通表，FULLTEXT 语法只存在于真实 MySQL V12。

## 3. 统一搜索（A）

### 3.1 抽象与实现

`com.enterprise.platform.search.service.SearchEngine`：`index / update / delete / search / deleteTenant`。

- **`MysqlFullTextSearchEngine`（默认、canonical）**：写 `search_document`（`UPDATE` 未命中则 `INSERT`；`uk_search_doc` 保证一文档一行；删除是 `deleted=1`）。MySQL 上用 `MATCH(title,content) AGAINST(? IN BOOLEAN MODE)`（`ngram` parser），`WHERE tenant_id=? AND doc_type IN (...)` 并 `ORDER BY score DESC, updated_at DESC LIMIT ?`；查询词清洗后逐 token 加 `*`。短词/无命中时在同一 MySQL 索引上退化到 `LOWER(title/content) LIKE` 有界扫描（仍然带 tenant + type 条件）。非 MySQL（H2 测试）直接走 LIKE，`CAST(content AS VARCHAR)` 兼容 CLOB。**真实库用 `information_schema.statistics` 与 `SHOW CREATE TABLE` 证明 FULLTEXT + ngram 存在**。
- **`ElasticsearchSearchEngine`（可选，默认关闭）**：`platform.search.es-enabled=true` 且 `es-url` 非空时由配置注册 bean；用 JDK `HttpClient` 写 `/{index}/_doc/{tenant:type:id}?refresh=true`、删、`delete_by_query` 与 `_search`（bool filter term tenantId/terms docType + multi_match title^2,content）。`SearchIndexService` 始终写 MySQL，并对 ES 做 best-effort 镜像；镜像失败只 WARN，不阻断业务写。`SearchService` 配置了 ES 时逐类型调 ES，查询抛异常立即回退到 MySQL FULLTEXT（响应 `engine=mysql`）；未配置/关闭 ES 永远走 MySQL。**未配置 ES 不报错，自动降级到 MySQL；ES 不可达也不会中断搜索**。可用 `SEARCH_ES_*` 配置，无需新服务依赖。
- **`SearchIndexService`**：写 MySQL → 可选 ES → 失败日志；`rebuild(tenantId)` 清空 tenant 文档（soft delete）→ 可选 ES delete_by_query → 调全部 `SearchIndexContributor` 重建（SPI，业务模块各自查自己的表）：`crm` 重建客户+商机，`knowledge-base` 重建 PUBLISHED KB_DOC。

### 3.2 同步策略

- CRM 写（`CrmCustomerService.create/update/delete/transfer/batchDelete`、`CrmOpportunityService.create/update/delete/moveStage`）在**业务事务内**发布 `SearchDocumentChangedEvent` 与 `BusinessEvent`；`SearchIndexEventListener` 用 `@TransactionalEventListener(phase=AFTER_COMMIT, fallbackExecution=true)` 才写索引，**回滚不会留下幽灵文档**。客户转移同时重索引其商机（owner/dept 同步）；删除写软删索引。
- 知识库：`KbDocService.publish/rollback` 发布 index 事件；`update` 把已发布文档改回 DRAFT 并发布 remove 事件；`delete` remove；空间可见性/角色变更 `KbSpaceService.update` 对该空间全部文档重新发布 index/remove 事件，保证 ACL 变更后索引立即一致。
- 索引失败只记录 ERROR，不反向失败已提交的业务写；运维 `POST /search/rebuild` 可恢复全量索引（每个 contributor 自己提供）。
- `SearchDocument.permission_code`（CUSTOMER→`crm:customer:list`、OPPORTUNITY→`crm:opportunity:list`、KB_DOC→`kb:doc:read`）。**搜索时每命中先校验调用者持有该权限码，再做行级/文档级过滤**。

### 3.3 权限过滤（`SearchVisibility` 单一真源）

- CRM CUSTOMER/OPPORTUNITY（与列表 `DataScopeCriteria` 完全一致）：`ALL` 全可见；`SELF` 用 `resource_created_by`（源记录 created_by）；`DEPT` 用 `dept_id = resolved.deptId`；`DEPT_AND_CHILDREN/CUSTOM` 用 `dept_id IN deptIds`。搜索服务注入 IAM `DataScopeResolver.current()`，**不新增 `@DataScope` 注解**。
- KB_DOC：先判空间，再判文档：
  - 空间：`PUBLIC` 通过；`ROLES` 与 `visible_roles_json` 有交集；`PRIVATE` 仅 `owner_id` 或文档 `resource_created_by`。
  - 文档：`INHERIT` 仅继承空间；`RESTRICTED` 创建人或 `visible_roles_json` 有交集；`PRIVATE` 仅创建人。
  - 草稿：直接 API 可见性额外要求创建人或有 `kb:doc:edit`/`kb:doc:publish` 的编辑者；**搜索索引永远不包含 DRAFT**。
- `module-kb` 的读/列表/树使用同一个 `SearchVisibility.kbVisible`（通过 `KbAccess` 构造同一 `SearchDocument` 视图），搜索与 API/树在权限上不会分叉；越权统一 404（不泄漏存在性），无权限码 403。

### 3.4 接口

| 接口 | 权限 | 说明 |
| --- | --- | --- |
| `GET /search?keyword=&types=&limit=` | `search:global:use` | 关键词非空 ≤100；`types` 可选 `CUSTOMER,OPPORTUNITY,KB_DOC`；limit 1–50 默认 20；返回 `{keyword,total,groups:[{type,label,total,items:[{type,id,title,snippet,url,permissionCode}]}],engine,tookMs}`，只返回非空组；每类型最多 limit 条；snippet 去 Markdown 标记、截断 160 字。 |
| `POST /search/rebuild` | `search:index:rebuild` + `@AuditLog(module="search",action="index-rebuild")` | 清空当前 tenant 后调用 contributors；返回 `{tenantId,indexed,contributors:{crm,knowledge-base},tookMs}`。 |
| 搜索入口 | 已登录 | 顶栏 `GlobalSearch.vue` 按钮 + `⌘K`/`Ctrl+K` 切换；弹窗 append-to-body；按分类显示 hits，点击 `router.push(hit.url)`。 |

## 4. 开放平台（B）

### 4.1 AppKey / AppSecret

- `app_key`：`ak_` + 18 random bytes(base64url)，全局唯一（`uk_open_app_key`）；`app_secret`：`sk_` + 24 random bytes(base64url)，仅 **create / rotate-secret** 响应中返回一次，`AppView`/`GET`/列表永不返回 secret/cipher。DB 仅存 AES-256-GCM 密文（`v1:` + base64(iv12+ciphertext+tag16)）；`secret_prefix` 只用于页面识别（前 8 位左右）。
- 密钥派生：`SHA-256(OPEN_MASTER_KEY)` → AES-256 key。`platform.open.master-key` 默认 `${OPEN_MASTER_KEY:...local fallback...}`；生产必须注入高熵 `OPEN_MASTER_KEY`。`OpenCryptoService.secretMatches` 用 constant-time 比较。
- 生命周期：`GET /open/apps`（open:app:list）、`GET /open/apps/{id}`、`POST /open/apps`（open:app:create；@AuditLog）、`PUT /open/apps/{id}`（update）、`POST /{id}/enable|disable`（update）、`POST /{id}/rotate-secret`（update，旧 secret 立即失效）、`DELETE /{id}`（delete）。禁用后签名过滤、OAuth token 与 userinfo 都拒绝（401）。
- 管理写操作均 `@AuditLog(module="open", action=...)`；租户归属用 mapper tenant + 显式 tenant 校验（404）。

### 4.2 签名 API（`/open/api/**` 独立入口）

`OpenApiSignatureFilter`（`OncePerRequestFilter`，只作用于 `/open/api/**`）：
- 请求头：`X-App-Key`、`X-Timestamp`（Unix **秒**）、`X-Nonce`（8–128 字符）、`X-Signature`（小写 hex HMAC-SHA256）。
- **签名原文**（`\n` 连接，无尾随换行）：`appKey\ntimestamp\nnonce\nMETHOD\npath?query\nsha256hex(rawBody)`；签名 = `hex(HMAC_SHA256(AppSecret, 原文))`。query 使用原始 query string；body 用真实 raw bytes（空体 SHA-256 为 `e3b0c442...`）。`OpenApiSignatureFilter` 先读并缓存 body（`CachedBodyRequestWrapper`），再交给 controller。
- 校验顺序：header → AppKey 存在且 ENABLED → timestamp 与当前差 ≤ 300s → nonce 长度 → 常量时间签名比较 → 防重放 nonce 消耗 → 按 AppKey 限流 → 设置 `TenantContext`（app owner）及 request attribute → controller。失败写入统一 Result（401/429），附带 `X-RateLimit-Limit/Remaining`、429 时 `Retry-After`；结束后恢复 `TenantContext`。
- **防重放**：`OpenReplayStore.consume` 用 Redis `SET open:nonce:{appKey}:{nonce} 1 NX EX 600`；仅签名合法后才记录；Redis 不可用时退化为进程内 `ConcurrentHashMap`（H2 测试/单机），多实例生产依赖 Redis。nonce 重复返回 401 `"Nonce 已使用，重放请求被拒绝"`。
- **限流**：`OpenRateLimiter.acquire(tenantId, subject, limit)` 的 Redis key `open:rl:{tenantId}:{subject}:{minuteEpoch}`，`INCR` 首次 `EXPIRE 120`；第 `limit+1` 次 → 429；Redis 错误时退化为内存固定窗口（单机）。App 创建/更新时配置 `rateLimitPerMinute`（1–100000）。签名 API subject=AppKey；OAuth token subject=`token:{AppKey}`；OAuth userinfo subject=`{AppKey}:user:{userId}`。**真实 E2E 用 Redis key 值=4 证明使用 Redis 计数**。
- 已实现的签名 API：`GET /open/api/v1/ping`（app id/name/key/tenant/scopes/serverTime）、`GET /open/api/v1/whoami`（app + owner）。`/open/api/v1/**` 所有请求经过 filter；不向未签名请求暴露。

### 4.3 OAuth2 授权码模式（简化版）

- `POST /open/oauth/authorize`：**需要登录 JWT**（Jwt 过滤器在 permitAll 路径仍解析 Bearer）；body `{appKey, redirectUri, scopes?, state?}`。校验 app 启用、同 tenant、redirectUri 在 `open_app.redirect_uris` 白名单、scopes ⊆ app.scopes；生成 `ac_` code 并在 DB 只存 `code_hash`（SHA-256），5 分钟有效、一次使用。返回 `{code,redirectUri,state,expiresIn}`（简化版直接返回 code，不自动 302）。
- `POST /open/oauth/token`：body `{grantType:"authorization_code", appKey, appSecret, code, redirectUri}`。校验 grant_type、app 启用/限流、`secretMatches`、redirectUri 与授权时一致、code hash/过期/未使用/app 归属；原子 `UPDATE ... used=1 WHERE used=0 AND expires_at > now` 防并发重复兑换；生成 `ot_` bearer token，只存 SHA-256 hash，有效期 3600s。返回 `{accessToken,tokenType:"Bearer",expiresIn,scope,appKey}`。
- `GET /open/oauth/userinfo`：`Authorization: Bearer <token>`；查 hash、未吊销、未过期、app 仍启用；按 AppKey+user 限流；返回 `{userId,displayName,tenantId,appKey,scopes,expiresAt}`。令牌明文不落库。
- 未做 refresh token / revoke / PKCE / scope 细粒度授权（简化版范围，文档已写明）。

### 4.4 Webhook

- 管理：`GET /open/webhooks`（open:webhook:list；分页/关键字/status/appId）、`GET /{id}`、`POST`（create，一次性返回 `whsec_` secret）、`PUT /{id}`（update）、`POST /{id}/enable|disable`、`DELETE /{id}`、`GET /{id}/deliveries`（日志）、`POST /{id}/deliveries/{deliveryId}/retry`（update）。写操作均 AuditLog module=open；secret 同样 AES-GCM 存储，详情/列表不回显。url 只接受 http/https；事件类型格式 `^[a-z][a-z0-9_]*(\.[a-z0-9_]+)*$` 或 `*`，建议可订阅的已知事件：
  `crm.customer.created|updated|deleted`、`crm.opportunity.created|updated|deleted|stage_changed`、`kb.doc.published|rollback|deleted`。
- 触发：CRM/KB 在业务事务内发布 `common.event.BusinessEvent`；`OpenWebhookEventListener` after-commit 调 `WebhookDispatchService.onBusinessEvent`，对 tenant 下 ENABLED 且事件匹配的订阅逐个建 `open_webhook_delivery` 并**同步尝试**一次投递。
- 请求：POST JSON envelope `{id, type, occurredAt, aggregateType, aggregateId, title, summary, data}`；头 `X-Webhook-Id`、`X-Webhook-Event`、`X-Webhook-Delivery`、`X-Webhook-Timestamp`（epoch 秒）、`X-Webhook-Signature: sha256=<hex>`，签名原文 `timestamp + "." + rawBody`，HMAC-SHA256 密钥为 webhook secret。发送使用 JDK HttpClient 超时 5s。
- 状态机：第 1 次失败 → `PENDING`，`attempts=1`，记录 `lastHttpStatus/lastError/responseBody`（截断 1000）并设 `next_retry_at = now + retryDelaySeconds * attempts`；再次失败继续 PENDING；`attempts >= maxAttempts(3)` → `FAILED`；2xx → `SUCCESS`（`delivered_at` 写）。`@Scheduled(fixedDelay=platform.open.webhook-retry-interval-ms)` 调 `retryDue()`（默认 30s，扫描 `status=PENDING && next_retry_at<=now && attempts<max_attempts`，limit 50；调度线程按行设置 tenant 上下文）。管理端可对 PENDING/FAILED 手工重试（成功记录再重试 400）；删除/禁用订阅不再接收新事件。接受性 E2E 用真实本地 HTTP receiver 验证签名、2 次 500 后第 3 次 200 的日志/attempts/HTTP 状态，并验证 SUCCESS 后拒绝重试。

### 4.5 公开开发者文档

- `GET /open/docs`（登录无关）：完整 HTML 接入指南（申请应用、签名原文与 Node/curl 示例、防重放/限流说明、错误格式、OAuth2 三步、Webhook 签名/事件/重试、管理接口权限表）。
- `GET /open/docs/openapi.json`（登录无关）：OpenAPI 3.0.3 JSON（`/open/api/v1/ping`、`/whoami`、`/open/oauth/authorize|token|userinfo`，AppKey Signature securityScheme）。HTML 的 `Accept` 为 `text/html`（`produces=TEXT_HTML_VALUE`）；API 客户端需带 `Accept: text/html` 或 `*/*`。

## 5. 知识库（C；Markdown 方案）

- **格式**：选择 **Markdown**，`kb_doc.content` 保存原文；前端 `utils/markdown.ts` 自研安全渲染器只生成白名单标签：先整体 HTML 转义，再处理 fenced code / inline code / h1–h6 / **bold** / *italic* / http(s) 或站内 `/` 链接（`rel=noopener noreferrer`）/ 引用 / 列表 / 换行；不支持内嵌 HTML，避免 XSS。编辑用 textarea（`kb-doc-content-input`）；预览即渲染。
- **文档树**：`parent_id` 扁平列表 + `buildKbTree` 组成有序树（`sort_no`、名称）；目录 `DIR` 可以有子节点；父节点必须同空间可见目录；修改父节点防环；删除有子节点拒绝。`GET /kb/docs?spaceId=&keyword=&status=` 返回**当前用户可见**的扁平树列表（keyword 本地过滤；前端全文搜索用 `/search?types=KB_DOC` 复用 `SearchEngine`）。
- **草稿/发布/版本**：创建 DRAFT；`PUT /kb/docs/{id}` 修改当前草稿，若原为 PUBLISHED 则回到 DRAFT 并从搜索索引移除；`POST /{id}/publish` 生成新的 `kb_doc_version`（`version_no = current_version+1`，保存当时的 title/content/remark，DRAFT 不能发布目录，DOC 内容不能为空），设 current/published 并更新索引；**回滚** `POST /{id}/rollback/{versionNo}` 复制旧版本内容/标题，追加新版本（`current_version+1`，remark 默认 `rollback to vN` 或自定义），设为 PUBLISHED，旧版本永不删除/修改。`GET /{id}/versions` 新→旧列出包括 content。
- **权限**：猜测不在；规则见 §3.3。`KbAccess` 是 `module-kb` 的读/列表/树可见性单一入口；DRAFT 仅创建人/有 kb:doc:edit 或 kb:doc:publish 的编辑者可见，普通读者 404；写接口由 `@PreAuthorize`（kb:space:create/update/delete、kb:doc:edit/publish/rollback/delete）+ 租户 + 可见性；读接口 `kb:doc:read` 越权 404；`kb:doc:list` 对空间内不可见节点过滤。`kb:options` 返回 active roles（hasAnyAuthority kb:space:list / kb:doc:list / kb:doc:edit）。测试有专门的越权用例（space ROLES、doc RESTRICTED、草稿）。
- 空间可见性矩阵：

| 空间 visibility | 可见条件 |
| --- | --- |
| PUBLIC | 有 kb 权限且通过文档可见性 |
| ROLES | 当前用户任一角色 ∈ `visible_roles_json` |
| PRIVATE | `owner_id`（空间所有者）或文档创建人（仅自己创建的文档；空间 PRIVATE 条件下仍按文档规则） |

  文档：`INHERIT` 仅空间；`RESTRICTED` 创建人或角色交集；`PRIVATE` 仅创建人（空间可见性仍先通过）。
- **接口权限**：`GET /kb/spaces` `kb:space:list`；`POST /kb/spaces` `kb:space:create`；`PUT /{id}` `kb:space:update`；`DELETE /{id}` `kb:space:delete`；`GET /kb/docs` `kb:doc:list`；`GET /kb/docs/{id}` & `/{id}/versions` `kb:doc:read`；`POST /kb/docs`、`PUT /kb/docs/{id}` `kb:doc:edit`；`{id}/publish` `kb:doc:publish`；`{id}/rollback/{versionNo}` `kb:doc:rollback`；`DELETE /kb/docs/{id}` `kb:doc:delete`。写操作 `@AuditLog(module="kb", action=...)`。
- **搜索**：publish/rollback 后 after-commit upsert `KB_DOC` 文档（url `/kb/doc?docId=`、permissionCode `kb:doc:read` + space/doc ACL）；draft/update/delete 移除；空间角色/可见性更新重索引该空间所有 PUBLISHED 文档；`SearchIndexContributor` name=`knowledge-base` 重建全租户 PUBLISHED 文档。

## 6. 前端

- `components/GlobalSearch.vue`：顶栏按钮 + `Meta/Control+K` 监听；弹窗以 `append-to-body` 渲染到 body（修复：顶栏 `backdrop-filter` 会为 fixed 子元素建立包含块，导致弹窗被压在 header 里）；调用 `api/search.ts`，按分类展示标题/snippet、总数量/engine/tookMs、空态；点击走 `router.push(hit.url)`；空关键词不发请求。
- `api/search.ts`、`types/search.ts`；`api/open.ts`、`types/open.ts`；`api/kb.ts`、`types/kb.ts`。
- `views/open/app/index.vue`：ProTable 应用列表（状态/限流/密钥前缀/操作）、创建/编辑 dialog（回调地址白名单、scopes、限流）、启用/禁用、轮换密钥、删除；创建/轮换后用不可误关的弹窗展示一次 AppSecret+复制，关闭后不再可见。草稿/编辑逻辑与 `v-auth` 对应 open:app:*。
- `views/open/webhook/index.vue`：ProTable 订阅、创建/编辑（事件多选可自建）、启停/删除、投递日志 dialog（状态/尝试/HTTP/错误/时间/重试），创建后一次性展示 `whsec_` secret。`views/open/webhook` 页面路由 `/open/webhook`。
- `views/kb/index.vue`：左栏空间选择 + 知识库树（目录/已发布/草稿标签）+ 全文搜索输入（`/search?types=KB_DOC`，结果可点）；右栏 Markdown 文档预览/元信息；编辑 dialog（名称/父目录/可见性/角色/排序/Markdown）、发布（confirm）、版本历史 dialog（展开查看内容、回滚 confirm）、删除；新建空间 dialog（可见性/角色）；`?docId=` 路由 query 可直达文档（watch route.query）。`utils/kbTree.ts` 建树；`utils/markdown.ts` 安全渲染。
- 无硬编码权限/菜单：由 `/auth/me` 返回的 5 个新菜单驱动动态路由；`v-auth` 使用新权限码；无新依赖。

## 7. 安全边界与降级

- **不引** Spring Cloud / XXL-JOB；未新增 `@DataScope` 使用点。
- 密钥：DB 仅 AES-GCM ciphertext；API 不回显；创建/轮换响应**一次性**；演示截图中的 UI AppSecret 在截图后已轮换（旧值失效）。生产环境 `OPEN_MASTER_KEY` 必须由环境注入；更换主密钥会使已存 ciphertext 不可解（本子项无密钥重加密任务）。Webhook secret 同样处理。
- 签名：timestamp ±300s、nonce 600s SETNX、HMAC constant-time、禁用 app；重放/过期/错误签名均为 401；返回体不包含期望签名/密钥。
- 限流用 Redis INCR/EXPIRE；Redis 不可用时本地内存 fallback 只保证单实例（生产需 Redis 正常）；限流键包含 tenant+subject+分钟桶。E2E 实测 `open:rl:...` 值为 4。
- OAuth code/token 只存 SHA-256，code 一次使用、过期；redirectUri 白名单；token 明文仅返回一次；无 refresh/revoke/PKCE（简化版限制）。
- Webhook 出站只允许 http/https URL（内网地址在开发/验收允许；生产若需 SSRF 防护可在出口层加白名单/防火墙——未在本子项实现）。签名校验是对端责任；投递日志不保存 secret（只保存 payload/response 摘要）。配置的订阅若指向不可达地址会占用同步事件线程直到 5s timeout（每订阅一次）。
- 搜索 ACL 以 `search_document` 冗余字段 + `SearchVisibility` 判定；业务字段修改后同步事件；搜索索引若暂时冲突可重建。`SearchVisibility` 与 KB API 共用，CRM 与列表 scope 语义一致。知识库关键越权有 H2 集成测试 + 真实 E2E。SMTP 等外部通知未在本子项使用。
- 前端 Markdown 只读渲染已转义，链接仅 http/https 或站内；不使用 v-html 以外的不可信输入（Markdown 输入经 escape）。
- 知识库多租户：所有查询 tenant + 归属校验；搜索 tenant 过滤。知识库/DM 的事件与索引 tenant 来自业务实体。

## 8. 测试、证据与已知边界

- 后端新增 `Stage12SearchOpenKbIntegrationTests`（5 个测试，约 15s）：①搜索索引同步 + 权限/数据范围 + rebuild + audit；②AppSecret 加密/一次性/禁用/轮换/HMAC+重放+时间戳+权限；③Redis 限流契约 + OAuth 授权码/单次兑换/token 哈希/userinfo + 禁用；④webhook 签名、500→PENDING attempts/日志、人工重试到 SUCCESS、SUCCESS 拒绝再重试、禁用无投递；⑤KB space ROLES/RESTRICTED/draft 可见性、越权 404/403、v1→v2→回滚 v3、空间可见性变更重索引、rebuild。后端总计 **118 tests**（基线 113 + 5）。
- 前端新增 `GlobalSearch.spec.ts`（2）、`views/open/__tests__/OpenAppView.spec.ts`（2）、`views/kb/__tests__/KbView.spec.ts`（2），共 **24 files / 94 tests**（基线 21/88 + 3 files/6 tests）；lint、format:check、build 通过。
- 真实环境：MySQL 26.7 + Redis 7 + 8080 + Vite 5173；`docs/evidence/stage12a/e2e-summary.json|md` **68/68 PASS**（RID `1PFLM7`，setup 9 / F1 6 / F2 7 / F3 15 / F4 14 / F5 17）；`ui-summary.json|md` **21/21 PASS**（RID `1PL9XE`，14 张 PNG，0 pageerror / 0 5xx）。详见 `docs/stage12a-acceptance.md`。
- 已知边界：ES 端点非真实部署验证（只编译 + 设计 fallback；未配置时走 MySQL 真实 E2E）；Webhook 自动重试调度器已实现但真实 E2E 用人工重试验证（集成测试覆盖手动重试和状态机）；OAuth 简化（无 refresh/revoke/PKCE）；微信/钉钉等外部 OAuth 后台用户体系不在范围；KB 仅 Markdown，不做富文本/WYSIWYG；搜索全文是布尔 OR 语义（多词可命中任一），长文档索引 content 截断 60000 字；文件类型不支持二进制知识库。
