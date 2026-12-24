# Stage 7 验收报告 · 审计 / 文件 / 消息

> 日期：2026-12-24（Asia/Shanghai）
> 分支：`stage-7` → 合并 `main`（`--no-ff`）→ tag `stage-7-done`
> 证据目录：[`docs/evidence/stage7/`](./evidence/stage7/)

## 0. 结论

**总体：PASS（7/7 项全部通过）；FAIL 最小修复清单：无。**

- 真实环境验收（MySQL 26.7、Redis 7、MinIO 兼容存储 Silo、后端 8080 + Vite 5173）：
  **API/WebSocket E2E 58/58 checks**（[`e2e-summary.json`](./evidence/stage7/e2e-summary.json)）
  \+ **Playwright UI smoke 13/13 checks**（[`ui-summary.json`](./evidence/stage7/ui-summary.json)，8 张截图）。
- 后端门禁：`mvn -B -ntp spotless:check test` → **71 tests / 0 failures / 0 errors**（57 基线 + Stage 7 新增 14）。
- 前端门禁：`pnpm test` → **11 files / 57 tests passed**（48 基线 + Stage 7 新增 9：FileUpload 4 + NotificationBell 2 + NotificationSettings 3）；
  `pnpm lint`、`pnpm format:check`、`pnpm build` 通过。
- Flyway：仅新增 `V7__audit_file_message_job.sql`，真实 MySQL 启动时 `Successfully applied 1 migration ... now at version v7`；**V1–V6 未改**。
- `@DataScope` 未扩散：本阶段没有给任何新列表加 `@DataScope`，`/system/users` `list()` 与 crm demo 之外无变化。
- 验收后 8080 与 5173 进程已停止；`auth:*` Redis 键在收尾时清理。本地数据残留见第 9 节。

## A. 审计补全：同步流式 XLSX 导出

**选择与返回契约：同步流式导出（不是异步任务 + 下载链接）。** 调用方直接带 Bearer 访问
`GET /system/audit-logs/export?...` 或 `GET /system/login-logs/export?...`，后端把匹配筛选条件的全部行（上限
**50,000 行/次**，同一筛选语义与列表一致）用 Apache POI `SXSSFWorkbook` 直接写入响应流：

- 成功：HTTP 200，`Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`，
  `Content-Disposition: attachment; filename="audit-logs-YYYYMMDD-HHmmss.xlsx"`（login-logs 同理），`Cache-Control: no-store`；
  响应体是 XLSX 字节，**不包 `Result`**（文件下载接口的明确例外，OpenAPI 已写明）。
- 失败（401/403/400）仍走统一 `Result{code,message,data:null,traceId}` JSON，GlobalExceptionHandler 不变。
- 权限：`system:audit:export` / `system:loginlog:export`（复用 V4 种子权限码，V7 未新增）；`@PreAuthorize` 显式校验，
  导出动作也写一条 `@AuditLog`（`audit-export` / `loginlog-export`）。
- 筛选参数：审计 `module/username/userId/success/startTime/endTime`，登录日志 `username/userId/success/loginType/startTime/endTime`，
  另支持与列表相同的白名单 `sortBy/sortOrder`；不接收 `page/size`（导出匹配集合，不导出某一页）。
- **脱敏复用**：导出时 `requestParams`、`errorMsg`（审计）与 `message`（登录日志）再过一遍 Stage 2 的
  `SensitiveDataMasker.mask(...)`；Java 侧在写单元格时调用，E2E 同时验证库里与导出文件里都无原文手机号/敏感字段。
- 列：审计 = ID/TraceId/用户ID/用户名/模块/资源/动作/请求方法/请求URI/请求参数（脱敏）/结果/错误信息（脱敏）/IP/User-Agent/耗时(ms)/时间；
  登录日志 = ID/用户ID/用户名/登录类型/结果/IP/User-Agent/消息（脱敏）/时间。Long 型值统一按字符串写入，避免 Excel 精度丢失。
- 实现：`LogExcelExporter`（`module-iam/.../iam/admin/service`）+ `AuditLogQueryService.exportList` / `LoginLogQueryService.exportList`
  （抽出与 `list` 共用的筛选 wrapper；`last("LIMIT 50000")` 有界，文档注明大导出需缩窄筛选）。
- 真实 E2E：见第 7 节项 7；导出的 `audit-export-15K7RR.xlsx` / `login-export-15K7RR.xlsx` 已归档，可解析、表头正确、脱敏命中。

## B. 文件中心（module-file）

### 存储抽象

- `FileStorage` 接口：`ensureBucket / putObject / getObject / objectExists / objectSize / removeObject /
  presignedPutUrl / createMultipartUpload / uploadPart / listParts / completeMultipartUpload / abortMultipartUpload`。
- `MinioFileStorage`（`platform.file.storage=minio` 默认）：官方 MinIO Java SDK 9.0.4 `MinioAsyncClient`；启动时
  `ensureBucket()`（存在则跳过、缺失则创建 `MINIO_BUCKET`，E2E 日志 `Created object-storage bucket enterprise-files`），
  每次预签名/分片初始化前再保证桶存在；配置来自 `MINIO_ENDPOINT`（默认 `http://127.0.0.1:9000`）、`MINIO_ROOT_USER`、
  `MINIO_ROOT_PASSWORD`、`MINIO_BUCKET`、`MINIO_REGION`（application.yml `platform.file.minio.*`）。
