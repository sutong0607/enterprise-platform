# Stage 14 验收报告 · 性能与安全加固

> 阶段：Stage 14 ｜ 日期：2026-12-25（Asia/Shanghai）｜ 分支：`stage-14`（从干净 `main` `49f577b` / tag `stage-13-done` 切出）
> 约束确认：**V1–V13 冻结，新 DDL/索引仅 `V14__perf_indexes.sql`**；未引 Spring Cloud / XXL-JOB；`@DataScope` 未扩散；未为性能削弱 BCrypt/权限校验；密钥未入库。
> 文档：[`stage14-performance.md`](./stage14-performance.md)、[`stage14-security.md`](./stage14-security.md)；证据 `docs/evidence/stage14/`（`gates.json` 汇总）。

## 结论

**PASS（A–D 全部完成并有实测证据；关键项无 FAIL）。** 基线保持全绿：Stage 13 的 **127 后端单测 / 33 files 145 前端测试 / 集成 6 / E2E 7** 全部保留并通过 → Stage 14 最终为 **后端 138 tests / 前端 34 files 149 tests / 集成 6/6 / E2E 7/7**；新增 V14 在真实 MySQL 与全新 Testcontainers MySQL 8.4 上均 Flyway success=1。

## A. 性能

| 项 | 结果 | 证据 |
| --- | --- | --- |
| k6 压测脚本（登录/auth/me/客户列表/审批待办/报表查询/计费账单） | `perf/k6/core-flow.js` + `perf/prepare-captchas.py` + `perf/run-k6.sh`；6 场景 20s 并行；真实栈 | `perf-summary.json`、`perf-before.json`、`perf-after.json` |
| 目标基线 | 读接口 **P95 < 300ms**、错误率 **< 0.5%**、登录 P95 < 800ms（BCrypt 不降 cost）；k6 thresholds 强制 | `perf/k6/core-flow.js` `thresholds` |
| 实测（before / after warm） | 错误率 **0% / 0%**；总 P95 **28.6 / 41.6ms**；login 127.9 / 153.4ms；me 18.6 / **15.0ms**；customers 21.3 / 32.2；workflow_todo 31.1 / 43.2；report_query 19.1 / 28.9；bills 36.2 / 56.5 — **全部达标** | `perf-summary.json` |
| 瓶颈记录 / 噪声说明 | 测量时宿主机 load average 9–20（无关系统进程 ANECompilerService/BackgroundShortcutRunner 等占 CPU）→ after 墙钟 P95 偏高，**不作为“全面变快”的依据**；after 冷启动更慢（JIT），after2 warm 为对比值。确定性收益见下三行 | `perf-summary.json.notes` |
| 慢 SQL | 已开启 MySQL 慢查询日志（`long_query_time=0.05`，`my.cnf` 重启生效）：48 条 → 分组 TOP（/auth/me 菜单树 12 次 1345ms 112ms avg、sys_user 8 次、billing 列表、wf_task todo 列表、sys_role…）；每查询 `EXPLAIN FORMAT=JSON`，见 `stage14-performance.md` §2 | `slow-sql-before.json`、`slow-sql-after.json` |
| 索引优化（V14） | `billing_bill_list`：filesort → **无 sort**（PRIMARY 反向扫描）；`wf_task_todo`：`Sort row IDs` → **无 sort**（`idx_wf_task_tenant_assignee_status_created`）；`sys_menu` 加辅助索引；/auth/me 菜单树改缓存消除重复查询。EXPLAIN before/after 已对比。真实 MySQL Flyway **V14 success=1**；索引数 `wf_task=6`、`billing_bill=5`、`sys_menu=5`（≤6） | `slow-sql-*.json`、`backend-coverage` 不相关；`V14__perf_indexes.sql` |
| 多级缓存 | **Caffeine L1 + Redis L2**：权限（L1 10k/≤30s + Redis 300s）、菜单（L1 20s，key 含权限 hash）、字典选项（L1 60s + Redis 300–360s jitter，负缓存）、报表（L1 ≤15s + Redis）；写路径先 DB 后删缓存；Redis 故障 fail-open 回源 DB | `docs/stage14-performance.md` §3、`Stage14CacheUnitTests` 3/3、`Stage14RateLimitIntegrationTests` 通过 |
| 线程与连接 | 虚拟线程 `spring.threads.virtual.enabled=true`（可 env 关闭；E2E/138 测试/真实请求通过）；Tomcat max 200/min-spare 20/8192 connections/20s 超时；Hikari max 20/min-idle 5/conn-timeout 3s/leak 20s；Redis timeout 2s；优雅停机 20s | `application.yml`、`docs/stage14-performance.md` §4 |
| 前端打包与首屏 | Element Plus 改按需自动引入（unplugin-vue-components + ElementPlusResolver）+ 移除全量 CSS/全局 use；Sentry 懒加载（DSN 空不下载）；target es2022；路由懒加载保持。入口 JS **1303→678KB（-48.0%）**，入口 CSS **376→135KB（-64.0%）**；E2E UI smoke 9 页通过 | `bundle-before/after/summary.json`、`frontend/vite.config.ts`、`src/main.ts` |
| Lighthouse（桌面） | 生产构建 `vite preview` + 真实 /api：**Performance 100**，FCP 493ms，**LCP 511ms**，**CLS 0**，TBT 0ms，TTI 513ms，总字节 248KiB，console error 无 | `lighthouse-summary.json`、`lighthouse-desktop.json` |
| INP / Web Vitals 实验室 | Playwright event timing（真实登录后点 8 个菜单 + 用户菜单 + 铃铛）：**INP(P98) 32ms**（good≤200）、LCP 168ms、CLS 0、TTFB 7ms；全 good | `web-vitals-lab.json`（`e2e/tools/measure-web-vitals.mjs`） |

