# Stage 13 · 工程化与上线（测试 / CI/CD / 可观测 / 部署）

> 阶段：Stage 13 ｜ 日期：2026-12-25 ｜ 约束：V1–V13 冻结（本阶段 **无新 DDL**）、不引 Spring Cloud / XXL-JOB、`@DataScope` 不扩散、生产必须注入 `BILLING_CALLBACK_SECRET`、计费环境需管理员调用 `POST /billing/jobs/ensure`。
>
> 验收证据见 [`docs/stage13-acceptance.md`](./stage13-acceptance.md) 与 `docs/evidence/stage13/`；上线清单见 [`docs/stage13-release-checklist.md`](./stage13-release-checklist.md)。

## 1. 总览

| 能力 | 落点 |
| --- | --- |
| 后端覆盖率 | 根 `backend/pom.xml` JaCoCo 0.8.13（`prepare-agent` + `report` + admin-api `report-aggregate`）；门禁脚本 `scripts/check-backend-coverage.mjs` |
| 前端覆盖率 | `frontend/vitest.config.ts` `@vitest/coverage-v8`；`pnpm test:coverage` 内建阈值 |
| Testcontainers 集成 | `backend/admin-api/src/test/java/.../Stage13TestcontainersIT.java` + `application-it.yml` + Maven `it` profile（failsafe） |
| Playwright E2E | `e2e/` workspace 包（`@playwright/test` 1.65），7 条主流程 spec |
| CI | `.github/workflows/ci.yml`（backend → frontend → integration → docker → Trivy；E2E 仅 workflow_dispatch 按需） |
| 镜像 | `backend/Dockerfile`（多阶段 Maven→JRE 21）、`frontend/Dockerfile`（pnpm build→Nginx 1.27） |
| 生产部署 | `docker-compose.prod.yml`、`docker-compose.tls.yml`、`deploy/nginx/`、`deploy/k8s/`（可选） |
| 可观测 | Actuator + Micrometer + Prometheus + 自定义 meter；`/actuator/prometheus`；ECS JSON 日志；traceId 贯穿；Grafana 看板 + 告警 + promtool 单测 |
| 前端监控 | `@sentry/vue`（DSN 未配置即禁用）、自研 Web Vitals 采集（LCP/CLS/INP/TTFB）、Source Map 上传说明 |

## 2. 覆盖率门禁

### 2.1 后端（JaCoCo）

- `backend/pom.xml` 引入 `org.jacoco:jacoco-maven-plugin:0.8.13`：`initialize` 挂 `prepare-agent`，`verify` 挂 `report`；`admin-api/pom.xml` 在 `verify` 挂 `report-aggregate`。聚合报告：`backend/admin-api/target/site/jacoco-aggregate/`（`index.html` / `jacoco.csv` / `jacoco.xml`）。
- 公式：核心模块行覆盖 = `LINE_COVERED / (LINE_COVERED + LINE_MISSED)`，按包前缀 `com.enterprise.platform.<module>` 聚合。
- 核心模块与门槛（行覆盖 ≥ **70%**，`scripts/check-backend-coverage.mjs` 强制；默认 CSV 路径 `/workspace/backend/admin-api/target/site/jacoco-aggregate/jacoco.csv`）：

  | 模块 | 覆盖（Stage 13 最终） | 状态 |
  | --- | --- | --- |
  | common | 89.0% | PASS |
  | iam | 90.0% | PASS |
  | permission | — | N/A（空壳模块，仅 `package-info.java`，无生产类） |
  | workflow | 90.8% | PASS |
  | form | 80.8% | PASS |
  | crm | 88.4% | PASS |
  | billing | 85.0% | PASS |

  全后端聚合行覆盖 84.5%（含 report/open/search 等非核心模块）；最终数字以 `docs/evidence/stage13/backend-coverage.json` 为准。
- 命令：

  ```bash
  cd backend && mvn -B -ntp spotless:check verify   # 127 unit tests + JaCoCo aggregate
  cd .. && node scripts/check-backend-coverage.mjs   # 核心模块 ≥70% 门禁 + 生成 evidence JSON
  ```
- 既有 124 条 H2 测试全部保留并通过；新增 `Stage13ObservabilityUnitTests`（3 条：traceId/traceparent、慢 SQL meter、运营 gauge）。

### 2.2 前端（Vitest coverage）