- `MemoryFileStorage`：`platform.file.storage=memory`（仅 `test` profile），实现同一分片状态机，供 H2 集成测试确定性验证，
  不需要外部对象存储；生产实现仍只有 MinIO。

### 接口（均 `Result` 包装，除签名下载）

| 方法与路径 | 权限 | 说明 |
| --- | --- | --- |
| `POST /files/uploads/multipart` | `ops:file:upload` | 初始化分片：`{fileName,fileSize,contentType?,sha256?,chunkSize?}` → `{instant,file,uploadId,fileId,chunkSize,totalChunks,uploadedParts}`；若 sha256 已存在且对象存在 → `instant=true` 直接返回原文件记录（秒传，不建新会话） |
| `POST /files/uploads/direct` | `ops:file:upload` | 预签名直传：返回 MinIO PUT URL、`method:"PUT"`、`headers:{"Content-Type":...}`、`uploadId/fileId/objectKey`、`expiresAt/expiresInSeconds`（默认 900s） |
| `GET /files/uploads/{uploadId}` | `ops:file:upload` | 断点续传进度：`status/totalChunks/chunkSize/uploadedParts[{partNumber,etag,size}]`（来自对象存储 listParts，权威可续传） |
| `PUT /files/uploads/{uploadId}/parts/{partNumber}` | `ops:file:upload` | raw `application/octet-stream` 上传一个分片；同序号可重传覆盖；返回 etag/size |
| `POST /files/uploads/{uploadId}/complete` | `ops:file:upload` | 合并分片 / 确认直传（`{sha256?}`）：校验分片完整与每片大小 → 合并 → 校验对象大小 → 计算/比对 sha256 → 落 `sys_file.uploadStatus=SUCCESS`；若并发出现同 sha 活跃文件 → 删新对象并返回旧文件（`duplicate=true`） |
| `POST /files/uploads/{uploadId}/abort` | `ops:file:upload` | 取消未完成会话，abort 存储分片上传，状态 ABORTED |
| `GET /files`（page/size/keyword/extension/sortBy/sortOrder） | `ops:file:list` | 活跃文件分页；`PageResult`；排序白名单 `createdAt/updatedAt/fileSize/originalName/id` |
| `GET /files/trash`、`GET /files/stats`、`GET /files/{id}` | `ops:file:list` | 回收站分页、活跃/回收站计数与总大小、详情 |
| `GET /files/{id}/download` | `ops:file:download` | 返回短时效 **HMAC 签名 URL**（`/api/files/signed-download?...&expires=...&signature=...`，默认 60s） |
| `GET /files/{id}/thumbnail?width=&height=` | `ops:file:download` | 图片缩略图（Thumbnailator，PNG 缓存对象 `thumbs/{id}/{w}x{h}.png`），返回签名 URL；16~1024 像素，仅 jpg/jpeg/png/gif/bmp |
| `DELETE /files/{id}` | `ops:file:delete` | 逻辑删除 → 进入回收站（对象保留） |
| `POST /files/{id}/restore` | `ops:file:restore`（V7 新） | 恢复（要求原对象仍存在） |
| `DELETE /files/{id}/purge` | `ops:file:purge`（V7 新） | 仅回收站中的文件：删除对象 + 物理删除 `sys_file` 行。活跃文件直接 purge 返回 404 |
| `GET /files/signed-download` | 签名校验（permitAll，无 Bearer） | 校验 `expires`（`expires < now` → 403 “下载链接已过期，请重新获取”）与 HMAC（无效 → 403 “下载链接无效”）；按签名中的 tenantId/fileId 查文件并流式返回，`Content-Disposition` 文件名 UTF-8 |

**签名 URL 说明**：`FileUrlSigner` 使用 `platform.security.jwt.secret` 作为 HMAC-SHA256 密钥，签 `v1|tenantId|fileId|variant|width|height|expires`；
URL 以 `/api/files/signed-download?...` 形式返回（前端 Vite `/api` 代理/生产同源网关一致），直接后端端口调用时把前导 `/api` 去掉。
`tenantId/fileId/expires/variant/width/height` 都被签名覆盖，任一篡改（含换文件/换租户）→ 403；过期由签名过期时间控制，且不依赖 Bearer 状态。
缩略图 variant=thumb 走同一验签；拒绝跨租户（所有按 id 查询先经租户插件 + 显式 tenant 归属）。

### 校验与限制（`platform.file.*`，application.yml 可配）

- 扩展名白名单：`jpg,jpeg,png,gif,webp,bmp,pdf,txt,md,csv,xlsx,xls,docx,doc,pptx,ppt,zip,mp4,mp3,json,xml`；
  Content-Type 白名单（含 `application/octet-stream`，仅在有合法扩展名时接受）；扩展名与声明的 MIME 都校验；非法 → 400 并返回明确 message。
