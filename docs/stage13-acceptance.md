# Stage 13 验收报告 · 工程化与上线

> 阶段：Stage 13 ｜ 日期：2026-12-25（Asia/Shanghai）｜ 分支：`stage-13`（从干净 `main` `9bcbf2c` 切出）
> 约束确认：**V1–V13 冻结、本阶段无新 DDL**；未引 Spring Cloud / XXL-JOB；`@DataScope` 未扩散；生产必须注入 `BILLING_CALLBACK_SECRET`（`docker-compose.prod.yml` 用 `${VAR:?}` 强制 + 文档）；计费 `POST /billing/jobs/ensure` 已写入上线清单与部署文档。
> 设计/操作文档：[`stage13-cicd-observability.md`](./stage13-cicd-observability.md)；上线/回滚清单：[`stage13-release-checklist.md`](./stage13-release-checklist.md)。
> 全部证据：`docs/evidence/stage13/`（`gates.json` 为汇总，`allPassed=true`，16 项门禁）。

## 结论

**PASS（A–G 全部达标；关键门禁与真实环境验证全绿）。** 无新增 DDL；既有 124 后端单测 / 28 前端文件 109 测试基线全部保留且通过；最终为 **后端 127 tests（+3 observability unit）、前端 33 files / 145 tests（+36 单测）、集成 6/6、E2E 7/7**。

## A. 覆盖率与测试

| 项 | 结果 | 证据 |
| --- | --- | --- |
| 后端 JaCoCo（`jacoco-maven-plugin 0.8.13`） | `mvn -B -ntp verify` → **Tests run: 127, Failures: 0, Errors: 0, Skipped: 0**, BUILD SUCCESS；`spotless:check` 绑定 validate 通过 | `docs/evidence/stage13/backend-coverage.json`、`gates.json` |
| 核心模块行覆盖 ≥70% | **common 89.0% / iam 90.0% / workflow 90.8% / form 80.8% / crm 88.4% / billing 85.0%** — 全部 PASS；`permission` 为空壳模块（仅 `package-info.java`，无生产类）→ N/A；全后端聚合行覆盖 84.5% | `backend-coverage.json`（`scripts/check-backend-coverage.mjs` 生成，`allPassed=true`） |
| 前端 Vitest coverage | `pnpm test:coverage` → **33 files / 145 tests PASS**；核心口径 lines **79.76%**、statements **77.08%**、branches **66.87%**、functions **80.28%**（阈值 lines/statements 70、branches 55、functions 65 由 vitest 强制） | `frontend-coverage-summary.json` |
| 前端新增测试 | 5 个新 spec（+36 有断言测试）：apiModules 4、formSchema 14、utils 6、uiStores 8、webVitals 4 | `frontend/src/**/__tests__/` |
| 基线保持 | 后端既有 124 条（H2）全过；前端既有 28 files / 109 tests 全过；H2 测试与真实环境 E2E 脚本均保留 | `gates.json` baseline/final |

- 覆盖率口径（明确、可审计）：后端 = JaCoCo aggregate CSV 按 `com.enterprise.platform.<module>` 行覆盖聚合；前端 = `vitest.config.ts` 的 `coverage.include` 核心范围（api / stores / router / directives / components / utils；页面级视图由 E2E 覆盖，不计入覆盖率，**没有为凑数写无断言测试**）。
- 新增后端单测 `Stage13ObservabilityUnitTests`（3）：TraceIdFilter 的 X-Trace-Id / W3C traceparent / 非法输入生成；慢 SQL interceptor 计数（可控慢调用 vs 高阈值不计数）；`PlatformMetrics` 4 个 gauge（含查询异常回落 0）。
- 命令：`cd backend && mvn -B -ntp spotless:check verify`；`node scripts/check-backend-coverage.mjs`；`pnpm --filter @enterprise-platform/frontend test:coverage`。

## B. 集成测试（Testcontainers / 真实基础设施）