- 依赖：`@vitest/coverage-v8@5.1.2`（仅 devDependency）；配置在 `frontend/vitest.config.ts`。
- **核心口径**（门禁范围）：`src/api/**`、`src/stores/**`、`src/router/**`、`src/directives/**`、`src/components/**`、`src/utils/**`（排除 `__tests__`、`src/test`、`src/types`）。页面级视图由 Playwright E2E 覆盖，不纳入统计口径（避免用无断言测试刷百分比）。
- 门槛：lines ≥70%、statements ≥70%、branches ≥55%、functions ≥65%（`vitest --coverage` 自动强制）。
- Stage 13 最终：lines **79.76%**、statements **77.08%**、branches **66.87%**、functions **80.28%**；测试 **33 files / 145 tests**（基线 28/109 保留）。
- 新增测试（均为有断言的单元测试）：`apiModules.spec.ts`（96 个请求 helper 逐一派发 + URL/方法断言）、`formSchema.spec.ts`（14 用例：DSL/联动/校验全类型）、`utils.spec.ts`（table/format/theme/download）、`uiStores.spec.ts`（app/health/notifications 含 WS 生命周期）、`webVitals.spec.ts`（阈值/聚合/上报 + Sentry 未配置禁用）。
- 命令：`pnpm --filter @enterprise-platform/frontend test:coverage`（报告落 `frontend/coverage/`：`lcov.info`、`coverage-summary.json`、html）。

## 3. Testcontainers 集成测试

- 类：`Stage13TestcontainersIT`（`@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("it")`，独立 H2 测试目录之外）。
- 服务：**MySQL 8.4**（`MySQLContainer("mysql:8.4")`，Flyway V1..V13 全量迁移）+ **Redis 7**（`GenericContainer("redis:7")`）；MinIO 不启用（`platform.file.storage=memory`，用于发票 PDF 存储）。
- 6 条用例（全部在真实 MySQL/Redis 上跑）：
  1. Flyway 到 V13（`applied=13`、`sys_permission=178`、关键表存在、唯一索引存在）+ Redis ping；
  2. 认证：Redis 验证码 → 登录 → `/auth/me`（含 `billing:bill:list` 权限）→ 错误验证码 400 → refresh 轮换 → 新 token 可用；
  3. 多租户 + 数据权限：异租户用户 404/列表不可见；DEPT 范围只看到本部门 `crm_customer`，越权更新 404 且数据不变；
  4. 工作流 + 表单：发布表单/流程 → 表单校验拦截（`days=0` 400，未建实例）→ 发起 → 审批 → `APPROVED`；同 `businessKey` 重复发起 400；
  5. 计费幂等：套餐 → 订阅 → 用量（同 dedupeKey 二次 `duplicate=true`、u`sedQuota=15`）→ 账单（12.5000，重放同 id）→ 发票 apply/issue/PDF 下载（`%PDF-1.4`）→ 支付单 idempotencyKey 去重 → 签名回调 PAID → 同 callbackId 重放 `duplicate=true` 且 `duplicate_count=1`、ledger 仅 1 条 → 伪造签名 403 + `INVALID/REJECTED` 日志、金额不变；
  6. traceId：请求头 `X-Trace-Id` → 响应头 & `Result.traceId` → `sys_audit_log.trace_id` 落库。
- 运行：`cd backend && mvn -B -ntp -pl admin-api -am -Pit test-compile failsafe:integration-test failsafe:verify -Dit.test=Stage13TestcontainersIT -Dfailsafe.failIfNoSpecifiedTests=false`（或 `mvn -B -ntp -Pit verify`）。failsafe 只在 `it` profile 启用；默认 `mvn test` 仍是 127 条 H2 单测，不碰 Docker（**不破坏既有测试与运行方式**）。
- Docker 不可用：类带条件 `@EnabledIf("servicesAvailable")`，静态初始化启动容器失败时 `servicesReady=false` → JUnit **整类跳过**（`Assumptions` 语义），不报红。可替代方案（也是 CI 的路径）：提供外部服务环境变量：

  | 变量 | 说明 |
  | --- | --- |
  | `IT_MYSQL_URL` | `jdbc:mysql://host:3306/db?...`（设置后不再启动 Testcontainers） |
  | `IT_MYSQL_USER` / `IT_MYSQL_PASSWORD` | MySQL 账号（库需为空或可建表，Flyway 会迁移 V1..V13） |
  | `IT_REDIS_HOST` / `IT_REDIS_PORT` / `IT_REDIS_PASSWORD` | Redis 7 连接 |

  CI 的 `integration` job 用 GitHub Actions **service containers**（`mysql:8.4` + `redis:7`）并设置上述 `IT_*` 变量；本地开 Docker 时自动 Testcontainers；本地无 Docker 也可直连本机 MySQL/Redis（同一套 env）。

