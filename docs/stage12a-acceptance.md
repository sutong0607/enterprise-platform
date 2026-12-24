# Stage 12-1 搜索 / 开放平台 / 知识库 —— 验收报告

> 日期：2026-12-25（Asia/Shanghai）｜结论：**PASS**（F1–F5 全部通过；最终失败 0）
>
> 真实环境：MySQL 26.7.0（`enterprise_platform`）+ Redis 7（docker）+ Admin API `http://127.0.0.1:8080` + Vite `http://127.0.0.1:5173`；`OPEN_MASTER_KEY`、`OPEN_WEBHOOK_RETRY_INTERVAL_MS=3600000` 仅在启动命令注入，`.env` 未改。

## 1. 逐项验收（F1–F5）

| 验收项 | 结果 | 证据（真实环境 E2E，RID `1PFLM7`） |
| --- | --- | --- |
| **F1 新增业务数据 → 索引有记录（MySQL FULLTEXT/ES）** | **PASS** | F1 **6/6**：创建客户/商机后 `search_document` 分别出现 `CUSTOMER`/`OPPORTUNITY`（`uk_search_doc(tenant,doc_type,doc_id)`），标题/权限码/owner/dept/created_by 落库；真实 MySQL `MATCH(title,content) AGAINST('S121PFLM7' IN BOOLEAN MODE)` 命中（FULLTEXT）；创建/更新/删除分别 upsert / 改 title / 软删；重建索引后重新出现。`SHOW CREATE TABLE search_document` 证明 `FULLTEXT KEY ft_search_content(title,content) WITH PARSER ngram`。 |
| **F2 全局搜索 → 结果正确且按权限过滤** | **PASS** | F2 **7/7**：`GET /search` 按组返回 CUSTOMER+OPPORTUNITY；SELF 数据权限用户看不到管理员创建的客户（0 条），只看自己创建的（1 条）；管理员看得到两者；无 `search:global:use` 者 403；仅有 KB 权限者客户结果 0；`POST /search/rebuild` 从 `crm` + `knowledge-base` 贡献者重建并留下 audit（module=search）。UI 在顶栏 `⌘K` 打开、按组展示、点击跳 `/crm/customer?id=...`（`ui-01/02`）。 |
| **F3 AppKey 签名调 API → 验签通过 + 限流生效 + 重放被拒** | **PASS** | F3 **15/15**：创建 app 一次性返回 `ak_`+`sk_`，DB 只存 `v1:` AES-256-GCM 密文，详情/列表不回 secret；合法 HMAC ping 200；同 nonce 精确重放 401「重放」；改签名/超 ±300s 时间戳 401；禁用后 401；轮换后旧 secret 401、新 secret 200；App 限流 3 次通过（`X-RateLimit-Remaining=2,1,0`）、第 4 次 429+`Retry-After`，**Redis 键 `open:rl:1:<appKey>:<minute>` 值为 4**；OAuth2 authorize→token→userinfo 成功、token 仅存 SHA-256、授权码二次兑换 401、无 `open:app:list` 权限 403；open 写操作审计。 |
| **F4 Webhook 投递 → 签名正确、失败可重试、有日志** | **PASS** | F4 **14/14**：真实本地 HTTP receiver；`crm.customer.created` after-commit 事件同步产生 1 次 POST；`X-Webhook-Signature` = `sha256=`+`HMAC-SHA256(secret, timestamp+"."+rawBody)` 验证通过；payload 含 event id/type/aggregateId/title 且无 secret；首投 500 → `PENDING attempts=1 lastHttpStatus=500 nextRetryAt`；人工重试 #1 → 第二次 500、attempts=2 PENDING；#2 → 第 3 次 200、SUCCESS attempts=3、deliveredAt 有值，新时间戳重签正确；SUCCESS 后再重试 400；最终列表 1 行 SUCCESS，DB 同状态；禁用订阅后新事件不再产生投递；`@AuditLog(module=open)` 记录 webhook-create/retry/disable。UI 投递日志 dialog 显示 `SUCCESS 3/3 200`（`ui-07`）。 |
| **F5 知识库 → 文档权限生效（越权不可见）、版本可回滚、全文搜索可用** | **PASS** | F5 **17/17**：ROLES 私有空间 → reader 搜到/可读（200），outsider 搜索 0、文档/列表/空间均 404、空间列表不含；RESTRICTED 文档 → outsider 搜索 0、列表不含、直读 404，reader 可见；无 `kb:doc:edit` 的 reader 修改 403；DRAFT 对 outsider 404 且不入索引；publish v1 → 搜索 1；编辑回 DRAFT 并从索引移除；republish v2 → 搜索 1；versions `[2,1]`；rollback 到 v1 → 新版本 v3、历史 `[3,2,1]`、内容回 v1、索引 v2 关键字 0 / v1 关键字 1；版本表 3 行；空间改为 ROLES（排除 outsider）后搜索立即过滤且直读 404；`knowledge-base` contributor 重建仍保持私有/受限过滤；kb 写审计。UI 树/文档/搜索/编辑草稿/发布/版本 dialog/回滚全部通过（`ui-08`…`ui-14`）。 |

