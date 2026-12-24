# Stage 13 上线清单（Release / Rollback / Backup Drill）

> 适用：Enterprise Platform `stage-13-done`（Flyway V13、后端镜像 `backend/Dockerfile`、前端 Nginx 镜像 `frontend/Dockerfile`、`docker-compose.prod.yml`）。
> 关联：[`stage13-cicd-observability.md`](./stage13-cicd-observability.md)、[`stage13-acceptance.md`](./stage13-acceptance.md)。
> 原则：密钥只走环境变量 / secret 注入；V1–V13 冻结（本阶段无新 DDL，新 DDL 只能 V14+）；生产必须注入 `BILLING_CALLBACK_SECRET`；计费环境上线后必须管理员调用 `POST /billing/jobs/ensure`。

## 0. 发布前门禁（必须全绿）

```bash
# 1) 工作区干净、在 main 且 tag 正确
git status --short && git rev-parse HEAD && git tag --points-at HEAD

# 2) 后端：format + 127 单测 + JaCoCo 聚合
cd backend && mvn -B -ntp spotless:check verify
cd .. && node scripts/check-backend-coverage.mjs        # 核心模块行覆盖 ≥70%（common/iam/workflow/form/crm/billing）

# 3) 后端集成：真实 MySQL 8.4 + Redis 7（Testcontainers 或 IT_* 外部服务）
cd backend && mvn -B -ntp -pl admin-api -am -Pit test-compile failsafe:integration-test failsafe:verify \
  -Dit.test=Stage13TestcontainersIT -Dfailsafe.failIfNoSpecifiedTests=false
cd ..

# 4) 前端：lint/format/test:coverage/build
pnpm --filter @enterprise-platform/frontend lint
pnpm --filter @enterprise-platform/frontend format:check
pnpm --filter @enterprise-platform/frontend test:coverage
pnpm --filter @enterprise-platform/frontend build

# 5) E2E（真实栈已启动；见 stage13-cicd-observability.md §4）
pnpm e2e

# 6) 镜像构建 + 安全扫描
docker build -t enterprise-platform-backend:local -f backend/Dockerfile backend
docker build -t enterprise-platform-frontend:local -f frontend/Dockerfile .
trivy fs --scanners vuln,secret --severity HIGH,CRITICAL --ignore-unfixed .
trivy image --severity HIGH,CRITICAL --ignore-unfixed enterprise-platform-backend:local
trivy image --severity HIGH,CRITICAL --ignore-unfixed enterprise-platform-frontend:local

# 7) compose 渲染校验（必填密钥用占位值；确认无缺失变量）
MYSQL_PASSWORD=x MYSQL_ROOT_PASSWORD=x REDIS_PASSWORD=x MINIO_ROOT_PASSWORD=x \
JWT_SECRET=x OPEN_MASTER_KEY=x BILLING_CALLBACK_SECRET=x \
  docker compose -f docker-compose.prod.yml --profile monitoring config -q

# 8) 告警规则单测
docker run --rm --entrypoint promtool -v "$PWD/deploy/monitoring:/config" -w /config \
  prom/prometheus:v3.1.0 test rules alert-tests.yml
```

对应 CI：`.github/workflows/ci.yml` 的 `backend → frontend → integration → docker(含 Trivy)` 全绿；`e2e` job 仅 `workflow_dispatch` 且 `run_e2e=true` 时执行。

## 1. 发布前准备（密钥与环境）

- 从 `.env.example` 复制为 `.env.prod`（**不入库、不贴日志/工单**），用 `openssl rand -hex 32` 生成：
  - `JWT_SECRET`、`OPEN_MASTER_KEY`、`BILLING_CALLBACK_SECRET`（必须与支付通道配置一致）
  - `MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD`、`REDIS_PASSWORD`、`MINIO_ROOT_PASSWORD`
  - `MYSQL_ROOT_PASSWORD` 只用于初始化，建议发布后不用于应用；应用连接使用 `MYSQL_USER/MYSQL_PASSWORD`。