## 4. Playwright E2E（`e2e/`）

- workspace 包 `@enterprise-platform/e2e`；`@playwright/test@1.65.0`、`ioredis`（只读取验证码 key）、`mysql2`（仅多租户 fixture）。
- **依赖真实环境**（不 mock 后端）：MySQL 8.4（已迁移 V13）+ Redis 7 + MinIO（发票 PDF；CI E2E 用 `FILE_STORAGE=memory` 替代）+ 后端 8080 + Vite 5173（dev server 带 `/api` → 8080 代理，rewrite 去掉 `/api`）。
- npm script（根）：`pnpm e2e`（=`playwright test`）、`pnpm e2e:ui`；`pnpm --filter @enterprise-platform/e2e report`。
- 环境变量：`E2E_WEB_URL`（默认 `http://127.0.0.1:5173`）、`E2E_API_URL`（`http://127.0.0.1:8080`）、`E2E_REDIS_HOST/PORT/PASSWORD`（取验证码）、`E2E_MYSQL_HOST/PORT/USER/PASSWORD/DATABASE`（多租户 fixture，缺省则跳过该条）、`E2E_BILLING_CALLBACK_SECRET`（必须与后端一致）、`E2E_RID`（本轮唯一标签，默认时间戳 6 位）。
- 7 条 spec（`e2e/specs/`）：

  | spec | 覆盖 |
  | --- | --- |
  | `auth.spec.ts` | UI 真实登录（图形验证码从 Redis 取）→ 受保护计费页；无权限角色 → `/billing/plans`、`/system/users` 均 403，管理员 200；`/auth/me` 权限为空 |
  | `ui-smoke.spec.ts` | 登录后逐页打开 CRM 客户、流程定义、表单定义、报表数据集/看板、计费套餐/订阅/账单/支付（9 页），0 pageerror / 0 5xx，产出 `ui-main-pages.png` |
  | `workflow-form.spec.ts` | 表单定义→发布→非法数据 400→发起审批→待办→审批通过→表单实例落库→businessKey 幂等 400 |
  | `crm-report.spec.ts` | 创建客户→列表→参数化数据集→test-run（真实 SQL 行）→非法 SQL 400→看板创建→预览→发布→available→view 返回客户数据 |
  | `tenant-isolation.spec.ts` | MySQL fixture 第二租户（`sys_tenant`/`sys_user`）：租户1 读 404、列表不含；`tenantCode` 登录进租户2；租户2 无角色 → 403；未知租户 400 |
  | `billing.spec.ts` | **套餐→订阅→用量(幂等)→账单(12.5000 幂等)→发票(apply/issue/签名下载 %PDF-1.4)→支付单(幂等)→HMAC 回调(PAID/重放 duplicate)→伪造签名 403→全额退款→账单恢复**；开头先取消租户遗留 ACTIVE/PENDING 订阅（环境可重复） |

- 运行前置（本地已验收用）：

  ```bash
  # 1) 基础设施：MySQL/Redis/MinIO（本机或 docker compose up -d）
  # 2) 后端（dev profile；env 来自 .env）
  cd backend && set -a && . ../.env && set +a && java -jar admin-api/target/admin-api-0.1.0-SNAPSHOT.jar
  # 3) 前端 dev server（带 /api 代理）
  pnpm --filter @enterprise-platform/frontend dev --host 127.0.0.1
  # 4) E2E（导出 .env 变量 + E2E_*；注意 E2E_BILLING_CALLBACK_SECRET 与后端一致）
  set -a && . ./.env && set +a && E2E_RID=E13X1 E2E_MYSQL_HOST=127.0.0.1 \
    E2E_MYSQL_USER="$DB_USER" E2E_MYSQL_PASSWORD="$DB_PASSWORD" E2E_MYSQL_DATABASE="$DB_NAME" \
    E2E_REDIS_HOST=127.0.0.1 E2E_REDIS_PASSWORD="$REDIS_PASSWORD" pnpm e2e
  ```
- 报告：`e2e/test-results/results.json`（Playwright json reporter）、`e2e/playwright-report/`（html）、失败时 trace/screenshot；Stage 13 证据副本在 `docs/evidence/stage13/e2e-results.json` 与 `ui-main-pages.png`。
- CI 可选 job：`.github/workflows/ci.yml` 的 `e2e`（仅 `workflow_dispatch` 且 `run_e2e=true`）：service containers mysql/redis → `mvn package` → 启动 backend（`SPRING_PROFILES_ACTIVE=dev`，`FILE_STORAGE=memory`）→ `pnpm frontend dev` → `playwright install chromium` → `pnpm e2e` → 上传 artifacts。