- 单文件上限默认 **1 GiB**（`FILE_MAX_SIZE` 可配）；0 字节拒绝。文件名去路径、≤255、拒绝控制字符；无扩展名拒绝。
- 分片大小默认 5 MiB，允许 **5 MiB~32 MiB**（`chunkSize` 可指定，超出 → 400）；最大 10,000 片；
  `totalChunks = ceil(fileSize/chunkSize)`；每片上传时校验实际字节数 == 期望分片大小（最后一片可小），越界 partNumber 拒绝。
- 会话过期默认 24h（`session-seconds`）；过期后再上传/合并 → 400 “上传会话已过期”。
- MIME/扩展名白名单在初始化（direct/multipart）即校验，后端不依赖前端过滤。

### 关键实现文件

`module-file/.../file/{config,entity,mapper,dto,service,storage,controller}`：`FileStorage`、`MinioFileStorage`、`MemoryFileStorage`、
`FileUploadService`、`FileQueryService`、`FileUrlSigner`、`FileController`、`FileUploadController`、`FileSignedDownloadController`、`FileProperties`。
新增 mapper 显式列查询（避免 `select *`）；回收站使用显式 SQL `deleted=1` 分页/恢复/物理删除（MyBatis-Plus 逻辑删除默认会过滤 deleted 行）。

## C. 消息中心（module-message）

### 站内信 / 模板 / 通道 / 偏好

- 个人接口（任意已登录用户可访问自己的数据；`receiver_id`/`tenant_id` 由 token 强制，不能看别人的）：`GET /notifications`（page/size/isRead/notificationType，channel 固定 SITE）、
  `GET /notifications/unread-count`、`POST /notifications/{id}/read`（幂等）、`POST /notifications/read-all`。
- 管理接口：`GET /notifications/admin/list`（receiverId/isRead/notificationType/channel 过滤，`ops:notification:list`）、
  `POST /notifications/admin/{id}/read`（`ops:notification:read`）、`POST /notifications/send`（`ops:notification:send`，`@AuditLog`）。
- 发送 `POST /notifications/send`：`{receiverId, notificationType?, title?, content?, channels?, templateCode?, templateParams?, linkUrl?}`；
  接收人必须为当前租户启用用户（通过 module-iam 的 `UserDirectoryService.existsActiveUser` 服务接口校验，不跨模块查表）；
  `linkUrl` 仅允许站内绝对路径（`/` 开头、非 `//`、无 `\`；≤512）；标题 ≤255、内容 ≤10000。
  支持直接用 `title/content` 或 `templateCode` + `templateParams`（`{{title}}` / `{{name}}` 等占位符），模板必须启用。
  返回 `{notificationIds, deliveredChannels, skippedChannels}`；因用户订阅偏好被关闭的通道进入 skipped。
- 通知类型：V7 新增字典 `notification_type`（SYSTEM 系统通知 / TODO 待办提醒 / ANNOUNCEMENT 公告）；通道复用 V4 字典 `notification_channel`（SITE/EMAIL/SMS）。
- 通知模板：`/ops/notification-templates` 全 CRUD（`ops:template:list/create/update/delete`）；分页 keyword/channel/status；模板编码 `^[A-Za-z0-9_-]{2,100}$` 同租户唯一（唯一键不含 deleted → 用 `countAnyByCode` 含已删行检查，避免软删后重建触发 DB 唯一冲突）；渲染用 `{{变量}}` 正则替换；V7 种子 2 条（SITE_NOTICE、EMAIL_NOTICE）。
- 通道抽象：`Notifier` 接口 + `EmailNotifier` / `SmsNotifier` @Component（Mock：仅 `[MOCK EMAIL]/[MOCK SMS]` 日志，不真实外发）；SITE 通道落库 + WS 推送。按 `Notifier.channel()` 注册表分发。
- 订阅偏好：`sys_notification_preference`（V7 新表，uk tenant/user/type/channel），`GET/PUT /notifications/preferences` 仅本人可读写、仅认证即可。GET 返回 3 类型×3 通道=9 个组合，缺省全部开启；PUT 接收数组 `[{notificationType,channel,enabled}]`，校验枚举后 upsert；发送时 `isEnabled` 对每个通道评估，关闭的通道不落库/不发送。前端「通知设置」页 3×3 开关矩阵，类型/通道标签来自字典接口。
- 已读状态：`sys_notification.is_read/read_at` 只对本人 SITE 行生效；`read-all` 返回 updated 数；读操作后 WebSocket 推送 `unread` 事件刷新其他标签页。

### WebSocket 实时推送（JWT 握手 + Redis Pub/Sub）

- 端点：`ws://<host>/ws/notifications?token=<AccessToken>`（也接受握手头 `Authorization: Bearer ...`）。`NotificationWebSocketConfig`
  `@EnableWebSocket`，`setAllowedOriginPatterns("*")`；`SecurityConfig` 只放行 `/ws/**` 与 `/files/signed-download`，`/ws/**` 的认证由
  `JwtHandshakeInterceptor` 完成（不是跳过认证）。
