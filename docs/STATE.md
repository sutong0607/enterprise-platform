# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-25（Asia/Shanghai）

## 当前目标

**Stage 12-1（统一搜索 / 开放平台 / 知识库）已完成并通过验收（PASS，最终 FAIL=0）**；下一步 Stage 12-2（计费），等用户明确指令后从干净 `main` 新建分支（建议 `stage-12b`）。Stage 12 整体未全部完成（计费 ⬜）。

## Stage 12-1 已完成

- **V12**（`V12__search_open_kb.sql`；真实 MySQL version=12 success=1；V1–V11 未改）：9 新表 `search_document`（MySQL FULLTEXT ngram）、`open_app`、`open_oauth_code`、`open_oauth_token`、`open_webhook`、`open_webhook_delivery`、`kb_space`、`kb_doc`、`kb_doc_version`；无物理外键；全套 tenant/audit/deleted/version。**权限 20（5139–5158）**：search 2、open 8、kb 10，全部授 SUPER_ADMIN（role1 158）；**菜单 5 个**（1150–1152、1160–1161，role_menu 150–154）→ 有效菜单 154、role1 菜单 154；`sys_permission` 共 158。V4 旧占位 `search:global:query` 保留。
- **`module-search`**：`SearchEngine` 抽象；`MysqlFullTextSearchEngine`（FULLTEXT ngram，短词/无命中 LIKE 回退；H2 用 LIKE）；可选 `ElasticsearchSearchEngine`（`SEARCH_ES_*`，默认关闭；镜像 best-effort，查询异常回退 MySQL）；`SearchService` 权限码 + CRM `DataScopeResolver`（ALL/SELF/DEPT/子树，**未用 @DataScope**）+ KB 空间/文档 ACL 过滤；`SearchIndexListener` after-commit；`SearchIndexService.rebuild` + `SearchIndexContributor` SPI；`GET /search`（search:global:use）、`POST /search/rebuild`（search:index:rebuild，audit）。
- **`module-open`**：AppKey/AppSecret 创建/编辑/启停/删除/轮换（AES-256-GCM 存储，`v1:`；secret 仅 create/rotate 返回一次）；`/open/api/**` 独立 `OpenApiSignatureFilter`（HMAC-SHA256 + timestamp ±300s + nonce 8–128 Redis SETNX 600s + Redis 固定窗口限流，Redis 挂了回退单机内存）；OAuth2 简化授权码（authorize→token→userinfo；code/token 仅存 SHA-256、code 单次）；Webhook 订阅/事件 after-commit/签名（`timestamp+"."+rawBody`）/首投+失败 PENDING 退避重试+@Scheduled 到期重试+人工重试+日志；公开 `/open/docs` HTML + `/open/docs/openapi.json`；`open:*` 权限。
- **`module-kb`**：空间 PUBLIC/ROLES/PRIVATE、目录/Markdown 文档（DOC/DIR）、DRAFT/PUBLISHED、只追加版本列表 + 回滚（复制旧内容追加新版本）、空间/角色/文档（INHERIT/RESTRICTED/PRIVATE）可见性；`KbAccess` 与搜索共用 `SearchVisibility.kbVisible`，越权 404；草稿仅创建人/编辑者；空间可见性变更重索引该空间已发布文档；`knowledge-base` rebuild contributor；`kb:*` 权限；`/kb/options`。
- **CRM 增量**：`CrmSearchSync` 发布 SearchDocumentChangedEvent + BusinessEvent（customer/opportunity create/update/delete/transfer/batchDelete/moveStage；transfer 重索引商机）；`CrmSearchIndexContributor`（name=crm）重建；`CrmCustomerService`/`CrmOpportunityService` 构造函数注入。
- **前端**：`GlobalSearch.vue`（顶栏 + ⌘K，弹窗 **append-to-body**，分组结果/engine/tookMs，点击跳转）；`views/open/app/index.vue`（ProTable、创建/编辑/启停/轮换/删除、一次性 secret 弹窗）；`views/open/webhook/index.vue`（ProTable、事件多选、一次性 secret、投递日志/重试）；`views/kb/index.vue`（空间选择+树+标签、全文搜索、Markdown 查看、编辑 dialog、发布、版本历史/回滚、删除、新建空间、`?docId=`）；`utils/kbTree.ts`、`utils/markdown.ts`（自研转义白名单渲染，无新依赖）；`types/{search,open,kb}.ts`、`api/{search,open,kb}.ts`。无新前端依赖。
- **后端测试**：**118 tests**（113 基线 + `Stage12SearchOpenKbIntegrationTests` 5：索引同步/权限过滤/rebuild；AppSecret 加密/轮换/签名/防重放/权限；Redis 限流+OAuth2；Webhook 签名/失败 PENDING→人工重试→SUCCESS/审计；KB ROLES/RESTRICTED/DRAFT 越权、版本回滚、空间重索引、rebuild）。**前端**：24 files / 94 tests（21/88 基线 + GlobalSearch 2 + OpenAppView 2 + KbView 2）；`pnpm lint`/`format:check`/`build` 通过。
- **真实环境 E2E**：API **68/68 PASS**（RID `1PFLM7`，`docs/evidence/stage12a/e2e-summary.json|md`：setup 9 / F1 6 / F2 7 / F3 15 / F4 14 / F5 17）；UI smoke **21/21 PASS**（RID `1PL9XE`，14 张 PNG，0 pageerror/0 5xx，`ui-summary.json|md`）；`gates.json`。真实环境 MySQL 26.7 + Redis + 8080 + Vite 5173；E2E 证明 FULLTEXT MATCH、Redis `open:rl:*` 值=4、真实本地 HTTP receiver 的签名/重试日志、KB 越权与版本回滚。
- **验收修复真实缺陷 2 个**：① GlobalSearch dialog 在带 `backdrop-filter` 的 header 中 fixed 包含块问题 → `append-to-body`；② `KbSpaceService.update` 将空间改为不包含自己的 ROLES 后 `requireVisible` 404/回滚 → 直接返回更新投影（更新前仍做可见性校验）。验收报告 `docs/stage12a-acceptance.md` §2 还列明脚本修正（非产品）。
- **文档**：`docs/stage12a-acceptance.md`、`docs/stage12a-search-open-kb.md`、`docs/permission-matrix.md` §14、`HANDOFF.md`（Stage 12-1 交付 + 12-2 准备项）、本文件、`README.md`、`frontend/README.md`、`.env.example`。

