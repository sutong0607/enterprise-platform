# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-24（Asia/Shanghai）

## 当前目标

**Stage 7（审计 / 文件 / 消息）已完成并通过验收**；下一步 Stage 8（审批流引擎），等用户明确指令后再从干净 `main` 开 `stage-8`。

## Stage 7 已完成（tag 前状态）

- **A 审计导出**：`GET /system/audit-logs/export`（`system:audit:export`）与 `GET /system/login-logs/export`（`system:loginlog:export`）。
  **定案：同步流式 XLSX**（POI `SXSSFWorkbook` 直接写响应流，单次 ≤50,000 行；HTTP 200 + `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet` + `Content-Disposition: attachment; filename="audit-logs-<时间>.xlsx"`，不包 Result；失败仍标准 Result JSON）。
  筛选参数/排序白名单与列表一致；`requestParams`/`errorMsg`/`message` 导出时再过 `SensitiveDataMasker.mask`；导出动作也 `@AuditLog`。
  实现：`iam/admin/service/LogExcelExporter` + 两个 QueryService 的 `exportList`（共用筛选 wrapper）+ 控制器 `@GetMapping("/export")`。
- **B 文件中心**：新 `FileStorage` 抽象 → `MinioFileStorage`（MinIO SDK 9.0.4；`MINIO_*` 配置，启动 `ensureBucket()` 创建 `enterprise-files`）/ `MemoryFileStorage`（仅 test）。
  接口：`POST /files/uploads/multipart`、`POST /files/uploads/direct`、`GET /files/uploads/{id}`、`PUT .../parts/{n}`（octet-stream）、`POST .../complete`、`POST .../abort`、`GET /files`、`/files/trash`、`/files/stats`、`/files/{id}`、`/files/{id}/download`、`/files/{id}/thumbnail`、`DELETE /files/{id}`、`POST /files/{id}/restore`、`DELETE /files/{id}/purge`、`GET /files/signed-download`。
  预签名直传→确认落 `sys_file`；分片 init/upload/listParts/complete/abort；sha256 秒传（init instant + complete 并发去重）；Thumbnailator 缩略图；**HMAC 自签下载 URL**（默认 60s，过期/篡改 403；`/api/files/signed-download?...`）；回收站软删/恢复/purge；扩展名+Content-Type 白名单、1GiB、5–32MiB 分片、≤10000 片、每片字节精确校验。
  权限复用 `ops:file:list/upload/download/delete`，V7 新增 `ops:file:restore`、`ops:file:purge`。
- **C 消息中心**：个人站内信 `GET /notifications` / `unread-count` / `{id}/read` / `read-all`（仅认证，self-scope）；管理 `GET /notifications/admin/list`、`POST /notifications/admin/{id}/read`、`POST /notifications/send`（ops 权限）；
  模板 `/ops/notification-templates` 全 CRUD（`{{var}}` 渲染、软删唯一检查）；`Notifier` 接口 + `EmailNotifier`/`SmsNotifier` Mock（日志），SITE 落库；订阅偏好 `GET/PUT /notifications/preferences`（3 类型 × 3 通道，默认全开，V7 `sys_notification_preference`）。
  **WebSocket** `/ws/notifications?token=<AccessToken>`：握手复用 `JwtService.parseAccessToken` + `AuthStore` 黑名单，无/坏/过期 → HTTP 401；`@EnableWebSocket` + handler；`SecurityConfig` 只 permitAll `/ws/**`（拦截器鉴权）。
  Redis Pub/Sub 频道 `platform:ws:notification`：`RedisPushPublisher` + `RedisMessageListenerContainer` → `PushDispatcher` → 本地 session 注册表（多实例各订各投）；test profile 用 LocalPushPublisher。信封 type=connected/notification/unread/pong；createdAt 用格式化 String；心跳 25s、重连指数退避（5s→30s）。
  前端 `stores/notifications.ts` + `NotificationBell.vue`（未读徽标>99→99+、popover 最近 10 条、全部已读、跳转 linkUrl、设置/查看全部）；`AppHeader` 挂载 start/退出 reset。
  **轻量调度**：`JobScheduler` 单守护线程 30s 轮询 sys_job（status=1；缺 next_run 只算不执行；到期先推进再执行；跨租户显式上下文）；handler 白名单 `system.heartbeat`/`system.flaky`；
  `POST /ops/jobs/{id}/execute` 手动触发、`POST /ops/jobs/logs/{logId}/retry` 仅失败可重试（attempt+1、retryOf、RETRY）；`retry_count` 0~5 自动重试、`retry_interval_seconds`；`attempt/retry_of/trigger_type` V7 增列；`GET /ops/jobs/logs` 查询 sys_job_log；V7 种子任务 id1 系统心跳、id2 失败重试演练。