- 握手鉴权：`JwtHandshakeInterceptor` 复用现有 `JwtService.parseAccessToken(token)`（校验签名/过期/tokenType=access/claims）+ `AuthStore.isAccessTokenBlacklisted(jti)`；
  缺失/非法/过期/黑名单 → `ServerHttpResponse` 置 **401** 并拒绝 upgrade（不创建 session）。真实校验：无 token / 非法 token 的 curl 握手均为 401，Node WebSocket 客户端也无 opened。
- handler：连接建立注册 session（`NotificationSessionRegistry` 按 `tenantId:userId` 维护本地 session 集合），发送 `{"type":"connected","userId":...,"unreadCount":...,"heartbeatSeconds":25}`；
  收到含 `ping` 的文本 → `{"type":"pong"}`；断线清理。连接在握手时鉴权，长连接不会每条消息再验，新的重连必须用有效 Access Token。
- 推送广播：`MessagePushPublisher` 接口；默认 `RedisPushPublisher` 通过 `StringRedisTemplate.convertAndSend("platform:ws:notification", ...)` 广播 JSON；
  `RedisMessageListenerContainer` 订阅同一频道 → `PushDispatcher` 反序列化 → 仅在本地有该用户 session 的实例投递（**多实例**：每个实例都订阅、只投本地 session）。
  `@Profile("test")` 使用 `LocalPushPublisher` 直接本地投递（H2 集成测试无 Redis 也可跑）。`WebSocket` 通过 Redis Pub/Sub 投递，E2E 已真实走通。
- 消息信封（JSON）：`{"tenantId":1,"userId":<id>,"type":"notification","data":{"id":"<Long as string>","title":"…","content":"…","notificationType":"SYSTEM","linkUrl":"/ops/notification","createdAt":"yyyy-MM-dd HH:mm:ss.SSS"},"unreadCount":1}`；
  已读/全部已读 → `{"type":"unread","unreadCount":0}`；`connected` 与 `pong` 如上述。`createdAt` 为格式化字符串（避免 Jackson 3 对 `LocalDateTime` 的 Redis 反序列化格式差异）。
- 前端 `stores/notifications.ts`：`start()` 登录后拉未读数/最近 10 条并连接 WS；收到推送更新 counts/recent；`stop()/reset()` 于退出；
  断线自动重连（指数退避 5s 起、上限 30s，重新读取当前 Pinia 内存 Access Token）；心跳每 25s 发 `{"type":"ping"}`，pong 忽略；
  心跳/重连说明见本节与前端 store 注释。`NotificationBell.vue`：顶栏 bell + `el-badge`（>99 显示 99+，0 隐藏）；点击打开 `el-popover`，展示最近 10 条（未读红点）、
  「全部已读」、「设置」、「查看全部」；点击一条 → 标已读（未读数 -1）→ `linkUrl` 站内跳转，否则有 `ops:notification:list` 时去 `/ops/notification`；
  刷新后 WS `unread` 同步。`AppHeader` 挂载时 `notifications.start()`；退出时 `notifications.reset()`；未授权用户仍能用自己的收件箱（接口仅认证）。

### 轻量定时任务（sys_job / sys_job_log）

- 不引 XXL-JOB：`JobScheduler` 单守护线程 `ScheduledExecutorService` 每 `platform.message.poll-interval-ms`（默认 30s，测试 3600000 且 disabled）扫描 `status=1 AND deleted=0`：
  `next_run_at IS NULL` 的启用任务仅按 Spring `CronExpression` 计算下次时间（不立刻执行）；`next_run_at <= now` 的任务先把 next_run_at 推进到下一次（写库）再执行；
  tenant 由 `TenantContext.Snapshot` 在调度线程显式设置，跨租户扫描 SQL 带 `@InterceptorIgnore(tenantLine="true")` 并用显式 tenant。
  `JOB_SCHEDULER_ENABLED` / `JOB_POLL_INTERVAL_MS` 可配；test profile 关闭。
- 任务处理器只接受注册名（`JobHandlerRegistry`），**不任意反射调用 bean/方法**：V7 内置 `system.heartbeat`（成功）、`system.flaky`（第 1 次失败、attempt≥2 成功，重试演练用）。
- 接口：`GET /ops/jobs`（page/size/keyword/status，ops:job:list）、`GET /ops/jobs/{id}`、`POST /ops/jobs`（ops:job:create）、`PUT /ops/jobs/{id}`（ops:job:update）、
  `DELETE /ops/jobs/{id}`（ops:job:delete）、`POST /ops/jobs/{id}/execute`（ops:job:execute，手动触发，返回当次 `JobLogView`）、
  `GET /ops/jobs/logs`（page/size/jobId/success，ops:job:log）、`POST /ops/jobs/logs/{logId}/retry`（ops:job:execute，仅 success=0 可重试，`attempt=原 attempt+1`、`retry_of=原日志 id`、`trigger_type=RETRY`）。