## 5. CI / CD

### 5.1 GitHub Actions（`.github/workflows/ci.yml`，替代原 backend.yml/frontend.yml）

| job | 触发 | 步骤 |
| --- | --- | --- |
| `backend` | push main / PR / dispatch | `mvn spotless:check` → `mvn verify`（127 单测 + JaCoCo aggregate）→ `node scripts/check-backend-coverage.mjs` → 上传覆盖率 |
| `frontend` | 同上 | `pnpm install --frozen-lockfile` → lint → format:check → `test:coverage`（阈值强制）→ build → 上传 coverage |
| `integration` | `needs: backend` | service containers `mysql:8.4` + `redis:7`（health checks）→ `IT_*` env → `mvn -Pit ... failsafe ... Stage13TestcontainersIT` → 上传 failsafe 报告 |
| `docker` | `needs: backend, frontend` | `docker build` 后端 & 前端镜像 → Trivy fs（CRITICAL 门禁 + HIGH/CRITICAL 报告）→ Trivy 两镜像 CRITICAL 门禁 → main push 时推 `ghcr.io/<repo>/{backend,frontend}:sha-<12>` 与 `:latest` |
| `e2e` | 仅 `workflow_dispatch` 且 `run_e2e=true` | service mysql/redis → 构建/启动后端 + Vite → `pnpm e2e` → 上传 Playwright artifacts |

- 权限：`contents: read`、`packages: write`（仅推镜像用 `GITHUB_TOKEN`）；不使用任何硬编码密钥。
- 安全扫描：Trivy `vuln,secret`（fs）与两镜像；**CRITICAL** 触发失败，HIGH/CRITICAL 生成报告（artifact），避免信息性漏洞阻断。
- 流水线依赖链：`lint → 单测(覆盖率门禁) → 集成(service containers) → 镜像构建 → Trivy 扫描 → E2E(按需)`；E2E 在 dispatch 时另起一条并行分支，失败不阻断常规合并但会在 run 中变红（按需门禁）。

### 5.2 镜像

- `backend/Dockerfile`（context `backend/`）：`maven:3.9-eclipse-temurin-21` 构建（BuildKit m2 cache mount）→ `eclipse-temurin:21-jre-noble` 运行，非 root（uid 10001），`JAVA_OPTS` 可配，健康检查 `curl /actuator/health/readiness`。
- `frontend/Dockerfile`（context 仓库根）：`node:24-alpine` + pnpm 安装 + `pnpm --filter frontend build` → `nginx:1.27-alpine`，拷贝 `deploy/nginx/nginx.conf`、`conf.d/`、`snippets/` 与 `dist`；构建参数 `VITE_SENTRY_DSN` 等；健康检查 `wget /`。
- `.dockerignore`（根 + `backend/`）排除 node_modules/target/.env/证书；证书绝不进镜像。

### 5.3 生产 compose（`docker-compose.prod.yml`）