- 所有报告数字与命令见 `docs/stage14-performance.md`；k6 用 `--summary-export` JSON 固化。
- 说明：perf 环境放宽了每 IP 的 k6 登录限流（2000/min）以容纳固定 1 VU 高频登录场景；默认 60/min 限流仍生效并有专门限流测试（见 C）。
- 前端 coverage 最终：lines **79.87%** / statements 77.22% / branches 66.8% / functions 80.46%（阈值 70/70/55/65 通过）；174 文件? 实际 **34 files / 149 tests**。

## B. 缓存治理

| 模式 | 实现 | 验证 |
| --- | --- | --- |
| 击穿（单飞） | `Caffeine.get(key, loader)`：并发 miss 只执行一次 loader（权限 L1、字典 L1）；Redis 层沿用既有原子 INCR/SETNX | `Stage14CacheUnitTests.concurrentMissesCollapseToASingleLoaderCallAndEmptyResultIsNegativelyCached`：8 线程并发 → loader 恰好 1 次 |
| 穿透（负缓存） | 字典 loader 返回空列表也写入 L1/L2（空结果缓存）；空 dictType 直接返回空 | 同上测试：空结果二次调用 loader 仍 1 次 |
| 雪崩 | 字典 Redis TTL `300 + random(0..60)` 抖动；L1 各层有界 maxSize+TTL；Redis 故障 catch → DB 回源（fail-open） | 代码 + `docs/stage14-performance.md` §3；`RedisReportCache` 失败 → null（miss）；`DictOptionCache` Redis 异常 → DB |
| 热点 key 与一致性 | 写明：**先更新 DB 再删缓存**（dict 写路径 evict L1+L2；权限 after-commit evict L1+Redis）；菜单 key 含权限 hash（权限变更即失效，role_menu 变更≤20s）；报表只按 TTL（L1≤15s 有界）；无读路径写缓存回填的写-读竞争 | `docs/stage14-performance.md` §3；`Stage14CacheUnitTests.dictOptionCacheServesFromL1AndReloadsAfterEviction` |

- 说明：不引入 Bloom 过滤器（负缓存 + 参数化查询在此规模足够；高基数恶意 key 场景可后续加）；未引入 Redis Pub/Sub 跨实例失效广播（L1 短 TTL 兜底；dict 写操作后 L2 delete 立即生效，其他实例 L1 最多陈旧 60s，菜单 20s，权限 ≤30s）。
- 发现并修复的真实问题：字典缓存初版用 `getIfPresent`+loader（并发可重复加载）→ 改为 `Caffeine.get(key, fn)` 单飞；`/auth/me` 菜单未被缓存（慢日志 TOP1）→ 新增 20s keyed-by-permission-hash 缓存。