- 监控（`--profile monitoring`）：`GRAFANA_ADMIN_PASSWORD`（强口令；默认 `change-me-before-production` 仅供本地试跑）。
- Sentry/WebVitals（可选）：`VITE_SENTRY_DSN`、`VITE_SENTRY_ENVIRONMENT=production`、`VITE_SENTRY_RELEASE=<git sha>`、`VITE_SENTRY_TRACES_SAMPLE_RATE=0.1`；CI secrets：`SENTRY_AUTH_TOKEN`、`SENTRY_ORG`、`SENTRY_PROJECT`（仅用于 source map 上传，不进仓库）。
- 检查 `TEST_ENDPOINTS_ENABLED`：prod profile 默认不启用 `/test/**`；compose 已显式 `'false'`，请勿覆盖为 true。
- TLS：按 `deploy/nginx/certs/README.md` 放证书（`fullchain.pem`、`privkey.pem`）并生成 `deploy/nginx/conf.d/enterprise-https.conf`；使用 `docker-compose.tls.yml`。证书私钥不入库、不改权限为全局可读。
- K8s（可选）：把 `deploy/k8s/*.yaml` 的 `sha-REPLACE_ME` 换成已发布 GHCR `sha-*` tag；用 `kubectl create secret generic enterprise-platform-secrets --from-literal=...`（或 External Secrets）创建 Secret —— `deploy/k8s/secret.example.yaml` 仅为键清单占位，**不入 kustomize**。

## 2. 数据库备份与 Flyway 校验（发布前必做）

```bash
# 备份（发布窗口前一次 + 变更前再一次；--single-transaction 保证一致性）
BACKUP="backup-$(date +%Y%m%d-%H%M%S).sql"
mysqldump --single-transaction --routines --triggers --events \
  -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" > "$BACKUP"
gzip -9 "$BACKUP" && ls -lh "$BACKUP.gz" && sha256sum "$BACKUP.gz" > "$BACKUP.gz.sha256"
# 备份应与生产使用同一 MySQL 大版本（8.4 LTS）；保管到独立介质/对象存储，至少保留 7 天。

# 校验当前库（期望：13 条已应用、全部 success=1、最近一条 version=13）
mysql -h "$DB_HOST" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -e \
  "SELECT installed_rank, version, description, success, checksum FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 4;"
mysql ... -e "SELECT COUNT(*) total, SUM(success=0) failed FROM flyway_schema_history;"
# 迁移校验：启动应用（Flyway validate 在 migrate 前执行）；如校验失败应用会拒绝启动，日志可查。
```

- **Flyway 校验和**：V1–V13 已冻结，任何修改都会导致启动时 validation 失败。新变更只能追加 `V14__*.sql`（本阶段无新 DDL）。
- 备份文件权限 `600`，不要放仓库；恢复演练结果见 §6 与 `docs/evidence/stage13/rollback-drill.json`。

## 3. 部署（Compose 一键）

```bash
# 镜像：CI main 分支已推 ghcr.io/<repo>/{backend,frontend}:sha-<12>；也可本地 build。
# 在 .env.prod 中设置 BACKEND_IMAGE / FRONTEND_IMAGE 为对应 sha tag（可回滚到上一 tag）。
docker compose --env-file .env.prod -f docker-compose.prod.yml up -d --build

# TLS 场景：
docker compose --env-file .env.prod -f docker-compose.prod.yml -f docker-compose.tls.yml up -d --build

# 监控：
docker compose --env-file .env.prod -f docker-compose.prod.yml --profile monitoring up -d
```

部署顺序（compose 自动）：mysql/redis/minio healthy → minio-init 建桶 → backend 启动（Flyway 自动 migrate）→ backend readiness UP → nginx。

### 3.1 健康检查（全部通过才算部署成功）

```bash
docker compose ... ps                                       # 所有服务 healthy/running
curl -fsS http://<host>/api/auth/captcha | jq '.code'       # 200 / code=0（经 nginx /api 反代）
curl -fsS -o /dev/null -w '%{http_code}\n' http://<host>/   # 200 index.html
curl -fsSI http://<host>/ | grep -iE 'x-content-type-options|x-frame-options|content-security-policy'
# 后端内网探针（compose 网络内或 docker exec）：
docker compose exec backend curl -fsS http://127.0.0.1:8080/actuator/health/readiness
docker compose exec backend curl -fsS http://127.0.0.1:8080/actuator/health/liveness
# Prometheus 抓取（内网/本机）：
curl -fsS http://127.0.0.1:9090/api/v1/targets | jq '.data.activeTargets[]|{job:.labels.job,health}'
```