- 服务：`mysql`（8.4，volume `mysql_data`，`mysqladmin ping` healthcheck）、`redis`（7，AOF + 密码，`redis_data`）、`minio`（`pgsty/silo` 固定 tag，`minio_data`，healthcheck）+ `minio-init`（建桶幂等）、`backend`（`depends_on` 三个 healthy；`SPRING_PROFILES_ACTIVE=prod`；`expose 8080` 仅内网；readiness healthcheck；`TEST_ENDPOINTS_ENABLED=false`）、`nginx`（`depends_on backend healthy`，发布 `${HTTP_PORT:-80}`）。
- **必填密钥用 `${VAR:?...}` 强制**：`MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD`、`REDIS_PASSWORD`、`MINIO_ROOT_PASSWORD`、`JWT_SECRET`、`OPEN_MASTER_KEY`、`BILLING_CALLBACK_SECRET` → 缺失时 compose 直接失败（不会回退到应用内本地默认值）。`JWT_SECRET`/`OPEN_MASTER_KEY`/`BILLING_CALLBACK_SECRET` 严禁入库；`.env.prod` 由运维注入/secret manager。
- 可选 `--profile monitoring`：`prometheus`（v3.1.0，抓 `backend:8080/actuator/prometheus`，加载 `alerts.yml`）、`grafana`（11.4.0，provisioning 数据源 + 看板 JSON，持久化 `prometheus_data`/`grafana_data`，端口只绑 127.0.0.1）。
- 启动：`docker compose --env-file .env.prod -f docker-compose.prod.yml up -d --build`；监控：追加 `--profile monitoring`。
- 生产 `application-prod.yml`：开启 Flyway（`classpath:db/migration`）、datasource/redis 全部读 `DB_*`/`REDIS_*` 环境变量（Stage 13 修复：此前 prod 缺 datasource 配置无法启动）、ECS JSON 日志（`LOG_FORMAT=ecs`）、trace 过滤器 INFO 访问行（`TraceIdFilter: DEBUG`）、Springdoc 关闭。
- **计费上线必做**：管理员 JWT 调 `POST /billing/jobs/ensure`，确保 `billing.subscription.tick` 与 `billing.bill.cycle` 两条 `sys_job` 存在并启用；默认 cron：订阅 tick `0 */5 * * * *`、账单生成 `0 5 0 * * *`（时区 Asia/Shanghai）。`JOB_POLL_INTERVAL_MS` 默认 30000（生产不要用验收时的 1000）。验收环境用 `sys_job` 临时 cron `*/5 * * * * *` 仅用于快速验证，生产保持默认。
- TLS：`deploy/nginx/https.conf.template`（443 ssl + 80→443 301 + 证书占位路径 `/etc/nginx/certs/{fullchain,privkey}.pem`）；启用步骤与本地自签命令见 `deploy/nginx/certs/README.md`；`docker-compose.tls.yml` 为 override（把证书卷挂进 nginx 并移除 HTTP-only `enterprise-http.conf`）。证书/私钥不入库（`.gitignore` 忽略 `*.pem`/`*.key`）。

### 5.4 Nginx（`deploy/nginx/`）

- `nginx.conf`：gzip（json/js/css/svg 等）、JSON access log（`trace_id`、`request_id`、`upstream_response_time`）、`map $http_x_trace_id $trace_id`（合法 8–64 字符沿用，否则 `$request_id`）、`upstream enterprise_backend { server backend:8080; keepalive 32; }`。
- `snippets/enterprise-locations.conf`：`/api/` → `proxy_pass http://enterprise_backend/;`（去 `/api` 前缀）、透传 `X-Trace-Id`/`X-Request-Id`/`X-Forwarded-*`、`proxy_buffering off`；`/ws/` WebSocket 升级；`/actuator/` 返回 404（仅内网可抓指标）；`/assets/` 1 年 immutable；`/index.html` no-store；SPA `try_files $uri $uri/ /index.html`；静态图 7d。
- `snippets/security-headers.conf`：`X-Content-Type-Options`、`X-Frame-Options SAMEORIGIN`、`Referrer-Policy`、`Permissions-Policy`、`Cross-Origin-Opener-Policy`、CSP（`default-src 'self'`，允许 Sentry ingest 域名与 ws/wss）。
- 可选 K8s：`deploy/k8s/`（backend/frontend Deployment、Service、ConfigMap、`secret.example.yaml` 仅占位不在 kustomization、Ingress、HPA、kustomization）；README 说明镜像 tag 替换、Secret 创建方式（`kubectl create secret`/External Secrets）、Ingress→frontend→Nginx 代理 `/api`→`backend:8080`。**可选，不强制**；Helm 未提供（K8s raw manifests 已够用，文档写清扩展方式）。

## 6. 可观测性

### 6.1 Actuator / Micrometer / Prometheus

- `admin-api` 新增 `io.micrometer:micrometer-registry-prometheus`；`application.yml`：

  ```yaml
  management.endpoints.web.exposure.include: health,info,prometheus
  management.endpoint.health.probes.enabled: true           # /actuator/health/liveness|readiness
  management.metrics.tags.application: ${spring.application.name}
  management.metrics.distribution.percentiles-histogram.http.server.requests: true
  management.metrics.distribution.slo.http.server.requests: 50ms,100ms,250ms,500ms,1s,3s
  ```
- `SecurityConfig` 放行 `/actuator/health/**`、`/actuator/info`、`/actuator/prometheus`（其余 actuator 端点从未暴露）；Nginx 边缘把 `/actuator/**` 直接 404，Prometheus 在 compose 内网抓 `backend:8080/actuator/prometheus`。
- 实测指标（真实环境）：`http_server_requests_seconds_{count,sum,bucket,max}`、`hikaricp_connections_*`、`jvm_*`、`logback_events_total`、`process_uptime_seconds`，以及自定义：
  - `platform_jobs_enabled`、`platform_jobs_backlog`、`platform_jobs_failures_recent`（近 1h `sys_job_log.success=0`）
  - `platform_billing_callback_failures`（近 1h FAILED/REJECTED 回调日志）
  - `platform_db_slow_queries_total`（MyBatis 慢 SQL 计数）