## C. 安全专项

| 项 | 结果 | 证据 |
| --- | --- | --- |
| SQL 注入（报表/搜索/排序白名单） | 新测试全部拦截或不泄漏：report dataset UNION / 堆叠 DELETE → 400；sortBy 堆叠 DDL → 200/400 且表/行不变；CRM keyword / 全局搜索 `' OR 1=1 --` → 0 行、无 `sys_user`/admin 泄漏；既有 Stage11 护栏测试通过 | `Stage14SecurityIntegrationTests.sqlInjectionAttemptsAreRejectedOrHarmless`；`security-summary.json` |
| 命令注入 | 代码库无 `Runtime.exec`/`ProcessBuilder`（grep 0 命中） | 同上 |
| XSS（富文本白名单） | `utils/markdown.ts` escape + 白名单标签；`<script>`/`<img onerror>` 被转义不产生标签；`javascript:`/`data:` 链接不生成 `<a>`；代码块保持转义；新增 `markdown.spec.ts` 4 用例 | 34 files / 149 tests；`docs/stage14-security.md` §1 |
| CSRF | 纯 Bearer、STATELESS、无 Cookie 会话：仅 `JSESSIONID` Cookie → 401，登录响应无 `Set-Cookie`，Bearer 200 | `apiIsStatelessBearerOnlySoCookiesDoNotAuthenticateAndNoCookieIsIssued` |
| 越权 | 既有 Stage4 五种 data_scope / 越权改 / 跨租户 / tenantCode 测试全部保留通过；新增无权限角色跨 **report/file/billing/KB/CRM/workflow 8 端点全部 403**、SUPER_ADMIN 200；Stage 13 真实 MySQL IT 跨租户 404 仍通过 | `noPermissionRoleIsDeniedAcrossReportFileBillingKbCrmWorkflow` + 既有测试 + `integration-summary.json` |
| 敏感字段加密存储 | `sys_user.mobile` **AES-256-GCM**（`enc:v1:`，随机 IV；key=`FIELD_ENCRYPTION_KEY`，空回退 JWT secret 仅本地）；V14 将列扩为 `VARCHAR(255)`；API 解密返回；既有 Open AppSecret/Webhook AES-GCM、OAuth token SHA-256、BCrypt 保持 | `mobileIsEncryptedAtRestDecryptedForApiAndPhoneMaskedInAuditLog`；V14 |
| 输出脱敏（日志/审计/导出） | `SensitiveDataMasker`（JSON 字段 password/token/secret/mobile/phone→***、手机号正则）用于审计持久化与审计/登录日志 Excel 导出；新测试 CRM 客户 phone → 审计 `request_params` 无原号、含 `***`、全表无原手机号 | 同上 |
| 安全响应头 | 新增后端 `SecurityHeadersFilter`：nosniff/DENY/no-referrer/Permissions-Policy/CSP(`default-src 'none'`)；**HSTS 仅 HTTPS**（`isSecure` 或 `X-Forwarded-Proto: https`）；Nginx TLS 模板启用 HSTS；plain 无 HSTS 测试 | `securityHeadersArePresentAndHstsOnlyOnHttps`；`deploy/nginx/https.conf.template` |
| 限流防刷 | 新增 `AbuseRateLimitFilter`：captcha 120/min、login 60/min、payment-callback 120/min per IP（Redis INCR 60s 窗口 + 内存回退；env 可调；dev/prod 启用）；超限 **429 + Retry-After + X-RateLimit-Limit + Result body + traceId**；失效锁定（Stage3 5 次/15min/锁 900s）既有；开放平台限流、回调 nonce/HMAC 既有 | `Stage14RateLimitIntegrationTests`（低配额：captcha/login/callback 第 3 次均 429）；Stage3 测试通过 |
| 依赖漏洞 | Trivy `0.62.1` fs（`vuln,secret`, HIGH+CRITICAL, ignore-unfixed）：**19 个依赖文件、HIGH/CRITICAL=0、secret=0**；新增 `.github/dependabot.yml`（maven/npm/actions/docker 周更）；CI Trivy 门禁保留 | `trivy-summary.json`、`trivy-fs.json` |
| 文件上传 | 既有：扩展名白名单 + Content-Type 白名单 + 大小上限 + 分片/sha256 校验 + 短时效签名 URL（下载 60s/上传 900s）；Stage7 测试通过 | 既有测试 + `docs/stage14-security.md` §7；**魔数嗅探未实现（残留）** |