- `backend/admin-api/src/test/java/com/enterprise/platform/admin/Stage13TestcontainersIT.java`：`@SpringBootTest` + MockMvc + `@ActiveProfiles("it")`，**MySQL 8.4（Flyway V1..V13 全量迁移）+ Redis 7** 容器；MinIO 用 `platform.file.storage=memory`（发票 PDF 存储不依赖对象存储）。
- 实测：**6 tests / 0 failures / 0 errors**（`integration-summary.json`；`mvn -Pit ... failsafe:integration-test ... Stage13TestcontainersIT`，`BUILD SUCCESS`）。覆盖：
  1. Flyway 迁移：13 条 applied、`sys_permission=178`、关键表与 `uk_billing_bill_period` 唯一索引存在、MySQL 8.4、Redis PING；
  2. 认证：Redis 验证码 → 登录 → `/auth/me`（含 `billing:bill:list` 权限）→ 错误验证码 400 → refresh 轮换 → 新 token 可用；
  3. 多租户 + 数据权限：跨租户 404/列表不可见；DEPT 范围仅见本部门客户；越权更新 404 且数据不变；
  4. 工作流 + 表单：表单/流程发布 → `days=0` 被表单校验 400 拦截（不建实例）→ 发起 → 待办 → 审批 `APPROVED`；`businessKey` 重复发起 400；
  5. 计费幂等：用量同 dedupeKey 二次 `duplicate=true` 且仅 1 行 → 账单 12.5000 同 id → 发票 apply/issue/PDF `%PDF-1.4` 签名下载 → 支付 idempotencyKey 去重 → 签名回调 PAID → 同 callbackId 重放 `duplicate=true`/`duplicate_count=1`/ledger 仅 1 条 → 伪造签名 403 且 `INVALID/REJECTED` 日志、金额不变；
  6. traceId：`X-Trace-Id` → 响应头 & `Result.traceId` → `sys_audit_log.trace_id`。
- **Docker 不可用替代**：`@EnabledIf("servicesAvailable")` 在无法启动容器时整类跳过（不失败）；可用 `IT_MYSQL_URL` / `IT_MYSQL_USER` / `IT_MYSQL_PASSWORD` / `IT_REDIS_HOST` / `IT_REDIS_PORT` / `IT_REDIS_PASSWORD` 指向外部/本地服务（同一套测试逻辑）。**CI 的 `integration` job 使用 GitHub Actions service containers（mysql:8.4 + redis:7）** 并设置 `IT_*`。
- 不破坏既有运行方式：failsafe 只在 Maven `-Pit` profile 启用；默认 `mvn test` 仍只跑 127 条 H2 单测，不触碰 Docker。

## C. E2E（Playwright，`e2e/`）

- 7 条主流程 spec，最终真实栈运行 **7/7 PASS（RID `E13FN2`，15.5s，0 失败）**：`e2e-summary.json`、`e2e-results.json`、`e2e-final.log`、`ui-main-pages.png`。
- 覆盖：登录/权限（UI 真实验证码登录 + 无权限 403）；租户隔离（第二租户 fixture、跨租户 404、tenantCode 登录、无角色 403、未知租户 400）；审批流 + 表单（发布→校验拦截→发起→审批→幂等）；CRM（客户创建/列表）；报表（参数化数据集 test-run、非法 SQL 400、看板创建/预览/发布/available/view）；计费全链路（**套餐→订阅→用量→账单→发票→支付回调→退款**，含幂等与伪造签名 403）。
- UI smoke：登录后 9 个关键页面（CRM/流程/表单/报表×2/计费×4）全部加载，0 pageerror / 0 5xx。
- npm script：根 `pnpm e2e`（Playwright），`pnpm e2e:ui`；e2e workspace 的 `test`/`report`。E2E **不启动也不 mock 依赖**，必须已有真实栈（MySQL 8.4 + Redis 7 + MinIO + 后端 8080 + Vite 5173），环境变量与启动步骤见 `docs/stage13-cicd-observability.md` §4 与 `e2e/README.md`。
- 自包含：`billing.spec.ts` 会先取消租户遗留的 ACTIVE/PENDING 订阅（租户同一时间只允许一个）；RID 标签唯一，不依赖历史数据。
- 说明：一轮在并发 `mvn verify` 高负载下 `auth.spec.ts` UI 用例出现登录后整页刷新 → 会话过期超时（“登录已过期”）；负载消失后重跑 7/7。按环境偶发记录（非产品缺陷，CI E2E job 为单独空载 job）；`auth.spec.ts` 已从 h1 文案断言改为页面 testid 内容断言。