- `PlatformMetrics`（admin-api/observability）：5 个 gauge 惰性 SQL 计数（scrape 时查库），查询异常时回落 0，不阻断 scrape。
- `SlowSqlMetricsInterceptor`：MyBatis `Executor.query/update` 插件（Spring 自动注册 `Interceptor` bean），耗时 ≥ `platform.observability.slow-sql-threshold-ms`（env `SLOW_SQL_THRESHOLD_MS`，默认 500ms）→ 计数 + `WARN slow sql detected elapsedMs=… statement=… traceId=…`。

### 6.2 traceId 贯穿（网关 → 后端 → DB/Redis）

```
Client ── X-Trace-Id ──▶ Nginx ($http_x_trace_id 合法则沿用，否则 $request_id)
          │                add_header X-Trace-Id；access log JSON trace_id
          └─ proxy_set_header X-Trace-Id ─▶ Spring TraceIdFilter
                                              ├─ 接受 X-Trace-Id（[A-Za-z0-9_-]{8,64}）
                                              ├─ 或 W3C traceparent（00-<32hex trace-id>-<16hex>-<01>）
                                              ├─ 否则生成 32 位 hex
                                              ├─ MDC.put("traceId")（整条请求线程）
                                              ├─ response header X-Trace-Id
                                              ├─ Result.traceId（成功/错误响应统一）
                                              ├─ @AuditLog → sys_audit_log.trace_id（DB 持久）
                                              ├─ log pattern [%X{traceId}]；ECS JSON 顶层 "traceId"
                                              └─ 同一线程上的 JDBC / Redis(Lettuce) 调用日志自动带 MDC；
                                                 慢 SQL WARN 显式含 traceId
```

- 验证：`docs/evidence/stage13/observability.json`（真实环境）：Nginx `X-Trace-Id: S13TRACE...` → 后端响应头/`Result.traceId` 一致 → `sys_audit_log.trace_id` 命中 → 后端日志含同一 traceId → Prometheus 抓取正常 → 生产 profile 输出 ECS JSON（含顶层 `traceId`）→ 慢 SQL 阈值 1ms 时 `platform_db_slow_queries_total` 增加且日志 `slow sql detected ... traceId=...`。
- 说明：未引入完整 OTel SDK/Collector（无新网关组件/无 Spring Cloud）；按“或至少 traceId 贯穿”的验收口径实现。若后续要上 OTel，接入点为 `micrometer-tracing-bridge-otel` + OTLP exporter，当前 MDC 字段（`traceId`）可无缝映射；Nginx 侧已支持传入 `traceparent`，后端也能解析其 trace-id。

### 6.3 结构化日志

- 开发/H2 测试：保持可读 pattern `… [%X{traceId}] [%thread] logger - msg`。
- `application-prod.yml`：`logging.structured.format.console: ${LOG_FORMAT:ecs}`（Spring Boot 原生 ECS 布局，无额外依赖）；MDC `traceId` 成为顶层 JSON 字段（实测见证据）；`TraceIdFilter` 访问行（traceId/method/uri/status）+ 慢 SQL WARN 均为结构化日志，可直接接 Loki/ELK。
- Nginx 访问日志同样为 JSON（含 `trace_id`、`request_id`、`upstream_response_time`），可与后端按 trace id 关联。

### 6.4 Grafana 看板 + 告警

