# Stage 14 · 性能专项（压测 / 慢 SQL / 缓存 / 线程连接 / 前端）

> 阶段：Stage 14 ｜ 日期：2026-12-25（Asia/Shanghai）｜ 分支：`stage-14`
> 约束：V1–V13 冻结，新增 DDL/索引仅写 `V14__perf_indexes.sql`；不引 Spring Cloud / XXL-JOB；`@DataScope` 未扩散；未为性能削弱 BCrypt 或绕过权限。
> 证据目录：`docs/evidence/stage14/`；验收：[`stage14-acceptance.md`](./stage14-acceptance.md)；安全：[`stage14-security.md`](./stage14-security.md)。

## 1. 压测（k6）

- 工具：`grafana/k6:0.57.0`（Docker）；脚本 `perf/k6/core-flow.js`、`perf/prepare-captchas.py`（向 Redis 预置一次性验证码对，**不改后端 captcha 逻辑**）、`perf/run-k6.sh`。
- 场景（20s 并行，真实后端 8080 + 本地 MySQL + Redis + MinIO）：

  | scenario | VUs | 请求 |
  | --- | --- | --- |
  | `login` | 1 | `POST /auth/login`（真实 BCrypt 校验 + 一次性验证码；池 1500–2500 个） |
  | `me` | 3 | `GET /auth/me`（用户 + 权限 + 菜单树） |
  | `customers` | 3 | `GET /crm/customers?page=1&size=20`（@DataScope + 安全排序） |
  | `workflow_todo` | 2 | `GET /workflow/tasks/todo?page=1&size=20`（wf_task JOIN wf_instance） |
  | `report_query` | 2 | `POST /report/datasets/{id}/test-run`（真实 SQL：租户谓词注入 + 参数绑定 + 200 行） |
  | `bills` | 2 | `GET /billing/bills?page=1&size=20`（含账单 items N+1 查询） |

- 目标基线：读接口 **P95 < 300ms**；错误率 **< 0.5%**；登录因 BCrypt cost 10 单列 **P95 < 800ms**（**不降 BCrypt cost 换性能**）。k6 thresholds 在脚本内强制（`http_req_failed rate<0.005`、各 scenario `p(95)<300`、login `p(95)<800`）。
- 结果（`perf-summary.json`；`perf-before.json` / `perf-after.json`）：

  | 指标 | before | after（warm, `after2`） | 目标 |
  | --- | --- | --- | --- |
  | 总请求数 / 失败率 | 13 830 / **0%** | ~13 700 / **0%** | < 0.5% |
  | 总体 P95 | 28.6ms | 41.6ms（warm） | < 300ms |
  | login P95 | 127.9ms | 153.4ms | < 800ms |
  | auth/me P95 | 18.6ms | **15.0ms** | < 300ms |
  | customers P95 | 21.3ms | 32.2ms | < 300ms |
  | workflow todo P95 | 31.1ms | 43.2ms | < 300ms |
  | report query P95 | 19.1ms | 28.9ms | < 300ms |
  | bills P95 | 36.2ms | 56.5ms | < 300ms |

- **结论**：优化前后所有门槛均 PASS（0 错误、全部 P95 远低于 300ms/800ms）。**如实说明**：after 轮测量时宿主机 load average 9–20，且有与本项目无关的系统进程（`ANECompilerService`、`BackgroundShortcutRunner`、Shortcuts 等）持续占 CPU，导致 after 的墙钟 P95 偏高；这属于共享环境噪声，不能据此声称所有接口墙钟变快（warm 后 `auth/me` 仍有 18.6→15.0ms 改善）。确定性收益以 SQL 执行计划、缓存层单测和前端 bundle 指标为准（见下）。k6 压测环境把每 IP 登录限时放宽为 `RATE_LIMIT_LOGIN_PER_MINUTE=2000` / captcha 5000 以容纳固定 1 VU 的高频登录场景；**生产/开发默认限流仍为 60/120 每分钟**（限流专项测试见安全文档）。
- 复现：`bash perf/run-k6.sh before 1500`（需真实栈 + k6 docker 镜像）。

