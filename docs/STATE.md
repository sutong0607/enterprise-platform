# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-25（Asia/Shanghai）

## 当前目标

**Stage 13（测试 / CI/CD / 可观测 / 部署）已完成：PASS（A–G 全达标，FAIL=0）**，已合并 `main` 并打 tag `stage-13-done`。
**Stage 14（性能与安全加固）未开始，等用户明确指令**；从干净 `main` 新建分支（建议 `stage-14`），新 DDL 只可 V14+（Stage 13 无新 DDL）。

## Stage 13 完成（工程化与上线）

- **分支/提交**：`stage-13`（从 `main` `9bcbf2c` 切出）→ 提交 → merge `main --no-ff` → tag `stage-13-done`。
- **约束**：V1–V13 冻结、无新 DDL；无 Spring Cloud / XXL-JOB；`@DataScope` 未扩散；生产必须 `BILLING_CALLBACK_SECRET`（compose `${VAR:?}`）；`POST /billing/jobs/ensure` 已写入上线/部署文档。
- **覆盖率**：后端 JaCoCo 0.8.13（root pom `prepare-agent`/`report`；admin-api `report-aggregate`）核心模块行覆盖 common 89.0% / iam 90.0% / workflow 90.8% / form 80.8% / crm 88.4% / billing 85.0%（`permission` 空壳 N/A；全后端 84.5%）→ `scripts/check-backend-coverage.mjs` 门禁 ≥70% PASS；前端 `@vitest/coverage-v8` 核心口径（api/stores/router/directives/components/utils）lines 79.76% / statements 77.08% / branches 66.87% / functions 80.28%，阈值 lines 70 / statements 70 / branches 55 / functions 65。
- **测试**：后端 **127 tests / 0 fail**（基线 124 + `Stage13ObservabilityUnitTests` 3）；前端 **33 files / 145 tests**（基线 28/109 + 5 files/36）全过；`pnpm lint`/`format:check`/`build` 全 exit 0。
- **集成（Testcontainers）**：`Stage13TestcontainersIT`（MySQL 8.4 + Redis 7，`@ActiveProfiles("it")`，`-Pit` failsafe）**6/6 PASS**：Flyway V1..V13（13 applied、权限 178、MySQL 8.4、Redis）、认证（Redis 验证码/登录/refresh）、多租户+数据权限、工作流+表单、计费幂等（用量/账单/发票 PDF/支付/回调重放/伪造 403/ledger 单条）、traceId→audit DB。无 Docker 时整类跳过；`IT_*` 环境变量可指向外部/本地服务；CI 用 service containers mysql:8.4+redis:7。默认 `mvn test` 仍只跑 H2 127 单测（不碰 Docker）。
- **E2E（Playwright `e2e/`）**：**7/7 PASS**（RID `E13FN2`）——登录/权限（UI 验证码登录 + 无权限 403）、UI smoke（9 页 0 pageerror/0 5xx）、流程+表单、CRM+报表、租户隔离（MySQL fixture）、计费全链路（套餐→订阅→用量→账单→发票→支付回调→退款 + 幂等 + 伪造签名 403）；root `pnpm e2e`；e2e README 写明真实栈前置。
- **CI/CD**：`.github/workflows/ci.yml` 统一流水线（旧 backend/frontend.yml 删除）：backend(lint+127单测+JaCoCo aggregate+覆盖率门禁) → frontend(lint/format/test:coverage/build) → integration(service containers mysql/redis) → docker(多阶段镜像 `backend/Dockerfile` + `frontend/Dockerfile` → Trivy CRITICAL 门禁/HIGH 报告 → main 推 GHCR) → e2e（仅 workflow_dispatch + run_e2e=true）。**本地已验**：两镜像 build 成功（613MB/80.4MB）、compose base/+tls/monitoring `config -q` exit 0、nginx -t OK；**未在 GitHub 远端起跑（首推后确认）**、Trivy 仅 CI。
- **部署/回滚**：`docker-compose.prod.yml`（mysql/redis/minio+init/backend/nginx，卷+healthcheck；可选 prometheus v3.1.0 + grafana 11.4.0 `monitoring` profile）、`docker-compose.tls.yml`、`deploy/nginx/`（HTTPS 模板/证书占位、gzip、静态缓存、SPA 回退、`/api` 反代去前缀、`/ws`、安全头、`/actuator` 边缘 404、JSON access log trace_id）、`deploy/k8s/`（可选，未真实 apply；无 Helm）、`deploy/monitoring/`（Grafana 15-panel dashboard + provisioning；alerts 10 条 + promtool 单测 6 条 firing SUCCESS）；`docs/stage13-release-checklist.md`（Flyway 校验/备份、回滚、灰度/flag、密钥、健康检查、**billing ensure**）；**备份恢复/回滚演练 7/7 PASS**（真实 MySQL dump→模拟写→restore→基线/Flyway/app 健康；1.5MB/66 表/恢复 0.98s，dump 未入库）。
- **可观测**：Actuator + Micrometer + Prometheus `/actuator/prometheus`（615+ 指标行，http/hikari/jvm/logback + 自定义 `platform_jobs_*`/`platform_billing_callback_failures`/`platform_db_slow_queries_total`）；`SlowSqlMetricsInterceptor`（MyBatis Executor 插件，`SLOW_SQL_THRESHOLD_MS` 默认 500ms，超阈值 counter + WARN 带 traceId）；traceId 贯穿（Nginx map → `TraceIdFilter` 接受 X-Trace-Id / W3C traceparent → MDC → response header + `Result.traceId` + `sys_audit_log.trace_id` → ECS JSON 顶层 `traceId`）；`application-prod.yml` ECS JSON 日志（`LOG_FORMAT=ecs`，`TraceIdFilter: DEBUG` 每请求访问行）+ prod datasource/redis/flyway env 配置（原缺失无法启动，已修）；Grafana 看板 15 panel（未真实渲染）；前端 Sentry `@sentry/vue@11.29.0`（`VITE_SENTRY_DSN` 空=禁用）、自研 Web Vitals（LCP/CLS/INP/TTFB → 事件/beacon/Sentry）、Source Map 仅 DSN 时 `hidden` + `sentry-cli sourcemaps upload` 文档。
- **实测证据**：`docs/evidence/stage13/gates.json`（16 项 `allPassed=true`）、`backend-coverage.json`、`frontend-coverage-summary.json`、`integration-summary.json`、`e2e-summary.json`/`e2e-results.json`/`ui-main-pages.png`、`observability.json`（11/11）、`slow-sql-probe.json`、`prod-profile.json`（5/5）、`nginx-tls-check.json`（4/4）、`alerts-promtool.log`、`rollback-drill.json`/`.md`。
- **修复的真实问题**：prod 缺 datasource/redis/flyway；健康探针全局开启破坏既有 health 测试（移 prod）；Nginx map 正则 `{8,64}` 未引号（emerg）+ `/assets` 重复 Cache-Control；前端新增测试的 vue-tsc 类型错误（AuditLogQuery.keyword/FormOption.children/@sentry/vue sendDefaultPii）；prod trace 访问行 DEBUG 不输出（prod logger 设 DEBUG）；回滚演练 app 账号缺 RELOAD/FLUSH_TABLES/SUPER（调整 dump/restore 命令并文档）。
- **关键文件**：`docs/stage13-acceptance.md`、`docs/stage13-cicd-observability.md`、`docs/stage13-release-checklist.md`；`.github/workflows/ci.yml`；`scripts/check-backend-coverage.mjs`；`backend/admin-api/.../observability/{PlatformMetrics,SlowSqlMetricsInterceptor}.java`、`config/ObservabilityConfig.java`；`Stage13TestcontainersIT.java`、`Stage13ObservabilityUnitTests.java`、`application-it.yml`；`frontend/src/utils/{monitoring,webVitals}.ts` + 5 个新 spec；`e2e/**`；`backend/Dockerfile`、`frontend/Dockerfile`、`docker-compose.prod.yml`、`docker-compose.tls.yml`、`deploy/**`；`docs/evidence/stage13/**`。
- **验收残留/清理**：本地真实 MySQL 经演练从备份恢复（含 E2E 数据：`E13*`/`S13*` 套餐/订阅/用量/账单/发票/支付、客户/数据集/看板、E2E 角色/用户、`s13_scope_user`、fixture 租户 19002 已清）；已停 8080/5173/8081，删除 `s13-nginx` 容器；Redis 验证码测试键已清；未提交 `.env`/证书/备份 dump（`/tmp`）。