- 看板：`deploy/monitoring/grafana/dashboards/enterprise-platform.json`（uid `enterprise-platform-stage13`，15 个 panel）：HTTP RPS、5xx 错误率、P95/P99 延迟、JVM 堆使用率、Hikari active/idle/pending、调度启用/积压、近 1h 调度失败、近 1h 回调失败、近 1h 慢 SQL、后端 up、慢 SQL 增量、状态码分布、JVM uptime、ERROR 日志速率、DB 连接获取 P99。
- provisioning：`deploy/monitoring/grafana/provisioning/datasources/prometheus.yml`（`http://prometheus:9090`，uid `prometheus`）、`.../dashboards/dashboards.yml`（`/var/lib/grafana/dashboards`）。
- 告警：`deploy/monitoring/alerts.yml`，10 条：

  | 告警 | 触发条件（概述） | 级别 |
  | --- | --- | --- |
  | BackendDown | `up{job="enterprise-backend"} == 0` for 1m | critical |
  | BackendHighErrorRate | 5xx rate / total rate > 5% for 2m | critical |
  | Http5xxResponses | 5 分钟出现任意 5xx | warning |
  | BackendP99LatencyHigh | `histogram_quantile(0.99, …bucket[5m]) > 1.5s` for 5m | warning |
  | SlowSqlQueriesDetected | `increase(platform_db_slow_queries_total[5m]) > 0` for 1m | warning |
  | DbConnectionPoolSaturated | `hikaricp_connections_pending > 0` for 5m | warning |
  | ScheduledJobBacklog | `platform_jobs_backlog > 5` for 5m | warning |
  | ScheduledJobFailedRecently | `platform_jobs_failures_recent > 0` for 1m | warning |
  | BillingCallbackFailures | `platform_billing_callback_failures > 0` for 1m | critical |
  | BillingCallbackNoTraffic | 24h 无 `/billing/public/payment-callback` 请求 | info |

  （promtool 单测覆盖其中 6 条：BackendHighErrorRate、BackendDown、ScheduledJobBacklog、SlowSqlQueriesDetected、BillingCallbackFailures、ScheduledJobFailedRecently。）

- 告警触发验证：`deploy/monitoring/alert-tests.yml`（promtool rules unit test：构造输入序列断言上述 6 条 alert 在预期时间 firing、labels/annotations 精确匹配），`docker run --rm --entrypoint promtool -v "$PWD/deploy/monitoring:/config" -w /config prom/prometheus:v3.1.0 test rules alert-tests.yml` → **SUCCESS**（日志见证据）。

### 6.5 前端 Sentry + Web Vitals + Source Map

- 依赖：`@sentry/vue@11.29.0`（生产 runtime）；`frontend/src/utils/monitoring.ts`：
  - `initMonitoring(app)`：`VITE_SENTRY_DSN` 为空 → **立即 return false，Sentry 完全不初始化**（禁用）；配置后 `Sentry.init({ app, dsn, environment, release, integrations:[browserTracingIntegration()], tracesSampleRate, sendDefaultPii:false })`。
  - `main.ts` 在 `app.use(router)` 后调用 `initMonitoring(app)`。
  - Web Vitals：`startWebVitals(cb)` 采集 LCP/CLS/INP/TTFB（PerformanceObserver；`pagehide`/`visibilitychange` flush 一次），每条 metric：`window.dispatchEvent(new CustomEvent('ep:web-vital'))`、可选 `navigator.sendBeacon(VITE_WEB_VITALS_ENDPOINT)`、`Sentry.captureMessage('web-vital:LCP', {level, tags, extra})`。
- 环境变量：`VITE_SENTRY_DSN`、`VITE_SENTRY_ENVIRONMENT`、`VITE_SENTRY_RELEASE`、`VITE_SENTRY_TRACES_SAMPLE_RATE`（默认 0.1）、`VITE_WEB_VITALS_ENDPOINT`（见 `.env.example`）。
- Source Map：`vite.config.ts` 中仅当 `VITE_SENTRY_DSN` 设置时 `build.sourcemap: 'hidden'`。上传说明（CI 有 secrets 时）：

  ```bash
  pnpm --filter @enterprise-platform/frontend build          # 产出 dist/*.js.map（hidden）
  npx @sentry/cli sourcemaps upload --org "$SENTRY_ORG" --project "$SENTRY_PROJECT" \
    --auth-token "$SENTRY_AUTH_TOKEN" frontend/dist
  # 或 sentry-cli releases new "$VITE_SENTRY_RELEASE" + files + releases finalize
  ```
  需要 CI secrets：`SENTRY_AUTH_TOKEN`、`SENTRY_ORG`、`SENTRY_PROJECT`。当前 CI 不在无 secrets 时上传（构建参数默认为空 → Sentry 禁用）；生产可在镜像构建时传 `VITE_SENTRY_*` build args 并单独跑上传 job。不得把 auth token 写入仓库或构建日志。

## 7. 上线 / 回滚（详见 `stage13-release-checklist.md`）