**API E2E 明细**：`docs/evidence/stage12a/e2e-summary.json` / `.md`，**68/68 PASS**（RID `1PFLM7`）：setup 9 + F1 6 + F2 7 + F3 15 + F4 14 + F5 17。检查逐条含真实 ID/DB/Redis/签名/响应证据。

**UI smoke**：`docs/evidence/stage12a/ui-summary.json` / `.md`，**21/21 PASS**（RID `1PL9XE`，E2E RID `1PFLM7`），**14 张 PNG**，**0 pageerror / 0 HTTP 5xx**。覆盖：登录；⌘K 全局搜索（分组、engine/耗时、点击跳转、快捷键开合）；开放平台应用列表/密钥前缀、创建→一次性 AppSecret→关闭→列表刷新；Webhook 列表/投递日志 SUCCESS；知识库空间选择/树/文档渲染/全文搜索/编辑为 DRAFT/发布/版本历史/回滚。截图：`ui-01…ui-14*.png`。

## 2. 验收中修复的真实缺陷（FAIL 修复清单）

最终 **FAIL=0**；验收期间发现并修复 2 个产品缺陷（均有回归验证）：

1. **全局搜索弹窗被压在顶栏里**（UI F1 截图暴露）：`GlobalSearch` 的 `el-dialog` 挂在 `AppHeader` 内，而 header 的 `backdrop-filter` 为 fixed 定位建立包含块，导致弹窗没有覆盖页面。修复：`append-to-body`，弹窗 teleport 到 body；单测加 `teleports` stub；重跑 UI smoke 与截图确认正常。
2. **空间改为不包含自己的 ROLES 时管理员收到 404 并回滚**（真实 E2E F5 暴露）：`KbSpaceService.update` 在应用新可见性后用 `requireVisible` 重新检查，自己刚被排除 → 抛 404（事务回滚），空间改不了。修复：更新后直接返回已更新投影（不再二次做可见性检查），仍保留更新前的可见性校验；重新 E2E 通过（outsider 失去访问，reader 保留访问）。

另有验收脚本问题（非产品缺陷，最终轮已修正）：HTML docs 请求需 `Accept: text/html`；FULLTEXT 查询/断言使用唯一 token；Snowflake ID 在 SQL 中用字符串而非 JS Number；admin 密码/`signedPing` 默认参数/登录 token 取值修正。失败轮 RID：API `1PEWEW` → `1PF3T6` → `1PENRH` → **`1PFLM7`**；UI 运行被覆盖由最终 **`1PL9XE`** 生成。

## 3. 门禁与测试

| 门禁 | 命令 | 结果 |
| --- | --- | --- |
| 后端（真实 H2 集成，基线 113 保持） | `JAVA_HOME=<jdk-25> mvn -B -ntp spotless:check test`（backend） | **118 tests / 0 failures / 0 errors / 0 skipped**；BUILD SUCCESS（113 基线 + `Stage12SearchOpenKbIntegrationTests` 5） |
| 前端单测（基线 21/88 保持） | `pnpm test`（frontend） | **24 files / 94 tests PASS**（21/88 基线 + GlobalSearch 2 + OpenAppView 2 + KbView 2） |
| 前端静态 | `pnpm lint`、`pnpm format:check`、`pnpm build` | ESLint 0 warning；Prettier check 通过；Vite build 成功（仅既有 chunk size 提示） |
| 迁移保护 | `git diff stage-11-done -- backend/admin-api/src/main/resources/db/migration/V1…V11` | 空（V1–V11 未改）；新增仅 `V12__search_open_kb.sql` |
| 约束 | 无 Spring Cloud/XXL-JOB；`@DataScope` 仍未扩散到 report/search/open/kb；搜索/KB 复用 IAM 服务与外键逻辑 | 通过（`grep '@DataScope' module-search/open/kb` 无结果） |