## 2. 慢 SQL 分析（慢日志 → EXPLAIN → V14 索引 → 对比）

- 开启 MySQL 慢查询日志：本机 `my.cnf` 增加 `slow_query_log=1, slow_query_log_file=…/slow.log, long_query_time=0.05`，`brew services restart mysql`；`SHOW VARIABLES` 验证 `slow_query_log=ON`（应用账号无 SUPER，无法 `SET GLOBAL`，故改配置重启）。日志解析脚本产出 TOP SQL（`docs/evidence/stage14/slow-sql-before.json`：`slowLog` 分组为 sql/次数/sum/avg/max/rowsExamined）。
- TOP 慢 SQL（优化前 48 条，按总耗时）：

  | 分组 | 次数 | sum | avg | max | rows examined | 处理 |
  | --- | --- | --- | --- | --- | --- | --- |
  | `/auth/me` 菜单树查询（sys_menu JOIN sys_role_menu/sys_user_role/sys_role，DISTINCT + ORDER BY） | 12 | 1345ms | 112ms | 245ms | 5928 | **MenuService 本地短 TTL 缓存**（20s，key 含权限码 hash）；V14 加 `idx_menu_tenant_status_sort` 辅助 |
  | 登录/鉴权 `sys_user` 按 id | 8 | 593ms | 74ms | 95ms | 1–8 | PK 已命中；cold/锁竞争噪声，无需改 |
  | `billing_bill_item` by bill | 3+ | 379ms | 126ms | 236ms | <10 | 已走 `idx_billing_bill_item_bill`（tenant_id,bill_id）；无需改 |
  | `wf_task todo`（JOIN wf_instance，ORDER BY created_at DESC,id DESC） | 2+ | 296ms | 148ms | 243ms | ≤20 | 已走 `idx_wf_task_assignee` 但 `Sort row IDs`；V14 加覆盖排序索引 **filesort 消除** |
  | `billing_bill` 列表（ORDER BY id DESC） | — | 126ms | 126ms | — | ≤16 | 已走 `uk_billing_bill_no(tenant_id)` 但需 Sort；V14 加 `(tenant_id,deleted,id)` **filesort 消除** |
  | 角色码查询 sys_role JOIN sys_user_role | 3 | 256ms | 85ms | 100ms | 9 | 索引已命中（uk_user_role / PK） |

- EXPLAIN（`EXPLAIN FORMAT=JSON`，MySQL 26.7 新 `query_plan` 树；完整见 `slow-sql-before.json` / `slow-sql-after.json`）：

  | 查询 | before | after |
  | --- | --- | --- |
  | `billing_bill` 列表 | `Sort: billing_bill.id DESC`（filesort）+ `uk_billing_bill_no` | **无 sort**；`PRIMARY` 反向 index scan 命中 |
  | `wf_task` todo 列表 | `Sort row IDs: t.created_at DESC, t.id DESC` + `idx_wf_task_assignee` | **无 sort**；`idx_wf_task_tenant_assignee_status_created` |
  | `/auth/me` 菜单树 | Temporary table with deduplication + Sort；索引均命中 | 同计划（索引未被优化器选用于 join），**改为缓存消除高频重复查询** |

  > 说明：`wf_task` 优化器估算总 cost 1.9→18.1（数据量仅 5 行时的统计噪声），但消除了 filesort；规模上该索引按 `tenant_id,assignee_id,status` 前缀定位再按 `created_at,id` 有序，收益随行数增长。`billing_bill` 在列表/计数路径上消除了排序。数据量小，绝对耗时提升有限；结论基于执行计划结构而非虚构的毫秒数。