### 3.2 计费 must-do：调用 `POST /billing/jobs/ensure`

上线后由管理员（具备 `billing:job:ensure`，SUPER_ADMIN 默认具备）执行一次：

```bash
# 1) 登录（图形验证码走正常流程）；拿到 accessToken
TOKEN=...
curl -fsS -X POST http://<host>/billing/jobs/ensure \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' | jq '.data[] | {jobId, jobName, invokeTarget, cronExpression, status}'
# 期望看到 billing.subscription.tick 与 billing.bill.cycle 两条且已启用（status=1）
```

- 未调用 `ensure` 则不会创建计费周期任务（订阅到期/自动账单不会运行）。
- 默认 cron（Asia/Shanghai）：`billing.subscription.tick` = `0 */5 * * * *`；`billing.bill.cycle` = `0 5 0 * * *`。生产保持默认；不要使用验收时的 `*/5 * * * * *`，`JOB_POLL_INTERVAL_MS` 保持 30000。
- 核验：`mysql -e "SELECT job_name,invoke_target,cron_expression,status,next_run_at FROM sys_job WHERE invoke_target LIKE 'billing.%'"`；Prometheus `platform_jobs_enabled` > 0、`platform_jobs_backlog` 应为 0。
- 生产必须注入 `BILLING_CALLBACK_SECRET`（compose 必填校验会阻止缺失）；更换该密钥会使未完成支付回调签名失效，必须与支付通道同步轮换。

### 3.3 部署后功能冒烟（生产只读/低影响）

- 登录页验证码→管理员登录；侧边栏有「计费中心」（套餐/订阅/账单与发票/支付与流水）。
- `GET /actuator/prometheus`（内网）出现 `http_server_requests_seconds_count`、`platform_jobs_enabled`、`platform_billing_callback_failures`；Grafana 看板 `Enterprise Platform · Stage 13 Overview` 有数据。
- 发一条写请求后检查：响应头 `X-Trace-Id` 与响应体 `traceId` 一致；Nginx access log `trace_id` 一致；后端 ECS JSON 日志包含同一 `traceId`；`sys_audit_log` 有同 trace_id 行。
- 回调验签：用测试密钥构造签名（勿在生产制造真实支付）；确认伪造签名 403 且 `billing_payment_callback_log` 记录 `INVALID/REJECTED`。
- 计费全链路（测试租户/低额）按需：套餐→订阅→用量→账单→发票→支付回调→退款；验收环境已在 Stage 12-2 / 13 完成（58/58、7/7 E2E）。

## 4. 灰度 / Feature Flag

- 应用滚动：K8s `RollingUpdate (maxUnavailable=0, maxSurge=1)`，2 副本起步，readiness 通过后接流，`preStop sleep 10` + `terminationGracePeriodSeconds: 30`；compose 为单 backend，无蓝绿时先停后起（短窗口）或临时起第二 backend + Nginx upstream 多 server 分流。
- Nginx 层灰度：`upstream enterprise_backend` 增加 `old/new` 两个 server，按权重（如 9:1）试流；观察错误率/P99/慢 SQL 15–30 分钟后再全量切换；出错快速改回旧 server / 旧镜像 tag。
- 运行期开关（环境变量）：`JOB_SCHEDULER_ENABLED=false` 停调度（紧急止血，不影响已请求业务）、`SEARCH_ES_ENABLED=false` 回退 MySQL 全文搜索、`REPORT_CACHE_ENABLED=false` 关报表缓存、`TEST_ENDPOINTS_ENABLED=false`（生产必须）。数据库 schema 变更采用“先加后删/向后兼容”的向前兼容方式（V14+ 才允许新增），避免依赖 flag 回滚 schema。
- 发布窗口：避开计费出账/支付对账时段（默认账单任务 00:05）；先确保 `POST /billing/jobs/ensure` 已执行且 cron 未被改。

## 5. 回滚方案

**原则：Flyway forward-only，代码回滚优先；若迁移不兼容才恢复数据库备份。**