- **前端**：`FileUpload.vue`（multipart 分片并发顺序/进度/秒传/断点续传 resumable 会话 localStorage + 进度查询、继续上传）替换 `UploadPlaceholder.vue`（已删；用户表单头像接 `form.avatar`=fileId）；
  新增 `views/ops/{file,notification,template,job,notification-settings}/index.vue` 5 页；`api/files.ts`、`api/message.ts`、`types/ops.ts`、`utils/download.ts`；audit/loginlog 页加导出按钮；Vite `/ws` 代理。
- **Flyway V7**（仅新增，V1–V6 未改；真实 MySQL version=7 success=1）：`sys_file_upload`、`sys_notification_preference`；ALTER `sys_notification.link_url`、`sys_job.retry_count/retry_interval_seconds`、`sys_job_log.attempt/retry_of/trigger_type`；新权限 3（5123–5125）；
  新菜单 3（1129 通知设置 C、1130/1131 文件恢复/彻底删 F，父 1042/1043）；授 SUPER_ADMIN；字典 `notification_type`（13）+3 数据；模板 2；任务 2。
  真实库：权限 **125**（system 43、ops 20），**有效菜单 131**（deleted=0；表内 140 含早期 9 个软删），role1 权限 125、菜单 131。
- **测试**：后端 **71**（57 基线 + `Stage7FileAndExportIntegrationTests` 8 + `Stage7MessageJobWebSocketIntegrationTests` 6）；
  前端 **11 files / 57 tests**（48 基线 + FileUpload 4 + NotificationBell 2 + NotificationSettings 3）；`mvn -B -ntp spotless:check test`、`pnpm lint`、`format:check`、`build` 全绿。
- **真实验收**：`docs/evidence/stage7/e2e-summary.json` **58/58 PASS**（7 项 required 全过：105MiB 21 片断点续传/秒传/下载 sha；非法类型/超限 400；签名 TTL5s 过期 403；WS 实时推送→已读→unread 0；无 token 401；job 触发失败→日志→重试成功；审计导出脱敏 XLSX 34 行无原手机号）；
  `ui-summary.json` **13/13 PASS**（8 张截图；铃铛、5 个 ops 页、FileUpload 真实 UI 上传成功、日志弹窗、设置 9 开关、0 JS 异常）。**总体 PASS，FAIL 最小修复清单：无**；报告 `docs/stage7-acceptance.md`。
- 验收中修复：`PushMessage.createdAt` LocalDateTime → 格式化 String（Redis JSON 反序列化）；`FileUpload` 的 `chunkSize` Number 归一；验收脚本边界修正（epoch 秒、秒传分支、xlsx helper）。

## 未完成 / 已知边界

- 审计导出为同步流式、50k 行上限（大导出需缩窄筛选；异步导出留后续）；
- 文件：直传的 MIME/扩展名是初始化声明值，不嗅探字节；缩略图仅常见位图（webp 不行）；purge 是删对象+删 DB 行（尽力而为）；会话 24h；单文件 1GiB/分片 5–32MiB 可配；
- 消息：Email/SMS 仅 Mock 日志；订阅偏好只在发送时按通道过滤；WS 只握手时鉴权（登出后旧连接不主动踢，重连会被拒）；调度器单实例轻量无分布式锁（多实例 Cron 可能重复，Stage13/14 加固）；
- `@DataScope` 仍只在 crm demo 与 `/system/users` **list()**；新增文件/通知/模板/任务列表均仅 `@PreAuthorize` + tenant，不要扩散；
- V1–V6 未改；未手改库（只 Flyway V7 + API 写数据）；软删唯一键不释放的既有约定不变；`PageResult` 用 `list/total/page/size`，Long→String 不变；Access 仅 Pinia 内存、Refresh 仅 sessionStorage 不变；
- 残留 data（见 HANDOFF/验收报告 H）：`s7e2e_*` 用户 5、`sys_notification` 8、偏好 4、`sys_job_log` 8、`sys_config` s7e2e 4、有效文件 4 + 1 ABORTED（`s7e2e-big-15k7rr.txt` 105MiB 等）；早期失败轮次文件已 purge 清理；8080/5173 已停；Redis `auth:*` 已清。
- Stage 8 未开始（审批流引擎，强度 Max）；不得跳阶段；新 DDL 只写 `V8+`。