- V14 迁移 `backend/admin-api/src/main/resources/db/migration/V14__perf_indexes.sql`（**新增索引 + 租户归档表 + mobile 列扩宽，不修改 V1–V13 文件语义**）：

  ```sql
  ALTER TABLE sys_user MODIFY COLUMN mobile VARCHAR(255) NULL;        -- 加密后的密文比明文长
  ALTER TABLE billing_bill ADD INDEX idx_billing_bill_tenant_deleted_id (tenant_id, deleted, id);
  ALTER TABLE wf_task ADD INDEX idx_wf_task_tenant_assignee_status_created (tenant_id, assignee_id, status, deleted, created_at, id);
  ALTER TABLE sys_menu ADD INDEX idx_menu_tenant_status_sort (tenant_id, deleted, status, sort_no, id);
  CREATE TABLE sys_tenant_archive (...);                               -- 数据保护，见安全文档
  ```
  真实 MySQL Flyway **V14 success=1**（`SELECT version,success FROM flyway_schema_history` → 14/1）；索引数检查：`wf_task=6`（≤6 上限）、`billing_bill=5`、`sys_menu=5`、`sys_tenant_archive=3`；`sys_permission` 仍 178（未新增权限）。
- 生产慢日志配置建议：`long_query_time=0.2`（或 0.1），`log_queries_not_using_indexes=0`，接 `logrotate`/云数据库慢日志；本次 0.05s 仅本地取样。
- 运维慢 SQL 计数：`platform_db_slow_queries_total`（Stage 13 的 MyBatis interceptor，阈值 `SLOW_SQL_THRESHOLD_MS=500`）+ 告警 `SlowSqlQueriesDetected` 已就绪。

## 3. 缓存（Caffeine L1 + Redis L2）

| 热点数据 | 位置 | L1（Caffeine） | L2（Redis） | 失效/一致性 |
| --- | --- | --- | --- | --- |
| 用户权限码 | `PermissionService` | max 10k，TTL `min(30s, permission-cache-seconds)` | 原 `AuthStore` 缓存（TTL `permission-cache-seconds`，默认 300s） | 角色/用户写操作 `evictUserPermissionsAfterCommit` → 事务提交后同时清 L1 + Redis；L1 短 TTL 兜底跨实例≤30s |
| 用户菜单树 | `MenuService` | max 10k，TTL **20s** | —（key 含权限 hash，权限变更自动换 key） | 菜单/角色菜单变更最迟 20s 生效；`/auth/me` 从每次 3–4 查询 → 命中 0 查询 |
| 字典选项 `/system/dictdata/options` | `DictOptionCache` | max 2k，TTL **60s**（空列表同样缓存=负缓存） | `cache:dict:options:{tenant}:{type}`，TTL **300–360s 随机抖动**（dev/prod 启用；H2 测试关闭） | 写路径（create/update/delete 数据、deleteType）**先 DB 后 evict L1+L2**；updateData 同时清旧/新 type |
| 报表结果 | `RedisReportCache` | max 5k，per-entry TTL `min(ttl, 15s)` | 原 Redis（调用方 TTL 1..3600s） | 报表缓存只按 TTL 失效（已有语义）；L1 上限 15s 保证跨节点陈旧有界；Redis 失败 → L1/DB 降级 |

- 防护模式（对应 B 节，均有单测 `Stage14CacheUnitTests`（3））：
  - **击穿**：`Caffeine.get(key, loader)` 对同一 key 的并发 miss 只执行一次 loader（单飞；unit test 8 线程并发 → loader 仅 1 次）；权限 L1 同样用 `get(key, loader)`。Redis 侧原 `OpenRateLimiter/BillingReplayStore` 等沿用 SETNX/INCR 原子语义。
  - **穿透**：字典 loader 返回空列表也写入 L1/L2（负缓存），空结果短 TTL；不存在 type 不存在的 `dictType` 直接返回 N→0 次 DB（options 只查成功字典，不引入 Bloom 过滤器的额外依赖，文档说明：负缓存 + 参数化查询足够此规模；高基恶意 key 可再加 Bloom）。
  - **雪崩**：Redis TTL 300–360s 抖动；L1 TTL 固定短；Redis 异常 catch → 回源 DB（fail-open），不阻断请求（`redisEnabled` 且 Redis 宕机时每请求回源，由短 TTL + 正常恢复）。
  - **一致性**：写路径「先更新 DB 再删除缓存」（`DictAdminService` 写后 `optionCache.evict`；权限走 after-commit evict；菜单靠权限 hash + 20s TTL）；报表只按 TTL。读路径未加互斥写缓存（避免写-读竞争造成旧值长时间驻留）。