- Flyway：发布前备份（`mysqldump --single-transaction --routines --triggers`）+ 记录 `flyway_schema_history` 校验和/版本；发布后 `SELECT version,success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 3` 必须 13/success=1；V1–V13 冻结，后续新 DDL 只写 V14+。
- 回滚：应用镜像回滚到上一 `sha-*` tag（compose `BACKEND_IMAGE`/`FRONTEND_IMAGE`+`up -d --no-build` 或 k8s `kubectl rollout undo`）；Flyway 不回滚（forward-only），若迁移破坏兼容则恢复备份（`mysql < backup.sql`）再切旧镜像。已做备份/恢复+回滚演练，证据 `docs/evidence/stage13/rollback-drill.json`。
- 灰度/Feature Flag：滚动更新（compose 单副本需停机窗口；k8s `RollingUpdate maxUnavailable=0` + 2 副本 + readiness 通过才接流）；运行期开关 env：`JOB_SCHEDULER_ENABLED`、`SEARCH_ES_ENABLED`、`REPORT_CACHE_ENABLED`、`TEST_ENDPOINTS_ENABLED=false`（生产必须）；Nginx 可先切 `/api` upstream 权重灰度（双 backend 服务 + upstream 多 server）；db 级灰度仍按“先备份、可回滚镜像”。
- 健康检查：`/actuator/health/readiness`、`/actuator/health/liveness`、`/actuator/prometheus`（仅内网）、Nginx `/`。
- 计费 ensure：部署后管理员登录 → `POST /billing/jobs/ensure`（返回 job 列表，确认 `billing.bill.cycle` 与 `billing.subscription.tick` 存在且启用）；生产必须注入 `BILLING_CALLBACK_SECRET`，并与支付通道一致。

## 8. 常用命令

| 目的 | 命令 |
| --- | --- |
| 后端门禁 | `cd backend && mvn -B -ntp spotless:check verify` |
| 后端覆盖率门禁 | `node scripts/check-backend-coverage.mjs` |
| 后端集成（Docker） | `cd backend && mvn -B -ntp -pl admin-api -am -Pit test-compile failsafe:integration-test failsafe:verify -Dit.test=Stage13TestcontainersIT -Dfailsafe.failIfNoSpecifiedTests=false` |
| 前端门禁 | `pnpm --filter @enterprise-platform/frontend lint && pnpm --filter @enterprise-platform/frontend format:check && pnpm --filter @enterprise-platform/frontend test:coverage && pnpm --filter @enterprise-platform/frontend build` |
| E2E | `pnpm e2e`（前置：真实栈运行，见 §4） |
| 告警规则单测 | `docker run --rm --entrypoint promtool -v "$PWD/deploy/monitoring:/config" -w /config prom/prometheus:v3.1.0 test rules alert-tests.yml` |
| 生产 compose 校验 | `MYSQL_PASSWORD=x MYSQL_ROOT_PASSWORD=x REDIS_PASSWORD=x MINIO_ROOT_PASSWORD=x JWT_SECRET=x OPEN_MASTER_KEY=x BILLING_CALLBACK_SECRET=x docker compose -f docker-compose.prod.yml config -q` |
| 镜像构建 | `docker build -t enterprise-platform-backend:local -f backend/Dockerfile backend`；`docker build -t enterprise-platform-frontend:local -f frontend/Dockerfile .` |
| 本地 prod profile 验证 | `SPRING_PROFILES_ACTIVE=prod SERVER_PORT=8081 LOG_FORMAT=ecs java -jar backend/admin-api/target/admin-api-0.1.0-SNAPSHOT.jar` |

## 9. 已知边界

- 未引入 OTel collector / 分布式 tracing 后端；按“至少 traceId 贯穿”验收（MDC + Nginx + DB audit + ECS JSON）。
- GitHub Actions workflow 已做 YAML 语法校验并与本地门禁对齐；**未在真实 GitHub 远端跑过**（本地环境无法触发）；README/验收报告已写明首推后需确认首次 CI run 全绿。
- E2E 可选 job 仅手工触发；PR 默认不跑（耗时/依赖环境）。
- 安全扫描门禁阈值为 CRITICAL；HIGH 仅生成报告，需人工/后续 Stage 14 收敛。
- 监控 profile 在 compose 内可选；Grafana dashboard 未经真实 Grafana 渲染验证（JSON 已 provision，语法有效；告警规则经 promtool 实测）。
- K8s manifests 为可选模板（未在真实集群 apply）；未提供 Helm chart。
- `Stage13TestcontainersIT` 在无 Docker 且无 `IT_*` 时整类跳过（不计失败）。
- 镜像构建在本地 Mac（arm64）与 CI（amd64）各自构建；首次构建需网络拉取基础镜像与 Maven 依赖。
- 遗留：前端页面视图不计入覆盖率口径（由 E2E 覆盖）；`module-permission` 仍为空壳模块（无生产类，覆盖率 N/A）。