## 未完成 / 已知边界

- **Stage 12-2 计费未开始**（套餐/订阅/用量/账单/发票/支付回调幂等，独立 `module-billing`，需 V13+）；准备项见 HANDOFF 的「下一步：Stage 12-2」。等用户明确指令。
- Stage 12-1 边界：ES 仅为可选适配器（未在真实 ES 部署验证，未配置自动走 MySQL FULLTEXT）；Webhook 自动重试调度已实现但最终 E2E 走人工重试验证；OAuth2 为简化版（无 refresh/revoke/PKCE，无外部 OAuth 提供商）；KB 仅 Markdown 无 WYSIWYG；搜索布尔 OR 多词命中任意词、content 索引截断 60000 字；Open 管理写/审计不含 OAuth 回调；`OPEN_MASTER_KEY` 生产必须注入（默认 local key 仅本地）；Redis 不可用时 nonce/限流退化为单实例内存（生产需 Redis）；Webhook URL 允许 http/https 内网（SSRF 出口防护未做）。
- 既有约定不变：统一 Result/PageResult、Long→String、Access 仅内存、Refresh 仅 sessionStorage、无 Spring Cloud/XXL-JOB、`@DataScope` 仍只在 CRM 与 `/system/users` 列表；V1–V12 冻结，新 DDL 只写 V13+。
- 验收残留（详见 `docs/stage12a-acceptance.md` §4）：权限 158/role1 158、菜单 154/role1 154、search_document CUSTOMER 180 / OPPORTUNITY 20 / KB_DOC 7；open_app 有效 3（+6 软删失败轮/UI 重复）、oauth_code 2/token 2、webhook 有效 1（禁用）+1 软删、delivery 2 行 SUCCESS attempts=3；kb_space 有效 4、kb_doc 9（PUBLISHED 7/DRAFT 2）、kb_doc_version 17；audit search 4/open 26/kb 36；s12e 用户 16/角色 16/S12 客户 16。失败重跑 RID：API `1PEWEW→1PF3T6→1PENRH→1PFLM7`；UI 最终 `1PL9XE`。UI 演示 AppSecret 已在截图后 rotate（旧值失效）；证据 JSON/MD 不含 secret；8080/5173 已停，Redis 测试键已清；验收脚本 `/tmp/s12a-*.cjs` 未提交。

## 下一步：Stage 12-2 计费准备

1. 从干净 `main`（当前应已合并 tag `stage-12a-done`）新建 `stage-12b`；读 HANDOFF 的 Stage 12-2 准备项 + `docs/STAGES.md` Stage 12。
2. `module-billing` 独立模块 + **V13+** DDL（金额 DECIMAL(18,4)/时间 datetime(3)/tenant/audit/deleted/version/无物理外键/单表索引 ≤6）；权限 `billing:*` + 菜单 + role1 + permission-matrix。
3. 支付回调：验签 + 唯一幂等键（provider_txn_id/idempotency_key）+ 唯一索引 + 原始回调日志；重复回调只记一次、伪造/过期拒绝；金额 BigDecimal 全程精确并审计。
4. 复用 JobScheduler（到期/汇总）、NotificationService+WS（账单/到期提醒）、FileStorage 签名 URL（发票 PDF/账单下载）、ProTable；不扩 @DataScope；不引 Spring Cloud/XXL-JOB。
5. 验收：真实 API E2E（重复回调只记一次/伪造拒绝/金额精确/审计/越权）；前后端测试保底 118 / 24 files / 94 tests 并全绿；报告/证据 `docs/stage12b-*`、`docs/evidence/stage12b/`；PASS 后 commit → merge main --no-ff → tag `stage-12b-done`。