- 新增测试总数 **11**：Security 5、DataProtection 2、RateLimit 1、CacheUnit 3（含单飞/负缓存）；`security-summary.json` 11/11 PASS。

## D. 数据保护与合规

| 项 | 结果 | 证据 |
| --- | --- | --- |
| 租户注销/删除（软删→归档→物理清理） | **新增**：`POST /system/tenants/{id}/purge`（`system:tenant:delete` + `@AuditLog(module=system, action=tenant-purge)`，body `{reason}`）；`TenantLifecycleService` 单事务：全租户行 JSON 归档 → `sys_tenant_archive`（V14 新表：table_counts_json/archive_json/status/reason/created_by/created_at）→ 软删 `sys_tenant(status=0,deleted=1)` → **物理 DELETE 全部 tenant_id 行**；默认租户 1 → 400，未知 → 404，缺 reason → 400；归档保留（清理循环排除 archive 表） | `tenantDestructionArchivesThenPhysicallyPurgesAndKeepsTheDefaultTenant`（2/2 DataProtection PASS）；V14 真实 MySQL 建表成功；`tenant-purge` 审计行+WARN 日志带 traceId |
| 日志留存 | **新增** `LogRetentionService` + `@Scheduled(cron 0 30 3 * * *)`：审计 180 天 / 登录日志 90 天窗口，按 5000 分批删除，幂等；dev/prod 启用（H2 测试默认关闭）；失败只 WARN；env 可调 | `logRetentionDeletesOnlyRowsOlderThanTheConfiguredWindow`；`.env.example` |
| 导出脱敏 | 审计/登录日志 Excel 导出经 `SensitiveDataMasker`（既有 Stage7）；`@PreAuthorize` 保护导出 | 既有 `Stage7FileAndExportIntegrationTests` 通过 |
| 审计/日志写入 | `@AuditLog` 写操作持久化：trace_id、module/action、request_params 脱敏、success/error_msg；租户销毁写 `tenant-purge` 审计 | 新测试 + 既有 |
| 其它 | `TEST_ENDPOINTS_ENABLED=false`（prod）；`FIELD_ENCRYPTION_KEY` 入 `.env.example` 说明；证书/密钥 gitignore；无物理外键；归档表 `created_by/created_at` 记录 | `.env.example`、`.gitignore` |

- **残留/未做**（如实）：① `crm_contact.mobile` / `crm_customer.phone` 仍明文存储（审计/导出已脱敏），`sys_user.mobile` 历史存量未回填加密（新写入加密、读取兼容）；② 无身份证字段；③ 回调原始日志未加密；④ `FieldCipher` 密钥轮换未实现；⑤ 导出动作未单独记审计；⑥ 大租户归档为 DB LONGTEXT JSON（未接对象存储）；⑦ 文件上传无魔数嗅探。

## E. 门禁与基线（全部重跑）