## 未完成 / 已知边界

- **Stage 14 未开始**（性能与安全加固，等用户明确指令）。
- **Stage 13 未在本地验证项**：GitHub Actions 真实远端 run（`ci.yml` YAML 校验 + 本地门禁对齐；首推后确认首轮）、Trivy 实际扫描（仅 CI 配置）、Grafana 真实渲染（provisioning JSON 已提供）、K8s 真实 apply（可选模板，无 Helm）、OTel SDK/Collector（按“至少 traceId 贯穿”验收，Nginx 已支持 traceparent 传入）。
- E2E `auth` UI 在并发 `mvn verify` 高负载时曾 1 次整页刷新会话过期超时（空载重跑 7/7；非产品缺陷）。
- 覆盖率口径不含页面级视图（由 E2E 覆盖）；`module-permission` 空壳（N/A）。
- 既有约定不变：统一 Result/PageResult、Long→String、Access 仅内存、Refresh 仅 sessionStorage、无 Spring Cloud/XXL-JOB、`@DataScope` 仍只在 CRM 与 `/system/users` 列表；V1–V13 冻结，新 DDL 只写 V14+。生产必须注入 `BILLING_CALLBACK_SECRET`；计费环境需管理员调用 `POST /billing/jobs/ensure`。
- 概览文档：`HANDOFF.md`（Stage 13 交付记录 + 下一步 Stage 14）、`README.md`、`docs/stage13-acceptance.md`、`docs/stage13-cicd-observability.md`、`docs/stage13-release-checklist.md`、`e2e/README.md`、`deploy/k8s/README.md`、`deploy/nginx/certs/README.md`。