- `sys_job` V7 增列 `retry_count`（0~5）/`retry_interval_seconds`（0~3600）；`sys_job_log` V7 增列 `attempt`、`retry_of`、`trigger_type`（MANUAL/SCHEDULE/RETRY）。
  触发执行：失败一次 → 写一条 `sys_job_log(success=0, message=异常，最长 2000)`；若有 `retry_count` 在本次触发内按间隔自动重试到第 retry_count+1 次；手动触发失败后也可用日志重试接口再试（验证用例 `system.flaky`：attempt1 fail → retry attempt2 success）；
  `sys_job.last_run_at` 每次尝试更新；`next_run_at` 对 status=1 计算（status=0 为 null）；create/update 校验 handler 存在、Cron 6 段格式、status/concurrentFlag 0/1、重试范围。
- V7 种子任务：`系统心跳`（id=1, `system.heartbeat`, cron `0 0 3 * * *`, status=1, retry_count=0）、`失败重试演练`（id=2, `system.flaky`, cron `0 0 4 * * *`, status=0 / 手动触发, retry_count=0）。
- 前端 `/ops/job`：ProTable + 新增/编辑弹窗（任务名/分组/调用目标下拉可自定义/Cron/重试次数与间隔/启用/并发/备注）、确认后手动执行、日志弹窗（按 jobId 分页、attempt/triggerType/结果/耗时/失败行“重试”按钮）。
- 说明：调度器为**单实例轻量实现**（无分布式锁）；多实例部署时同一 Cron 可能各执行一次，Stage 13/14 如需集群调度再引入分布式锁/调度中心，当前不引 XXL-JOB。

## D. Flyway V7（仅新增；V1–V6 未改）

文件：`backend/admin-api/src/main/resources/db/migration/V7__audit_file_message_job.sql`。真实 MySQL 已应用（flyway version=7，success=1）。

- 新表：
  - `sys_file_upload`：上传会话（`upload_id` 业务 UUID、mode DIRECT/MULTIPART、file_id、storage_upload_id、bucket/object_key、original_name、file_size、content_type、extension、chunk_size、total_chunks、sha256、status INIT/UPLOADING/COMPLETED/ABORTED/EXPIRED/FAILED、expires_at、审计列、uk(tenant_id, upload_id)）。
  - `sys_notification_preference`：订阅偏好（user_id, notification_type, channel, enabled, uk(tenant,user,type,channel)）。
- ALTER：`sys_notification` + `link_url`；`sys_job` + `retry_count`、`retry_interval_seconds`；`sys_job_log` + `attempt`、`retry_of`、`trigger_type`。
- 新权限 3 个（id 5123–5125）：`ops:file:restore`、`ops:file:purge`、`ops:notification:settings`（`ops` 模块 17→20；总权限 122→**125**）。V4 的 `ops:file:*` `ops:notification:*` `ops:template:*` `ops:job:*`、`system:audit:export`、`system:loginlog:export` 直接复用，未新增重复码。
- 新菜单 3 个（id 1129–1131）：1129 C「通知设置」`/ops/notification-settings` → `ops/notification-settings/index`（父 1042 运营中心, `ops:notification:settings`）；1130 F「恢复」/1131 F「彻底删除」（父 1043 文件管理, restore/purge）；并授 SUPER_ADMIN（role_permission id 123–125、role_menu id 129–131）。
- 种子：字典类型 13 `notification_type` + 数据 38–40；模板 1 `SITE_NOTICE`、2 `EMAIL_NOTICE`；任务 1 `系统心跳`、2 `失败重试演练`。
- 真实库计数（验收后）：`sys_permission` 125（`system` 43、`ops` 20）；`sys_menu` **deleted=0 共 131**（= SUPER_ADMIN role_menu 131；表内总行 140，含 Stage 4–6 验收遗留的 9 个软删菜单）；`sys_role_permission` role1=125；`sys_role_menu` role1=131；`sys_dict_type` 14 行（deleted=0 13）、`sys_dict_data` 42 行（deleted=0 40）。
- H2 测试 schema（`backend/admin-api/src/test/resources/test-schema.sql`）同步新增 7 张表的**测试最小结构**、V7 列与权限种子/role1 授权（用于 `@PreAuthorize` 集成测试）；不参与生产 Flyway，V1–V6 文件 git diff 为空。
- 迁移新增权限/字典/模板/任务种子 ID 已避开 V4/V6 与 Stage 4–6 验收造出的 snowflake 行；真实应用成功无 duplicate key。

## E. 测试

- 后端新增 14：
  - `Stage7FileAndExportIntegrationTests`（8）：分片上传 + 8/21 断点进度 + 续传 + 缺片 400 + 重传分片 + 合并 + 秒传；非法类型/超大/坏 MIME/坏分片/坏 sha/越界 partNumber 400；
    直传预签名 → 确认落库 + sha 不符 400；签名下载有效/篡改 403/过期 403；PNG 缩略图（20px）与尺寸限制/非图片 400；回收站软删→恢复→purge→404/活跃 purge 404；
    审计/登录日志导出为掩码 XLSX；仅 list 权限可查但 export 403。
  - `Stage7MessageJobWebSocketIntegrationTests`（6，`RANDOM_PORT` 真实 WebSocket + `test` profile 的 LocalPush）：WS 实时推送→未读数 1→标记已读 push→0→read-all；无/坏/黑名单 token 握手拒绝；
    偏好与模板渲染（9 组合/禁用 SITE 跳过/恢复）；受限用户能读自己的 inbox 但 send/jobs/templates 403；手动触发失败日志→重试 attempt 2 成功→成功日志不可重试；自动重试（retryCount=1）与心跳成功、未注册 handler/非法 Cron 400。