## D. CI / CD

| 交付 | 文件 | 本地验证 |
| --- | --- | --- |
| GitHub Actions CI（lint→单测→集成→镜像→Trivy→E2E 按需） | `.github/workflows/ci.yml`（删除旧 backend.yml/frontend.yml 重复流水线） | YAML 语法通过；job 步骤与本地门禁命令一致；**未在真实 GitHub 远端执行**（本地无法触发，首推后需确认首轮 CI 全绿） |
| 后端多阶段镜像 | `backend/Dockerfile` + `backend/.dockerignore` | `docker build` 成功：`enterprise-platform-backend:local` 613MB；Builder `maven:3.9-eclipse-temurin-21` → Runtime `eclipse-temurin:21-jre-noble`，非 root uid 10001，健康检查 readiness |
| 前端静态 Nginx 镜像 | `frontend/Dockerfile` + 根 `.dockerignore` | `docker build` 成功：`enterprise-platform-frontend:local` 80.4MB；`node:24-alpine` + pnpm build → `nginx:1.27-alpine`；`docker run --entrypoint nginx ... -t` 配置语法 OK |
| 生产 compose 模板 | `docker-compose.prod.yml` | `docker compose -f docker-compose.prod.yml config -q` 通过（base / +tls override / `--profile monitoring` 三种均 exit 0，使用占位必填密钥） |
| 必填密钥注入 | compose `${VAR:?}`：`MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD`、`REDIS_PASSWORD`、`MINIO_ROOT_PASSWORD`、`JWT_SECRET`、`OPEN_MASTER_KEY`、`BILLING_CALLBACK_SECRET` | 缺失即渲染失败（已实测报错）→ 不会回退应用默认；`.env.example` 已补全 Stage 13 变量；`.env`/证书/token 不入库（gitignore） |
| 健康检查 + 卷 | compose：mysql/redis/minio healthcheck、backend readiness、nginx `/`；卷 mysql_data/redis_data/minio_data/prometheus_data/grafana_data | 配置渲染通过 |
| 可选监控 profile | prometheus v3.1.0 + grafana 11.4.0，provisioning 挂载 | compose 渲染通过；promtool 单测通过 |
| TLS override | `docker-compose.tls.yml` + `deploy/nginx/https.conf.template` + 自签说明 | 用自签证书 + 内置前端镜像实测：HTTPS 200、HTTP 80→443 301、TLS 下安全头与 SPA 回退 200（`nginx-tls-check.json`） |
| 可选 K8s | `deploy/k8s/`（backend/frontend Deployment、Service、ConfigMap、`secret.example.yaml`、Ingress、HPA、kustomization）+ README | YAML 语法通过；**未在真实集群 apply**；Helm 未提供（raw manifests 已写清） |

- 流水线依赖：`backend` → `integration`；`backend`+`frontend` → `docker`（镜像构建 → Trivy CRITICAL 门禁 → HIGH/CRITICAL 报告 → main 推 GHCR sha/latest）；`e2e` 仅 `workflow_dispatch` 且 `run_e2e=true`（service containers mysql/redis + `FILE_STORAGE=memory`）。
- 安全扫描：Trivy `vuln,secret` fs + 两镜像（CRITICAL 失败，HIGH/CRITICAL 报告 artifact）；**本地未装 trivy CLI，未在本地执行**（由 CI 执行）。
- 约束：无 Spring Cloud / XXL-JOB；不新增 DDL（Flyway 仍 13）；未改 `@DataScope`。

## E. 可观测性