新增后端测试（`Stage12SearchOpenKbIntegrationTests`，5 tests）：搜索同步+数据范围/权限过滤+rebuild+审计；AppSecret 加密/一次性/禁用/轮换/签名重放/时间戳；Redis 限流契约 + OAuth2 授权码/单次兑换/哈希存储/userinfo；Webhook 签名/失败-PENDING/重试-SUCCESS/日志/Success 拒绝再重试/禁用不投递；KB 空间 ROLES、文档 RESTRICTED、draft 404、版本回滚、空间变更重索引、contributor rebuild。
新增前端测试：`components/__tests__/GlobalSearch.spec.ts`（分组结果+点击跳转+空关键词+MetaK 开合）；`views/open/__tests__/OpenAppView.spec.ts`（列表/创建+一次性 secret/编辑）；`views/kb/__tests__/KbView.spec.ts`（树+Markdown 渲染+全文搜索；发布+版本 dialog+回滚）。

## 4. 真实库状态（验收后）

- Flyway：**version 12 success=1**（V1–V11 未变）。新增 9 表；`search_document` 索引：`ft_search_content FULLTEXT(title,content)` ngram + `uk_search_doc(tenant_id,doc_type,doc_id)`。
- 权限：**158** 行（role1 持有 158）；V12 新增 20（5139–5158，search 2 / open 8 / kb 10），全部授 role1；V4 既有 `search:global:query` 占位保留未用。`open:app:*` 等新码见权限矩阵 §14。
- 菜单：有效 **154**，role1 菜单 **154**；新增 5（1150/1151/1152/1160/1161），role_menu 150–154。
- 验收数据（保留用于复核）：`search_document` 有效 CUSTOMER 180 / OPPORTUNITY 20 / KB_DOC 7（含重建后）；`open_app` 有效 3（2 个最终 E2E app + 1 个 UI 创建 app，另 6 个失败轮/UI 重复软删）；`open_oauth_code` 2、`open_oauth_token` 2；`open_webhook` 有效 1（已禁用，最终 E2E 订阅）+ 1 已软删；`open_webhook_delivery` 2 行 SUCCESS attempts=3（最终+先前轮次）；`kb_space` 有效 4（PUBLIC 1 / ROLES 3）、`kb_doc` 有效 9（PUBLISHED 7 / DRAFT 2）、`kb_doc_version` 17；`sys_audit_log` module=search 4 / open 26 / kb 36；验收用户 `s12e%` 16、角色 `S12E%` 16、S12 客户 16。
- 清理/安全：UI 验收用的一次性 `sk_` AppSecret 在截图后通过 **rotate-secret** 轮换，截图 (`ui-04`) 中展示的旧值已失效；E2E/证据 JSON/Markdown 均未写入任何 secret（只记录 AppKey、appId、webhookId、docId 等非秘密）。验收结束后 8080/5173 停止，Redis `open:*` / `auth:*` 测试键清理（按以往收尾）；MySQL 仅 Flyway + API/UI 数据，未手改 schema。

## 5. 证据文件

- `docs/evidence/stage12a/e2e-summary.json` / `e2e-summary.md`（68 checks，逐条证据 + meta；无 secret）
- `docs/evidence/stage12a/ui-summary.json` / `ui-summary.md`（21 checks、14 PNG、0 pageerror/5xx）
- 截图 `ui-01-global-search-results.png` … `ui-14-kb-after-rollback.png`（搜索弹窗、跳转、应用列表/一次性密钥、Webhook 列表/日志、KB 树/文档/搜索/草稿/发布/版本/回滚）
- 设计/接口/安全说明：`docs/stage12a-search-open-kb.md`；权限矩阵：`docs/permission-matrix.md` §14；状态/交接：`docs/STATE.md`、`HANDOFF.md`。