- 配置：`platform.cache.dict-redis-enabled: true` 仅 `application-dev.yml` / `application-prod.yml`（`application-test.yml` 默认 false，H2 测试不依赖 Redis）。
- 性能影响：`auth/me`（菜单+权限缓存）warm P95 从 18.6→15.0ms；菜单 SQL 从每请求一次（慢日志 12 次/1345ms）降到 TTL 20s 一次。

## 4. 线程与连接

- **虚拟线程**：`spring.threads.virtual.enabled=${VIRTUAL_THREADS_ENABLED:true}`（JDK 21+；Spring Boot 4 完整支持 Tomcat 虚拟线程）。验证：E2E 7/7、H2 全套 137 单测、真实 HTTPS/限流/缓存路径均正常；`TenantContext`/MDC 为 ThreadLocal，虚拟线程逐请求独立线程下仍正确（traceId 实测延续）。
  - 实测对比：同一代码 `VIRTUAL_THREADS_ENABLED=false` 平台线程冷启动首次 run P95 70ms，虚拟线程 warm 41.6ms；由于宿主负载噪声（load 9–20），不据此下“虚拟线程更快”结论——按默认开启虚拟线程作为 JDK 21 推荐（阻塞 IO 场景：MySQL/Redis/MinIO 调用）；如需回退可设 `VIRTUAL_THREADS_ENABLED=false`。
- **Tomcat**：`server.tomcat.threads.max=200 / min-spare=20`、`max-connections=8192`、`accept-count=200`、`connection-timeout=20s`、`keep-alive-timeout=20s`；`server.shutdown=graceful` + `spring.lifecycle.timeout-per-shutdown-phase=20s`。
- **Hikari**：`maximum-pool-size=20`（原默认 10）、`minimum-idle=5`、`connection-timeout=3000ms`、`validation-timeout=2000ms`、`idle-timeout=600000ms`、`max-lifetime=1800000ms`、`leak-detection-threshold=20000ms`（可 env `HIKARI_*` 覆盖）。`hikaricp_connections_pending` 告警（Stage 13）监控连接池等待。
- **Redis/Lettuce**：`spring.data.redis.timeout=2000ms`、`connect-timeout=2000ms`；前端 axios 15s；报表 SQL timeout 1–60s（默认 15s）；导出 60s。
- 说明：`application.yml` 的 datasource.hikari 与 `spring.data.redis.timeout` 为全局；`application-dev.yml` 的 `spring.data.redis` host/password 覆盖不冲突。

## 5. 前端打包体积 / 首屏

