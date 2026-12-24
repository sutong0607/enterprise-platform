# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-25（Asia/Shanghai）

## 当前目标

**Stage 12 全部完成（12-1 搜索/开放平台/知识库 ✅ + 12-2 计费 ✅，PASS，FAIL=0）**，合并 `main` 并打 tag `stage-12b-done` / `stage-12-done`。
**Stage 13（测试/CI/CD/可观测/部署）未开始，等用户明确指令**；从干净 `main` 新建分支（建议 `stage-13`），新 DDL 从 V14+ 开始。

## Stage 12-2 计费完成（module-billing）

- **分支/提交**：`stage-12b` → `feat(stage12b): billing module (plans, subscriptions, usage, bills, invoices, payments)` → merge `main --no-ff` → tag `stage-12b-done` + `stage-12-done`。
- **V13**（`V13__billing.sql`，真实 MySQL version=13 success=1，V1–V12 未改）：11 新表 `billing_plan`、`billing_plan_quota`、`billing_subscription`、`billing_subscription_quota`、`billing_usage`、`billing_bill`、`billing_bill_item`、`billing_invoice`、`billing_payment`、`billing_payment_callback_log`、`billing_event`；金额 DECIMAL(18,4)、时间 DATETIME(3)、tenant/audit/deleted/version、无物理外键、单表索引 ≤4。唯一：`billing_plan(tenant,plan_code)`、`billing_subscription(tenant,subscription_no)`、`billing_subscription(tenant,active_flag)`、`billing_usage(tenant,dedupe_key)`、`billing_bill(tenant,bill_no)`、`billing_bill(tenant,subscription_id,period_start,period_end)`、`billing_invoice(tenant,invoice_no)`、`billing_payment(tenant,payment_no)`、`billing_payment(tenant,idempotency_key)`、`billing_payment(tenant,channel,provider_txn_id)`、`billing_payment_callback_log(idempotency_key)`、`billing_event(tenant,biz_key)`。
- **权限/菜单**：`billing:*` 21 个（`billing:bill:list` 复用 V4 的 5114；新增 20 个 5159–5167、5169–5179），全部授 role1（role_permission 159–179，168 空）；复用/改名菜单 1121（账单与发票，parent 1162，`/billing/bill`）+ 新增 10 行（1162 计费中心、1163 套餐管理、1164 订阅管理、1166 支付与流水、1167–1172 按钮；role_menu 155–165，158 空）。真实计数：权限 **178**、有效菜单 **164**、role1 均同。`docs/permission-matrix.md` §15。
- **功能**：套餐 CRUD（配额/价格/周期/币种/超配额策略，`plan_version` 快照）；订阅状态机 PENDING→ACTIVE→CANCELLED/EXPIRED（开通/激活/续费/变更/取消/到期 tick，租户唯一 active_flag）；用量上报（dedupeKey 幂等、周期汇总、REJECT/OVERAGE 配额、`@Version` 乐观锁）；账单（基础费 + 超额×单价，BigDecimal HALF_UP 4 位、账期唯一、`JobScheduler` 周期任务）；发票 APPLIED→ISSUED/REJECTED/CANCELLED（Mock PDF 存 FileStorage + FileUrlSigner 短时效签名 URL）；支付单（idempotencyKey 唯一）→ 公开回调 `/billing/public/payment-callback`（HMAC-SHA256 + timestamp ±300s + Redis nonce 防重放 + `paymentNo:callbackId` 唯一幂等 + 原始回调日志 + duplicate_count）→ 回写账单/订阅 + `billing_event` 流水 + `@AuditLog`；全额退款；跨租户 404；`@DataScope` 未扩散；未引 Spring Cloud / XXL-JOB / 新依赖。
- **测试/门禁**：后端 `mvn -B -ntp spotless:check test` → **124 tests / 0 failures / 0 errors**（基线 118 + `Stage12BillingIntegrationTests` 5 + `Stage12BillingSchedulerTests` 1）；前端 `pnpm test` → **28 files / 109 tests**（基线 24/94 + 4 Billing*View spec /15）；`pnpm lint`、`format:check`、`build` 全 exit 0（顺带修复 README.md 末尾空行格式）。
- **真实 E2E**：API **58/58 PASS**（RID `1R8EMU`，`docs/evidence/stage12b/e2e-summary.json|md`：setup 6 / E1 10 / E2 9 / E3 19 / E4 6 / E5 5 / E6 3）；UI smoke **22/22 PASS**（RID `1R8NDL`，16 张 PNG，0 pageerror/0 5xx，`ui-summary.json|md`）；`gates.json`。真实环境 MySQL 26.7.0 + Redis + MinIO + 8080 + Vite 5173；E5 用真实 `JobScheduler`（poll 1s、cron 临时 `*/5 * * * * *`）触发 `billing.bill.cycle`（`sys_job_log` `SCHEDULE/success=1`）并生成账单 + SITE 通知。
- **验收修复真实缺陷 2 个**：① V13 与 V4 占位权限 `billing:bill:list`(5114)/旧菜单 1121 重复导致真实 MySQL Flyway 失败 → V13 改为复用/改名 5114 与 1121（20 新权限/10 新菜单），清理失败迁移现场后 V13 一次成功；② `BillingBillService.validatePeriod` 对齐校验不严（start+1day 被放行）→ 精确 `startAt.plusMonths(months).equals(periodStart)` + 截断毫秒；另用量数量 >4 位小数异常包装为 PARAM_ERROR（加固）。详见 `docs/stage12b-acceptance.md` §4。
- **关键文件**：`backend/module-billing/.../billing/{config,entity,mapper,dto/BillingDtos,service,job,controller,support}`；`V13__billing.sql`；`SecurityConfig`（`/billing/public/**` permitAll）；`application.yml` `platform.billing.*`；H2 `test-schema.sql` 追加 11 表+21 权限；前端 `api/billing.ts`、`types/billing.ts`、`utils/money.ts`、`views/billing/{plan,subscription,bill,payment}/index.vue`、4 个 spec；文档 `docs/stage12b-acceptance.md`、`docs/stage12b-billing.md`、`docs/permission-matrix.md` §15、`docs/evidence/stage12b/`、`README.md`、`frontend/README.md`、`.env.example`、`HANDOFF.md`。
- **验收残留**：MySQL 权限 178（billing 21）/有效菜单 164；billing_plan 8（6 E2E + 1 UI + tenant2 99101）、plan_quota 7、subscription 7、usage 7、bill 5、bill_item 6、invoice 4、payment 2（tenant1 REFUNDED + tenant2 99103）、callback_log 5、event 46、audit 60、notification 6、`sys_job` billing 2（status=0 disabled，验收后停用）；tenant2 fixture 3 行；Redis `billing:cb:nonce:*` 已清；8080/5173 已停；验收脚本 `/tmp/s12b-*.cjs` 未提交；证据不含回调密钥。真实启用需管理员调用 `POST /billing/jobs/ensure`；生产必须注入 `BILLING_CALLBACK_SECRET`。