1. **应用回滚（首选，秒级）**：
   ```bash
   # compose：把 .env.prod 的 BACKEND_IMAGE / FRONTEND_IMAGE 改成上一版 sha tag（git tag stage-13-done 前一版）
   docker compose --env-file .env.prod -f docker-compose.prod.yml up -d --no-build --pull never
   # K8s：
   kubectl rollout undo deployment/enterprise-backend
   kubectl rollout undo deployment/enterprise-frontend
   kubectl rollout status deployment/enterprise-backend --timeout=120s
   ```
   回滚后重跑 §3.1 健康检查、§3.3 冒烟。V13 schema 保持不动（Stage 13 无新 DDL，Stage 12 的 V13 与当前代码兼容）。
2. **数据库恢复（仅当新版本迁移/数据写入不可逆破坏，或被要求回到发布前快照）**：
   ```bash
   # 1) 冻结写入：停 backend（nginx 返回 503 或维护页），保留现场。
   docker compose stop backend
   # 2) 校验备份校验和，导入（备份含 DROP TABLE IF EXISTS + CREATE + data；须在维护窗口执行）
   sha256sum -c "$BACKUP.gz.sha256"
   gunzip -c "$BACKUP.gz" | mysql -h "$DB_HOST" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME"
   # 3) 核对 flyway_schema_history：version=13 success=1（若备份早于 V13，则回滚镜像也必须是支持旧版本的代码！）
   # 4) 启动上一版镜像 → readiness → 冒烟
   ```
   ⚠ 恢复备份会丢发布后写入的数据（订单/回调/审计），必须经过审批并确认 RPO 可接受；优先考虑导出增量补偿。
3. **配置回滚**：`.env.prod` 版本化于运维 secret 存储（不 git）；回退到上一 commit 值并 `docker compose up -d` 重启 backend；确认 `BILLING_CALLBACK_SECRET` 与支付通道一致。
4. **回滚触发条件**：readiness 失败 5 分钟、5xx>5% 持续 2 分钟、P99>1.5s 持续 5 分钟、支付回调失败/拒绝 >0、关键链路冒烟失败。对应 Grafana 告警见 `deploy/monitoring/alerts.yml`。

## 6. 备份恢复 / 回滚演练（已验证）

- 演练脚本/记录：`docs/evidence/stage13/rollback-drill.md`、`rollback-drill.json`（真实本地 MySQL：全库 `mysqldump` → 记录基线与 `flyway_schema_history` → 模拟发布写入测试套餐/审计行 → 从备份恢复 → 核对行数、V13 success=1、测试行已消失 → 应用 `/actuator/health` 仍 200 → 记录 RTO）。
- 演练结论（摘要）：备份/恢复成功、Flyway 历史保持 13/success=1、应用健康、失败注入数据被回滚；RPO=备份点（演练 0 丢失基线外预期数据）、RTO 约数十秒（本地数据量）。
- 演练步骤可复现：见 `docs/evidence/stage13/rollback-drill.md`。

## 7. 发布后 24h 观察

- 告警：`BackendHighErrorRate`、`BackendP99LatencyHigh`、`SlowSqlQueriesDetected`、`ScheduledJobBacklog`、`ScheduledJobFailedRecently`、`BillingCallbackFailures`、`DbConnectionPoolSaturated`、`BackendDown`。
- 看板：`Enterprise Platform · Stage 13 Overview`（HTTP/错误率/P95/P99/JVM/Hikari/调度/慢 SQL/回调失败）。
- 值守 checklist：`sys_job_log` 最近失败数、`billing_payment_callback_log` FAILED/REJECTED、`sys_audit_log` 写操作 traceId 可查、日志聚合中 `slow sql detected` / `ERROR`、Sentry 新 issue / Web Vitals poor 比例。
- 记录发布记录：镜像 sha、tag、`git rev-parse HEAD`、Flyway version、ensure 结果、告警静默（如有）、回滚点。

## 8. 附：危险/禁止项

- ❌ 修改 V1–V13 迁移文件；❌ 手改生产库 schema；❌ 把 `.env.prod`、证书、`BILLING_CALLBACK_SECRET`、Sentry token 写入仓库或日志；❌ 生产使用应用内 `BILLING_CALLBACK_SECRET` 本地默认值；❌ 忘记 `POST /billing/jobs/ensure`；❌ `TEST_ENDPOINTS_ENABLED=true` 暴露 `/test/**`；❌ 在 Flyway 迁移进行中重启/并发迁移（compose 单 backend 串行，K8s 多副本需先跑迁移 Job 或用 initContainer；当前 k8s 模板为简化版，扩副本前先执行迁移）。