| 门禁 | 结果 |
| --- | --- |
| 后端 `mvn -B -ntp spotless:check verify` | **138 tests / 0 failures / 0 errors / 0 skipped**，BUILD SUCCESS；JaCoCo aggregate 生成 |
| 后端覆盖率（核心行覆盖 ≥70%） | common 88.3% · iam 89.0% · workflow 90.8% · form 80.8% · crm 88.5% · billing 85.0%（permission N/A）；`scripts/check-backend-coverage.mjs` PASS → `docs/evidence/stage14/backend-coverage.json` |
| 前端 lint / format:check / build | 全 exit 0 |
| 前端 `test:coverage` | **34 files / 149 tests**；lines 79.87% / statements 77.22% / branches 66.8% / functions 80.46%（阈值通过） |
| 集成（真实 MySQL 8.4 + Redis 7，`-Pit`） | **6/6 PASS**（Flyway 现为 **V14**，14 applied；新增 `sys_tenant_archive` 表存在断言）→ `integration-summary.json` |
| Playwright E2E（真实栈，新前端 + 新后端） | **7/7 PASS**（RID `E14E2E`，14.0s），0 失败；UI smoke 9 页 0 pageerror/0 5xx |
| 前端 bundle/Lighthouse/INP | 见 A 表（入口 JS -48%/CSS -64%；Lighthouse 100 / LCP 511ms / CLS 0；INP 32ms 全 good） |
| Trivy fs | HIGH/CRITICAL 0，secret 0 |
| k6 | 6 场景全部门槛 PASS（0.00% 错误；P95 均 <300ms / login <800ms） |
| 告警/可观测（Stage13 保留） | `/actuator/prometheus`、traceId 探针、`slow-sql probe` 等 Stage13 证据不受影响；V14 后 `/actuator/prometheus` 仍可用 |
| **汇总** | `docs/evidence/stage14/gates.json`（`allPassed=true`） |

- 基线保持：后端 127 基线测试（+11 新）→ 138；前端 33/145 基线（+1 file/+4 markdown XSS 测试）→ 34/149；集成 6；E2E 7。Stage 13 的 CI/部署/可观测资产未被破坏。
- 阶段内修复的问题（真实）：① `mobile` 列宽 32 放不下 AES-GCM 密文（59 字符）→ V14 扩 VARCHAR(255)；② H2 test-schema 缺 `system:tenant:delete` 权限 → 仅测试库 seed 补 ID 998（真实库 5005 已在 V4）；③ H2 `information_schema` 的 schema/列名大小写导致租户清理发现 0 表 → 用 `SCHEMA()` + `LOWER(table_schema/column_name/table_name)` 并在返回 key 统一小写；④ `/system/users`、`/crm/customers` 列表响应形状测试断言修正；⑤ Element Plus 按需引入首次 Vite dev 依赖优化会触发 reload → 预热后 UI smoke 通过，CI Playwright `retries=1`；⑥ k6 `exec` 需 `k6/execution` import，setup 登录不能复用池中第 0 个一次性验证码（修正后 baseline 0 失败）；⑦ 压测时 `mvn verify` 重打包正在使用的 jar → `ClassNotFoundException`（重启即可，运维注意）；⑧ after 跑在共享宿主机高 load 下 → 只把 warm 数据作为对照并如实说明噪声（见 performance 文档）。

## F. 已知边界

- 压测/慢日志样本为本地单机真实 MySQL（26.7.0）+ 单 backend，不是生产容量结论；k6 负载（1–3 VUs 每场景）用于回归基线而非容量极限；当前结果全部达标。
- before/after 墙钟延迟受共享宿主噪声影响（load 9–20，无关系统进程）；不能据此宣称全面提速；确定性的预算收益是 SQL 执行计划、缓存单飞/命中、bundle 大小、Lighthouse/INP。
- 未在真实 CI（GitHub）重跑 Stage 14（同 Stage 13：首推后确认）；Trivy 镜像扫描仅在 CI；`dependabot.yml` 需仓库启用后生效。
- 安全残留见 C/D 各节（CRM 手机号明文、无魔数嗅探、无身份证字段、回调日志未加密、密钥轮换未做、导出动作未审计、L1 跨实例失效以短 TTL 兜底、全局 API 限流未做）。
- 本阶段只做 V14 三个索引 + 归档表 + mobile 列宽；`@DataScope` 未变；无新权限（复用 `system:tenant:delete`）。
- 验收数据：V14 已应用到本地真实 MySQL；本地 DB 新增 `sys_tenant_archive` 及测试数据（`s14_*` 用户/角色/客户/数据集/`sys_tenant_archive` 测试行已由测试清理；E2E 写入 `E14*` 数据留存）；Redis 仅新增字典缓存键（`cache:dict:options:*`）、限流计数键（`rl:*`，60s TTL 自然过期）。