- 现状（before）：入口 `index-*.js` **1,303KB**（Element Plus 全量 `app.use(ElementPlus)` + 全量 `dist/index.css` 376KB）→ 首屏 JS 过重。
- 优化（`frontend/vite.config.ts`、`src/main.ts`、`src/utils/monitoring.ts`）：
  1. **Element Plus 按需自动引入**：`unplugin-vue-components` + `ElementPlusResolver`（仅模板组件；`ElMessage/ElMessageBox` 原已是显式 import，ESM tree-shaken）；移除 `app.use(ElementPlus)` 与 `element-plus/dist/index.css`；仅保留 `theme-chalk/base.css` + `dark/css-vars.css`（locale 由 App.vue 现有 `<el-config-provider>` 提供）。devDependency 新增 `unplugin-vue-components@32.1.0`。
  2. **Sentry 懒加载**：`@sentry/vue` 从静态 import 改为 `VITE_SENTRY_DSN` 配置时 `import('@sentry/vue')` 动态加载；未配置 DSN 的用户不会下载 440KB 的 sentry esm chunk。
  3. `build.target: 'es2022'`；路由级懒加载原已具备（`import.meta.glob` + `defineAsyncComponent`），无图片/字体资产（仅 244B favicon），无额外预加载需求。
  4. 保留全量 registry 的 158 个 Element Plus 组件自动按需引入 → 实际用例在 E2E UI smoke 9 页验证（登录、CRM、流程、表单、报表×2、计费×4）。
- 结果（`bundle-summary.json`；`bundle-before.json` / `bundle-after.json`）：

  | 指标 | before | after | 变化 |
  | --- | --- | --- | --- |
  | 入口 JS | 1,303KB | **678KB** | **-48.0%** |
  | 入口 CSS | 376KB | **135KB** | **-64.0%** |
  | 全量 JS 文件合计 | 2,716KB | 2,887KB | +6%（新增 lazy `esm-*.js` Sentry chunk 443KB 仅在配置 DSN 后加载） |
  | >500KB chunk 数 | 2 | 2（index 678 + ReportChart 550） | 入口已 <700KB |

- **Lighthouse（desktop，生产构建经 `vite preview` + 真实后端代理）**：`lighthouse-summary.json` / `lighthouse-desktop.json`：**Performance 100**；FCP 493ms；**LCP 511ms**（good ≤2.5s）；**CLS 0**（good ≤0.1）；TBT 0ms；SI 493ms；TTI 513ms；总字节 248KiB。无 console error。
- **INP（Lighthouse 无 lab INP → Playwright event timing 实测）**：`web-vitals-lab.json`（`e2e/tools/measure-web-vitals.mjs`；生产构建 + vite preview + 真实 /api）：登录后点击 8 个侧边栏菜单 + 用户菜单 + 铃铛（34 个带 interactionId 的 event entries）：**INP(P98) 32ms**（good ≤200ms）、LCP 168ms、CLS 0、TTFB 7ms。评级全部 good。
- 说明：Lighthouse 在 `/login` 页（仅入口 chunk + 登录页异步 chunk）；登录后 INP 测量覆盖路由切换 8 次。
- 验证：`pnpm lint/format:check/build/test:coverage` 全 exit 0；`test:coverage` 34 files / **149 tests**（新增 `markdown.spec.ts` 4 条 XSS 用例），核心口径 lines **79.87%** / statements 77.22% / branches 66.8% / functions 80.46%（Stage 13 79.76%；因懒加载分支+新测试微调；仍 ≥ 阈值 70/70/55/65）；E2E 7/7 PASS（RID `E14E2E`）与 UI smoke 9 页无 pageerror/5xx。

## 6. 复现清单

```bash
# 压测（真实栈已启动；本机 Docker 可运行 k6）
bash perf/run-k6.sh before 1500
# 慢 SQL：先开慢日志（见 §2）；EXPLAIN 采样脚本逻辑见 /tmp/s14_explain.py（结果已固化在 evidence）
cd backend && mvn -B -ntp -Pit ... # 略；回归见 acceptance
# 前端 bundle
pnpm --filter @enterprise-platform/frontend build && node perf/bundle-stats.mjs frontend/dist perf/results/bundle-after.json
# Lighthouse（先 `vite preview --host 127.0.0.1 --port 4173`）
npx lighthouse@12.8.2 http://127.0.0.1:4173/login --preset=desktop --output=json --output-path=docs/evidence/stage14/lighthouse-desktop.json
# Web Vitals / INP
cd e2e && E2E_WEB_URL=http://127.0.0.1:4173 node tools/measure-web-vitals.mjs
```