- 前端新增 9：`FileUpload.spec.ts` 4（秒传、3 分片上传+进度+complete、按 progress 跳过已上传分片续传、非法类型/超大本地拒绝）、`NotificationBell.spec.ts` 2（API 未读徽标 + WS 信封更新 + 0 隐藏；全部已读清徽标）、
  `NotificationSettings/__tests__/NotificationSettings.spec.ts` 3（字典驱动 3×2 矩阵、开关后保存全量矩阵、失败重试）。
- 已有 57 后端 / 48 前端基线全部保持通过 → **71 / 57**。`pnpm lint`、`format:check`、`build` 通过；`spotless:check` 在 `mvn test` 前执行通过。
- 测试里与真实环境的边界：test profile 的存储用 MemoryFileStorage（同一状态机），真实 MinIO 的分片/预签名/缩略图/签名过期由 E2E 覆盖；WS 的 Redis Pub/Sub 由真实后端 E2E 覆盖，H2 单测覆盖本地 push 状态。

## F. 逐项验收（E 的 7 条）

真实环境命令：`source .env`，`FILE_DOWNLOAD_URL_SECONDS=5` 启动后端（仅为验收缩短下载签名 TTL；默认 60s），Vite 5173；MySQL/Redis/Silo 均在运行。
`node /tmp/s7-e2e-acceptance.cjs`（API + Node WebSocket，最终 RID `15K7RR`）→ `e2e-summary.json` 58/58 PASS；`node /tmp/s7-ui-smoke.cjs` → `ui-summary.json` 13/13 PASS。

| # | 验收项 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | 上传 100MB+ 文件：分片成功 + 断点续传 + 秒传(sha256)生效 | **PASS** | 生成 105 MiB 随机文件（sha256 见 `e2e-summary.evidence.bigUpload`）；POST multipart → 21 片×5 MiB；先上传 1..8 片后中断，`GET /files/uploads/{id}` 返回 `uploadedParts=[1..8]`、status UPLOADING；按缺口续传 9..21；complete → `uploadStatus=SUCCESS`、`fileSize=110100480`、sha256 一致；再次 POST 相同 sha256 的 multipart → `instant=true` 且返回同一 fileId（uploadId=null）；再下载合并对象流式 sha256 与上传一致（`sha256Matches:true`） |
| 2 | 非法类型/超大文件 → 后端拒绝 | **PASS** | `.exe` → 400 “不支持的文件类型：.exe”；3 GiB → 400 “文件大小超过上限：最大 1024 MB”；`application/x-msdownload` → 400；`chunkSize=1024` → 400 “分片大小必须在 5MB~32MB 之间”（`e2e-summary.evidence.validation`） |
| 3 | 下载签名 URL 短时效、过期失效 | **PASS** | 下载接口 `expiresInSeconds=5`；有效期内 fetch 200 内容一致；替换 signature → 403 “下载链接无效”；等到 epoch-second 过期后同一 URL → 403 “下载链接已过期，请重新获取”（`evidence.signedDownload`）；默认 TTL 60s 由配置 `FILE_DOWNLOAD_URL_SECONDS` 控制 |
| 4 | 发站内信给某用户 → 实时收到、可标已读（未读数变化） | **PASS** | 新建目标用户 `s7e2e_15k7rr`，登录取 token；Node WebSocket 握手成功 `connected unreadCount=0`；admin `POST /notifications/send` 发 SITE 标题 `S7 E2E 实时消息 15K7RR`（linkUrl `/ops/notification`）→ 目标 WS **收到 type=notification，unreadCount=1**；GET unread-count=1；列表含未读；`POST /notifications/{id}/read` → WS 收到 `type=unread,unreadCount=0`；接口 unread=0、已读列表含该条。另验证偏好关闭 SYSTEM×SITE 时 skippedChannels 含 SITE、未读不增，恢复后可发（`evidence.notification`） |
| 5 | 无 token 连 WebSocket → 被拒 | **PASS** | 原始握手无 token → HTTP **401**；非法 token → 401；Node WebSocket 无 token 连接未 open（opened=false，close 1006）——`evidence.wsAuth`；H2 集成测试还验证黑名单 access token 被拒绝 |
| 6 | 手动触发定时任务 + 查 sys_job_log → 有记录、失败可重试 | **PASS** | 读取 V7 种子 job id=2；`POST /ops/jobs/2/execute` → log success=0、attempt=1、triggerType=MANUAL、message “模拟失败：首次执行失败，可手动重试”；`GET /ops/jobs/logs?jobId=2` 查到该 log；`POST /ops/jobs/logs/{logId}/retry` → success=1、attempt=2、triggerType=RETRY、retryOf=原 logId；日志列表有两条(失败→成功)、total≥2 —— `evidence.job` |
| 7 | 导出审计日志 → 可下载且敏感字段已脱敏 | **PASS** | 创建 `sys_config`（remark 含手机号 `13812345678`）→ `@AuditLog` 异步写入 `sys_audit_log`（module=system,action=config-create）；库内 requestParams 为 `"remark":"联系人手机 ***"`（无 138...）；`GET /system/audit-logs/export?module=system&username=admin` → 200、XLSX content-type、attachment .xlsx；`openpyxl` 解析导出文件 sheet=audit-logs、34 行、含本次 configKey、表头含「请求参数（脱敏）」、`hasMasked=true`、`hasRawMobile=false`。文件归档 `audit-export-15K7RR.xlsx`；login 导出 `login-export-15K7RR.xlsx` 也通过（50 行、sheet=login-logs）。—— `evidence.auditExport/loginExport` |