## 未完成 / 已知边界（Stage 12-2 摘）

- **Stage 13 未开始**（测试/CI/CD/可观测/部署；准备项见 HANDOFF 的「下一步：Stage 13」）。
- Stage 12-2 边界：支付为通用 HMAC Mock 通道（未接真实支付 SDK/证书/对账）；退款仅全额；发票 Mock PDF（不接税务/邮箱不发送）；用量为周期累计（changePlan 才重置，无结转/退还）；周期账单任务只自动生成最近一个已结束账期（更早需手工指定 periodStart 补生成）；每租户同一时间仅一个 PENDING/ACTIVE 订阅；同租户计费数据由权限码控制，无 `@DataScope` 行级范围；`billing.jobs.ensure` 需管理员显式调用（未启动自动创建）；默认回调 secret 仅本地，生产 `BILLING_CALLBACK_SECRET` 必须覆盖。
- Stage 12-1 边界（保持）：ES 可选未在真实 ES 验证；Webhook 自动重试调度已实现但 E2E 走人工重试；OAuth2 简化版；KB 仅 Markdown；Redis 不可用 nonce/限流退化单机内存；`OPEN_MASTER_KEY` 生产必须注入。
- 既有约定不变：统一 Result/PageResult、Long→String、Access 仅内存、Refresh 仅 sessionStorage、无 Spring Cloud/XXL-JOB、`@DataScope` 仍只在 CRM 与 `/system/users` 列表；V1–V13 冻结，新 DDL 只写 V14+。
- 概览文档：`HANDOFF.md`（Stage 12-2 交付记录 + Stage 13 准备）、`docs/stage12b-billing.md`（模块边界/表/状态机/接口/验签与幂等/拆微服务预留）、`docs/stage12b-acceptance.md`（逐项表 + 修复 + 残留）。