| 要求 | 实现与实测 |
| --- | --- |
| Actuator + Micrometer + Prometheus，暴露 `/actuator/prometheus` | `micrometer-registry-prometheus`；`management.endpoints.web.exposure.include=health,info,prometheus`；`SecurityConfig` 放行 health/info/prometheus（其余未暴露）；Nginx 边缘 `/actuator/**` 404。实测 8080 `/actuator/prometheus` 返回 615+ 指标行（`http_server_requests_seconds_*`、`hikaricp_*`、`jvm_*`、`logback_events_total`、custom `platform_*`） |
| 指标覆盖 / 告警基础 | 自定义 gauge：`platform_jobs_enabled`、`platform_jobs_backlog`、`platform_jobs_failures_recent`、`platform_billing_callback_failures`；自定义 counter：`platform_db_slow_queries_total`（MyBatis `Executor` 插件，阈值 `SLOW_SQL_THRESHOLD_MS` 默认 500ms，超阈值 WARN + traceId） |
| traceId 贯穿（网关/Nginx→后端→DB/Redis） | Nginx `map` 接受安全 `X-Trace-Id` 或 `$request_id` 并 `add_header`/`proxy_set_header`；`TraceIdFilter` 接受 `X-Trace-Id` 或 W3C `traceparent` → MDC → response header + `Result.traceId` + `@AuditLog` 落 `sys_audit_log.trace_id` → 日志 pattern/ECS JSON 顶层 `traceId`；同线程 JDBC/Redis 调用日志继承 MDC，慢 SQL WARN 显式带 traceId。实测 `observability.json` **11/11** + `slow-sql-probe.json`：经 Nginx 的请求头 `S13TRACE0003` = 响应头 = `Result.traceId` = `sys_audit_log.trace_id` 命中；`S13TRACE0005` 控锁 5s → `BillingPlanMapper.updateById` 4.2s → `platform_db_slow_queries_total=1` + `WARN slow sql detected ... traceId=S13TRACE0005` |
| 结构化 JSON 日志 | `application-prod.yml`：`logging.structured.format.console=${LOG_FORMAT:ecs}`（无新依赖）；`TraceIdFilter: DEBUG` 使每请求在 prod 产生一行 ECS 访问日志；实测 prod profile（8081）→ `{"@timestamp","log":{"level":"DEBUG","logger":"...TraceIdFilter"},"message":"request completed traceId=S13PRODTRACE01 ...","traceId":"S13PRODTRACE01","ecs":{...}}`；同时验证 `application-prod.yml` 的 datasource/flyway/redis 配置启动成功、readiness/liveness 200、prometheus 200、`/v3/api-docs` 404（`prod-profile.json` 5/5） |
| Grafana 看板 + provisioning | `deploy/monitoring/grafana/dashboards/enterprise-platform.json`（15 panel：RPS、5xx 错误率、P95/P99、JVM heap、Hikari、调度启用/积压、调度失败、回调失败、慢 SQL、up、状态码分布、uptime、ERROR 日志率、连接获取 P99）；datasource/dashboards provisioning。**未在真实 Grafana 实例渲染验证**（JSON 已 provision；由 compose monitoring profile 加载） |
| 告警规则（错误率、P99、DB 慢查询、队列/任务积压） | `deploy/monitoring/alerts.yml` 10 条（BackendDown、BackendHighErrorRate、Http5xxResponses、BackendP99LatencyHigh、SlowSqlQueriesDetected、DbConnectionPoolSaturated、ScheduledJobBacklog、ScheduledJobFailedRecently、BillingCallbackFailures、BillingCallbackNoTraffic）。**告警触发实测**：`alert-tests.yml` + promtool → **SUCCESS**（6 条核心告警按预期 firing、labels/annotations 精确匹配；`alerts-promtool.log`） |
| 前端 Sentry（DSN env，未配置禁用） | `@sentry/vue@11.29.0`；`src/utils/monitoring.ts` `initMonitoring(app)`：`VITE_SENTRY_DSN` 为空直接 return false（不 init）；`main.ts` 接入；`sendDefaultPii` 已移除（SDK 11 类型无此选项）；单测断言无 DSN 时禁用 |
| Web Vitals 上报 | 自研 `src/utils/webVitals.ts`（LCP/CLS/INP/TTFB，阈值评级，`pagehide`/`visibilitychange` flush 一次）；上报到 `window` `ep:web-vital` 事件、`navigator.sendBeacon(VITE_WEB_VITALS_ENDPOINT)`（如配置）、Sentry `captureMessage('web-vital:LCP', tags/extra)`；4 条单测（阈值、聚合、PerformanceObserver fake、禁用） |
| Source Map 上传说明 | `vite.config.ts`：仅 `VITE_SENTRY_DSN` 设置时 `build.sourcemap: 'hidden'`；`docs/stage13-cicd-observability.md` §6.5 给出 `sentry-cli sourcemaps upload --org --project --auth-token ... frontend/dist` 与 CI secrets（`SENTRY_AUTH_TOKEN`/`SENTRY_ORG`/`SENTRY_PROJECT`）；未配置时不产出 map（构建产物默认不含 map） |