## 下一步：Stage 8（准备项）

1. 从干净 `main` 新建 `stage-8`；读 HANDOFF、`docs/STAGES.md` Stage 8、本文件。
2. 盘点 V2 `wf_*` 表与 V4 `workflow:*` 权限/菜单；`module-workflow` 目前空壳；V1–V7 不可改，新 DDL 只写 `V8+`。
3. 范围：流程定义 JSON/版本、执行引擎（发起→任务→审批/驳回/转交/加签/撤回→条件网关→结束）、审批人规则（指定人/角色/部门负责人/上级/表单字段）、会签/或签、超时提醒/自动流转、businessKey 幂等、领域事件、定义 CRUD/发布/待办已办/实例查询、前端待办/详情/流程设计器。
4. 验收：无死锁；会签全过才前进/或签一人过；条件分支/转交/加签/撤回正确；幂等；并发乐观锁；超时触发；测试全绿；事件可达。
5. 保持后端 71 / 前端 57 基线；模块边界（workflow 通过 service 接口用 IAM，如 Stage7 的 `UserDirectoryService` 模式）；复用 @AuditLog、JobHandler/JobScheduler（超时提醒）、通知+WS（待办提醒）、文件下载签名（附件）；不引 Spring Cloud/XXL-JOB；`@DataScope` 不扩散。
6. PASS 后：`docs/stage8-acceptance.md` + `docs/evidence/stage8/` → HANDOFF 标 ✅ → 权限矩阵 → commit → `--no-ff` main → tag `stage-8-done`。

## 踩过的坑（Stage 7 新增）

- **Jackson 3 的 LocalDateTime 往返不一致**：HTTP 输出是 `yyyy-MM-dd HH:mm:ss.SSS`（空格），但 `JsonMapper.readValue` 默认按 ISO `T` 解析 → Redis Pub/Sub 里的 `PushMessage` 若含 LocalDateTime 会被 `PushDispatcher` 当 malformed 丢弃、WS 收不到。跨进程 JSON 信封用已格式化 String 或用能往返的 ISO 字符串，别直接塞 LocalDateTime。
- **Long 字段序列化为 String**：`MultipartInitResponse.chunkSize`（Long）是字符串；前端必须 `Number()` 归一（`totalChunks` 是 Integer 为数字）；同理 `fileSize` 等。
- 签名过期用 epoch **秒**：`expires` 是 `Instant.now().plus(ttl).getEpochSecond()` 截断；校验条件 `expires < nowSec`，因此 URL 实际有效到该秒结束（~5.x 秒）。测试等待要等当前秒严格超过 expires；业务上仍属短时效。
- `SecurityConfig` 对 `/ws/**` 只做 permitAll，认证在 `JwtHandshakeInterceptor`（返回 false 时需自行 `response.setStatusCode(401)`，否则默认无状态）；无 token 的 curl 握手应看到 401。
- `NotificationSessionRegistry` 只在本地实例投递，必须经 Redis Pub/Sub 广播才能多实例；`@Profile("test")` 用本地 publisher，H2 测试启用 `RANDOM_PORT` + 真 WebSocket 验证。
- 回收站/物理删除不能用 MyBatis-Plus 默认逻辑删（SELECT 会自动加 deleted=0）：显式 mapper SQL 查 deleted=1 / restore / 物理 delete；`purge` 前必须确认行在回收站。
- 分片上传的 MinIO 分片列表是权威进度（listParts），不要自己编造；每片实际字节必须精确等于 `min(chunkSize, remaining)`；MinIO 要求除最后一片外 ≥5MB，`chunkSize` 范围 5–32MiB；测试 profile 把 chunk/min 降到 1024 以快测。
- 预签名 PUT：MinIO `MinioAsyncClient`（9.x 同步 `MinioClient` 未暴露 multipart）；`CreateMultipartUploadArgs` 没有 contentType builder → 用 `.headers(new Http.Headers(Map.of("Content-Type", ...)))`；okhttp 5 KMP meta jar 需显式 `okhttp-jvm` 依赖才能编译（pom 已加）。
- 导出 XLSX 解析（openpyxl）注意字符串迭代坑（`"key" in text` 而不是 any over chars）；验收脚本的旧 RID 轮次/PNG 秒传 instant 分支要清理/兼容。
- V7 新种子 id 已避开既有 fixed id + Stage 4–6 E2E 的 snowflake 菜单 id；新增权限/菜单的 role 关联 id 用 123–125 / 129–131（检查过空闲）。