**补充实机检查（不在 E 七项内，但覆盖 B/C 要求）：**

- 预签名直传：`POST /files/uploads/direct` → MinIO PUT URL → `fetch PUT` 200 → `/complete`（sha256）→ `sys_file SUCCESS`；`evidence.directUpload`。
- 图片缩略图：上传 PNG → `GET /files/{id}/thumbnail?width=64&height=64` → 签名 URL → fetch 200 `image/png` 且 PNG 魔数正确（136 bytes）；`evidence.thumbnail`。
- 回收站：DELETE → `/files/trash` 出现 → restore 恢复（trash 不再含）→ 再次 DELETE → purge → `GET /files/{id}` 404，对象被删除；`evidence.recycle`。
- 服务端秒传、分片错误、模板渲染/偏好/403 等由后端 14 条集成测试覆盖；前端组件/铃铛/设置由 9 条 Vitest 覆盖。
- Playwright UI smoke（admin 登录，真实 Vite 5173 + 后端）：铃铛徽标显示 API 未读数（2→点击标题→自动已读并跳 `/ops/notification`→unread 回到 previous）、浮层含新消息且 URL 跳转正确；
  文件/通知/模板/任务/通知设置 5 个 ops 页面可达并渲染种子数据；文件页上传弹窗用真实 `FileUpload` 上传小文件成功（toast “上传成功”，列表出现 `s7-ui-small.txt`）；
  任务日志弹窗显示 RETRY 记录；通知设置 9 个开关 + 字典标签；页面 **0 个未捕获 JS 异常**。截图 01–08 见证据目录。

## G. 验收中发现并修复的问题

1. **Redis Pub/Sub 推送反序列化失败（真实缺陷）**：`PushMessage.createdAt` 原用 `LocalDateTime`，Jackson 3 序列化为 `"yyyy-MM-dd HH:mm:ss.SSS"`（空格），`JsonMapper.readValue` 回读时按 ISO `T` 解析失败，`PushDispatcher` 记录 “Ignored malformed notification push payload”。→ 推送信封的 `createdAt` 改为已格式化 `String`（`NotificationService.TIME_FORMAT`），重新打包后 E2E 收到推送。HTTP DTO 的 LocalDateTime 保持不变。
2. **前端 `chunkSize` 类型**：后端 Long→JSON String，`MultipartInitResponse.chunkSize` 前端类型原写 `number`，实际上传循环靠 JS 隐式转换；→ 类型改 `LongValue`，FileUpload 读取时统一 `Number(...)`（续传/分片计算一致）。
3. **验收脚本定时精度**：`expires` 为 epoch 秒，URL 有效到该秒结束；首次在 5.3s 后仍 200（合法边界）→ 脚本改为等到当前 epoch 秒严格超过签名 `expires` 再断言 403（不是产品缺陷）；PNG 二次验收命中秒传导致 uploadUrl 为 null → 脚本处理 instant 分支。仅脚本修正，未改业务代码。
4. 其他：签名下载自校验（不使用 MinIO presigned GET 而是 HMAC 自签 URL）是我们为「短时效、过期失效」选择的可集成测试实现；MinIO 预签名用于直接 PUT 上传。详见 B。

**FAIL 最小修复清单：无**（E 七项全部 PASS；上面第 1 条已在验收内修复并重跑全绿）。

## H. 本地验收残留与清理

- 真实库：Flyway v7；`sys_file` 5 行 = 有效文件 4（`s7-ui-small.txt` 最新 UI 上传、`s7e2e-big-15k7rr.txt` 105 MiB、`s7e2e-direct-15k7rr.txt`、`s7e2e-photo-15inry.png`——最后一张是缩略图证据引用）+ 1 行 ABORTED（失败运行的 105MB 初始化，已通过 abort API 置 ABORTED，不会出现在列表）；`sys_file_upload` 16 行（15 COMPLETED + 1 ABORTED）；
  验收中失败的早期轮次文件/大对象已通过 DELETE + purge 清理（8 个）；`s7-ui-small.txt` 旧副本已清理。