## F. Nginx 与上线清单

- `deploy/nginx/nginx.conf` + `snippets/` + `conf.d/enterprise-http.conf` + `https.conf.template` + `certs/README.md`。实测（构建出的前端 Nginx 镜像 + 本机后端）：
  - `/` 200 + 安全头（X-Content-Type-Options、X-Frame-Options、Referrer-Policy、Permissions-Policy、CSP）；
  - SPA 回退 `/billing/plan` 200；`/api/auth/captcha` 经反代 200（去 `/api` 前缀）；
  - `/assets/index-*.js`：`Cache-Control: public, max-age=31536000, immutable` + `Content-Encoding: gzip`；
  - `/actuator/prometheus` 边缘 404（仅内网抓取，Prometheus 直连 `backend:8080/actuator/prometheus`）；
  - JSON access log：`trace_id`/`request_id`/`upstream_response_time`，与后端 traceId 同值（`observability.json`）；
  - TLS：自签证书下 HTTPS 200 + 安全头、80→443 301、HTTPS SPA 回退 200（`nginx-tls-check.json`）；证书路径 `/etc/nginx/certs/{fullchain,privkey}.pem` 为占位，`*.pem`/`*.key` gitignore。
- 上线清单 `docs/stage13-release-checklist.md`：发布前门禁、密钥注入、**Flyway 校验/备份**（mysqldump 命令、`flyway_schema_history` 查询、校验和）、**`POST /billing/jobs/ensure` 步骤**（管理员调用 + 期望两条 job + 默认 cron + 生产必须 `BILLING_CALLBACK_SECRET`）、健康检查、灰度/Feature Flag（`JOB_SCHEDULER_ENABLED`/`SEARCH_ES_ENABLED`/`REPORT_CACHE_ENABLED`/`TEST_ENDPOINTS_ENABLED`、滚动/upstream 权重）、**回滚方案**（镜像回滚优先；Flyway 不回滚；DB 恢复备份）、发布后 24h 观察。
- **备份恢复 / 回滚演练：PASS 7/7**（`rollback-drill.json`/`.md`）：真实 MySQL 全库 `mysqldump`（1.5MB，66 表）→ API 写入模拟“坏发布”（+1 套餐和审计行）→ 恢复 → 行数回到基线、演练套餐消失、Flyway 仍 13 条/最新 13/无失败、健康 200 + `/auth/captcha` 200；恢复耗时 0.98s。限制：本机 app 账号无 `RELOAD/FLUSH_TABLES/SUPER`，采用 `--skip-lock-tables --no-tablespaces --set-gtid-purged=OFF` + 恢复前过滤 binlog/GTID 语句；生产请用 DBA 账号 `--single-transaction`（已写入清单）。

## G. 测试与门禁汇总

| 门禁 | 结果 |
| --- | --- |
| `mvn -B -ntp spotless:check verify` | PASS：127 tests / 0 failures / 0 errors / 0 skipped；spotless 通过；JaCoCo aggregate 生成 |
| 后端覆盖率门禁（核心 ≥70% 行） | PASS（6 个有代码的核心模块全部 ≥80.8%） |
| `pnpm --filter frontend lint` | PASS（exit 0） |
| `pnpm --filter frontend format:check` | PASS（exit 0） |
| `pnpm --filter frontend test:coverage` | PASS：33 files / 145 tests；lines 79.76% ≥70 |
| `pnpm --filter frontend build` | PASS（vue-tsc -b && vite build） |
| 集成 | PASS 6/6（真实 MySQL 8.4 + Redis 7） |
| E2E | PASS 7/7（RID E13FN2） |
| promtool 告警单测 | PASS（6 条告警 firing） |
| 镜像构建 | PASS：backend 613MB / frontend 80.4MB |
| compose（base / TLS / monitoring） | PASS（3 种渲染 exit 0） |
| Nginx 运行时检查 | PASS 11/11（`observability.json`） |
| Nginx TLS 模板 | PASS 4/4 |
| prod profile 探针 | PASS 5/5 |
| 备份/恢复演练 | PASS 7/7 |
| **汇总** | `docs/evidence/stage13/gates.json`：16 项，`allPassed=true` |