- 用户：`s7e2e_*` 验收用户 5 个（其中最终 `s7e2e_15k7rr` 为第 4 项实时消息接收用户；早期失败轮次用户仍留）；角色等未新增；`sys_notification` 8 条（含系统通知 + 偏好跳过验证），`sys_notification_preference` 4（含保留的 disabled/enabled 行），模板 2 种子，任务 2 种子 + `sys_job_log` 8（E2E 触发失败/重试等），`sys_config` `s7e2e_*` 4 条（审计脱敏验证用）。
- 审计日志新增若干 `module=system`（config-create、file-delete/purge、template/job 等 E2E 动作）；登录日志新增 admin + s7e2e 登录若干。
- Redis：验收后清理 `auth:*` 键；Vite 5173、后端 8080 已停止。证据文件 (8 PNG + 2 XLSX + 2 JSON) 已归档 `docs/evidence/stage7/`；临时脚本在 `/tmp` 未提交（与 Stage 6 同做法）。
- 未手改 DB：只通过 Flyway V7 迁移建表/加列/种子；清理用 API（DELETE/purge、abort）。

## I. 已知边界（Stage 7 后）

- 审计导出为同步流式、50,000 行上限；超过请缩小筛选（Stage 10 可复用/升级异步导出+进度）；导出文件明文 XLSX，依赖鉴权 + 传输安全，敏感值已掩码。
- 文件：预签名直传 PUT 的 MIME/扩展名在初始化校验声明值，并不嗅探字节内容（真实内容类型由对象存储返回并由上游信任）；图片缩略图支持常见位图格式（webp 不行，见校验）；对象删除为尽力而为（先删对象再删 DB 行，中途失败需重试）；
  分片断点续传依赖 MinIO 的 listParts 状态（24h 会话过期）；单文件 1 GiB/分片 5–32 MiB 可配。
- 消息：Email/SMS 为 Mock 通道（日志，不外发）；订阅偏好只对发送时通道筛选生效；WS 长连接在握手时鉴权（登出后已建连不主动踢，新连接/重连被拒）；单实例本地 session 注册表 + Redis Pub/Sub 广播，多实例下连接在哪个实例都能收到（订阅广播）；
  调度器单实例轻量（无分布式锁，多实例可能重复执行 Cron；Stage 13/14 再加固）；`sys_job` handler 仅内置两个示例。
- 管理接口的 `@PreAuthorize`：个人收件箱/偏好只要求登录（self-scope，无 ops 权限也能看自己的），管理 send/list/templates/jobs 仍需 ops 权限；`ops:file:*` etc 未扩给其他角色（仅 SUPER_ADMIN 种子授权）。
- `@DataScope` 边界未变；新增列表（文件/通知/模板/任务/日志）只用 `@PreAuthorize` + tenant 归属，未加 dataScope。
- V1–V6 未改；V7 已应用真实 MySQL；测试 H2 schema 属 test 资源只用于测试。

## J. Stage 8 准备项（审批流引擎）

1. 从干净 `main` 新建 `stage-8`；先读 HANDOFF、`docs/STAGES.md` Stage 8（Max）、`docs/STATE.md`、Stage 7 记录。
2. V2 已有 `wf_*` 表（workflow 定义/实例/任务/节点等），`module-workflow` 仍空壳；先盘点 V2 DDL 字段、V4 `workflow:*` 权限码/菜单（含 `/workflow/*` component 可能缺失），不得改 V1–V7；新 DDL 只写 `V8+`。
3. 范围（STAGES Stage 8）：流程定义 JSON（节点/审批人规则/条件网关/结束）+ 版本；执行引擎（发起→任务→审批/驳回/转交/加签/撤回→条件流转→结束）；审批人规则（指定人/角色/部门负责人/上级/表单字段）；会签与或签；超时提醒/自动流转；businessKey 幂等；领域事件；定义 CRUD/发布/发起/待办已办/审批动作/实例查询；前端待办/详情/流程设计器。
4. 验收：全流程无死锁；会签全过才前进；或签一人过；条件分支正确；转交加签撤回正确；幂等；并发乐观锁；超时触发；测试全绿；事件可达。新增测试不得低于后端 71 / 前端 57 基线，保持 lint/format/build。
5. 约束延续：模块化单体（module-workflow 只通过 service 接口/事件与 iam 等交互，不跨模块查表）；审批人解析可调用 module-iam 的服务接口（如 `UserDirectoryService` 已验证的跨模块服务模式），`@DataScope` 不扩散；敏感字段/审计沿用 `@AuditLog`/SensitiveDataMasker；不引 Spring Cloud；不引 XXL-JOB。
6. 复用 Stage 7 能力：`@AuditLog`、`JobHandler`/`JobScheduler` 可挂超时提醒/自动流转（或内部延时调度）；WS/站内信可用于审批待办提醒；文件签名 URL 可用于附件；`PageResult`/`Long→String`/错误规范不变。
7. 阶段末：真实 MySQL+Redis 验收证据（JSON+截图）→ `docs/stage8-acceptance.md` → HANDOFF 标 ✅ → 权限矩阵同步 → commit `feat(stage8): ...` → 合并 `main --no-ff` → tag `stage-8-done`。