## 本阶段发现并修复的真实问题

1. **`application-prod.yml` 缺 datasource / Redis / Flyway 配置** → prod profile 无法启动。已补 `DB_*`/`REDIS_*` 环境变量配置（并在本地 prod profile 实测启动 + readiness + prometheus + JSON 日志）。生产 compose 之前其实不可用，这是 Stage 13 部署验收的真实修复。
2. **健康探针全局开启破坏既有 H2 契约**：`AdminApiApplicationTests.healthEndpointIsUp` 断言 `/actuator/health` 无 `groups`；将 `probes.enabled` 仅放 `application-prod.yml`（默认 false），既有 124 条测试不改即恢复全绿。
3. **Nginx `map` 正则含 `{8,64}` 未加引号** → `nginx: [emerg] unexpected "{"`；改为带引号正则；同时去掉 `/assets/` 的 `expires 1y` 与 `add_header Cache-Control` 重复缓存头（只保留一条 immutable）。
4. **前端新测试导致 `vue-tsc -b` 失败**（`AuditLogQuery` 无 `keyword`、`FormOption` 无 `children`、`@sentry/vue` v11 `sendDefaultPii` 不存在）→ 修正测试类型（cascaderOptions 断言转换/查询字段）并移除未支持选项。修复后 `pnpm build` 通过（Docker 构建也通过）。
5. **生产访问日志中 trace 缺失**：`TraceIdFilter` 的“request completed”原为 DEBUG，prod INFO 下不输出；在 `application-prod.yml` 将 `com.enterprise.platform.common.web.TraceIdFilter` 设为 DEBUG（仅该 logger）→ ECS JSON 每请求带 `traceId`（实测）。
6. **回滚演练中的权限边界**：本机 app DB 账号无 `RELOAD/FLUSH_TABLES/SUPER` → 调整备份/恢复命令规避（见 §F），并将生产 DBA 账号要求写入清单；非产品缺陷。
7. 另：JaCoCo 首次解析因 Maven Central 瞬时 TLS 握手失败 → 重试依赖解析后成功（环境偶发，非代码问题）。

## 已知边界 / 未验证项（如实记录）

- **GitHub Actions 未在真实 GitHub 远端运行**（本地无仓库远端可触发）：`ci.yml` 通过 YAML 语法校验且各 job 的步骤与本地实测门禁一致；首次 push 后需确认首轮 run（Trivy 门禁阈值 CRITICAL；HIGH 为报告）。
- **Trivy 扫描本地未执行**（无 trivy CLI）；配置在 CI。
- **Grafana 看板未在真实 Grafana 渲染**（provisioning JSON + datasource 配置已提供；promtool 验证的是告警规则，非 Grafana 渲染）。
- **K8s manifests 未在真实集群 apply**；Helm chart 未提供（可选，raw manifests + README 已说明）。
- 未引入 OpenTelemetry SDK/Collector（按“至少 traceId 贯穿”实现）；Nginx 已支持 `traceparent` 传递，后端 `TraceIdFilter` 能解析其 trace-id。
- E2E UI 登录用例在并发高负载 Maven 测试期间曾一次超时（空载重跑 7/7）；UI 用例 `ui-smoke` 已稳定通过。
- 覆盖率口径不含页面级视图（views 由 E2E 覆盖）；`module-permission` 仍为空壳（N/A）。
- 本地验收对 Stage 12 数据的影响（仅数据，未改 schema）：E2E 会取消租户 1 遗留的 ACTIVE/PENDING 订阅并新建 E2E 套餐/订阅/用量/账单/发票/支付记录、客户/数据集/看板、E2E 角色/用户；MySQL 已从演练备份回滚到演练基线（含 E2E 数据）；真实测试用户 `e13_*`、`E13*` 等仅本地库。
- 本次验收结束清理：后端 8080 与 Vite 5173 已停；本地 nginx 验证容器 `s13-nginx` 已删除；Redis 验证码/测试键清理；8081 prod 实例已停；未提交 `.env` / 证书 / 备份 dump（备份仅在 `/tmp`，`*.pem`/`*.key` gitignore）。
