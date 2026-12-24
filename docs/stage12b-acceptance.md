# Stage 12-2 · 计费（module-billing）验收报告

> 日期：2026-12-25（Asia/Shanghai）
> 分支：`stage-12b`（从干净 `main` 创建）→ 合并 `main`（`--no-ff`）→ tag `stage-12b-done` / `stage-12-done`
> 真实环境：MySQL 26.7.0（`enterprise_platform`，Flyway **V13**）+ Redis 7（docker）+ MinIO（docker）+ Admin API `http://127.0.0.1:8080` + Vite `http://127.0.0.1:5173`。
> 真实浏览器：Playwright Chromium headless（1440×960）。

## 0. 结论

**总体：PASS（F1–F6 全部通过；最终 FAIL=0；真实 API E2E 58/58 PASS；真实浏览器 UI smoke 22/22 PASS，0 pageerror / 0 5xx）。**
**FAIL 最小修复清单：无（无遗留 FAIL）。** 验收过程中发现并已修复的缺陷见 §4。

| 验收项（用户 E 项） | 结果 | 关键证据（真实环境） |
| --- | --- | --- |
| 1 重复支付回调 → 只处理一次（幂等；回调日志只 1 条有效处理） | **PASS**（10/10 checks） | 同一 `paymentNo:CB1-…` 回调连续 3 次投递（两次精确重放 + 一次新 nonce 同 callbackId）：`billing_payment_callback_log` 始终 **1 行** `VALID/PROCESSED`、`duplicate_count=2`；`billing_payment=1`；`billing_bill.paid_amount=10.0000`（非 20）；`PAYMENT_SUCCEEDED` / `BILL_PAID` 各 1 条；支付创建同幂等键重复返回同一 `paymentNo` 且只有 1 行。 |
| 2 伪造/过期回调 → 验签失败被拒 | **PASS**（9/9 checks） | 伪造签名 → HTTP 403 `code=403`、`verify_result=INVALID/REJECTED`；`now−3600s` 合法签名时间戳 → 403 `EXPIRED`；同 nonce 不同 callbackId → 403 `REPLAY`；缺签名头 → 403；金额不符（9.9999 vs 10.0000）→ 400 + 日志 `FAILED`；以上均**未改** payment/bill/ledger；原始报文体/签名/timestamp/nonce/幂等键落 `billing_payment_callback_log`。 |
| 3 账单/发票金额 decimal 精确、有审计/流水 | **PASS**（19/19 checks） | 账单 `99.9900 + 20×0.3333 + 3×1.2345 = 110.3595` 精确（`subtotal=total=110.3595`，明细 3 行 99.9900 / 6.6660 / 3.7035，DB 字符串 `'110.3595'`/`'0.0000'`）；19 个金额列 `decimal(18,4)`；`BILL_GENERATED`/`BILL_PAID`/`INVOICE_APPLIED`/`INVOICE_ISSUED`/`PAYMENT_SUCCEEDED`/`USAGE_REPORTED` 等 `billing_event` 流水含金额与唯一 bizKey；发票 APPLIED→ISSUED（956-byte `%PDF-1.4`，真正经签名 URL 下载 200 `application/pdf`）、APPLIED→REJECTED、APPLIED→CANCELLED，非法流转 400；`sys_audit_log` 有 `module=billing` 的 `plan-create/usage-report/bill-generate/invoice-issue/...` 成功审计。 |
| 4 订阅配额超限行为符合预期 | **PASS**（6/6 checks） | REJECT 套餐：上报 6/10 成功；同 dedupeKey 重试 `duplicate=true` 只 1 行；再报 5（6+5>10）→ 400 `用量超出套餐配额…超配额策略为 REJECT，已拒绝`，用量行仍 1、`used_quota` 仍 6；未配置指标 400；有效期外发生时间 400。OVERAGE 套餐：10 配额下报 12 + 3 → 200，`used_quota=15`、`overage_quantity=5`。 |
| 5 账单周期生成正确（周期任务） | **PASS**（5/5 checks） | `POST /billing/jobs/ensure` 在 `sys_job` 建 `billing.subscription.cycle` + `billing.bill.cycle`；真实 `JobScheduler`（1s poll，cron 临时缩短 `*/5 * * * * *`）触发 → `sys_job_log` 两条 `trigger_type=SCHEDULE, success=1`；为已完成账期生成且仅生成 1 张账单（总额 10.0000）；再次 tick 不重复；`NotificationService` 写入 SITE `计费账单已生成`。 |
| 6 跨租户访问计费数据被拒 | **PASS**（3/3 checks） | MySQL 中放入 tenant=2 的 `billing_plan`(99101)/`billing_bill`(99102)/`billing_payment`(99103)；tenant 1 admin 按 id GET plan/bill、PUT plan、POST refund payment **全部 404**；tenant 1 列表 keyword 查不到 tenant 2 行；tenant 2 行数据未被改动；另有集成测试 `crossTenantAndPermissionBoundaries`（同租户无权限用户 403 + 跨租户 404）。 |

验收证据文件：`docs/evidence/stage12b/e2e-summary.json|md`（58 checks、`byItem` 分组）、`ui-summary.json|md`（22 checks、16 PNG）、`gates.json`；截图 `ui-01…16*.png`。
E2E RID：**`1R8EMU`**；UI smoke RID：**`1R8NDL`**。

## 1. 门禁（最终代码；本轮最后重跑）

| 门禁 | 命令 | 结果 |
| --- | --- | --- |
| 后端 | `cd backend && mvn -B -ntp spotless:check test` | **BUILD SUCCESS — 124 tests / 0 failures / 0 errors / 0 skipped**（基线 118 + `Stage12BillingIntegrationTests` 5 + `Stage12BillingSchedulerTests` 1）。 |
| 前端单测 | `cd frontend && pnpm test` | **28 files / 109 tests PASS**（基线 24 files / 94 tests + `BillingPlanView.spec` 4 + `BillingSubscriptionView.spec` 4 + `BillingBillView.spec` 4 + `BillingPaymentView.spec` 3 = +4 files/+15 tests）。 |
| 前端 lint | `pnpm lint` | exit 0（`eslint . --max-warnings=0`） |
| 前端格式 | `pnpm format:check` | exit 0（同时修复了 README.md 上一阶段遗留的末尾空行格式） |
| 前端构建 | `pnpm build`（`vue-tsc -b && vite build`） | exit 0 |

- 基线保持：118 → 124，24/94 → 28/109，全部既有用例未删除未跳过。
- 新增后端测试覆盖：套餐 CRUD 与版本快照、订阅开通/激活/续费/变更/取消/非法流转/有效唯一、配额 REJECT 与 OVERAGE、用量 dedupe 幂等、账单周期生成/金额精确/明细、发票申请/开具/驳回/撤销/非法流转/签名 PDF 下载、支付创建幂等/回调成功/重复回调/伪造/过期/重放/金额不符/退款、跨租户 404 与权限 403、真实 `JobScheduler` 触发周期账单 + SITE 通知。
- 集成测试类：
  - `backend/admin-api/src/test/java/com/enterprise/platform/admin/Stage12BillingIntegrationTests.java`（5 tests）
  - `backend/admin-api/src/test/java/com/enterprise/platform/admin/Stage12BillingSchedulerTests.java`（1 test；`platform.message.scheduler-enabled=true`, poll=500ms，独立 H2 库）
- 前端测试：`frontend/src/views/billing/__tests__/Billing{Plan,Subscription,Bill,Payment}View.spec.ts`（15 tests）。

## 2. 真实 API E2E（58 checks；RID `1R8EMU`）

运行方式：真实启动 backend（`JOB_POLL_INTERVAL_MS=1000`，仅用于让真实 `JobScheduler` 在验收时快速触发）+ Vite，脚本 `/tmp/s12b-e2e-acceptance.cjs`（不入库，同以往阶段）；全部请求走真实 HTTP + JWT / HMAC 签名；MySQL 断言用 `mysql` CLI，Redis 断言 `docker exec redis-cli`。

- `setup` 6/6：Flyway V13 success=1 且 V1–V12 12 条成功历史完好；11 张 billing 表存在；`billing:*` 权限 21 个全授 SUPER_ADMIN；5 个计费菜单节点存在并授 role1；`/auth/me` 带 billing 权限与「计费中心」菜单；admin 登录正常（178 权限）。
- `E1` 10/10：见 §0 第 1 项。
- `E2` 9/9：见 §0 第 2 项（含原始回调日志 5 行：1 valid PROCESSED + INVALID + EXPIRED + REPLAY + FAILED）。
- `E3` 19/19：见 §0 第 3 项（含签名 URL 篡改/过期 403、账单文本下载 `TOTAL=110.3595`、同账期重生成幂等返回同一 billNo）。
- `E4` 6/6：见 §0 第 4 项。
- `E5` 5/5：见 §0 第 5 项。
- `E6` 3/3：见 §0 第 6 项。

关键原始数值（evidence JSON 可复核）：

- 回调：`paymentNo=PAY20261225000659037B`（E1/F1），`callback_log WHERE payment_no=…` 1 行；`duplicate_count=1→2`；`billing_bill.paid_amount` 始终保持 `10.0000`；`billing_event` 中 `PAYMENT_SUCCEEDED:<paymentNo>` 1 条。
- 金额：bill `BILL…` subtotal/total `110.3595`，明细 `BASE 99.9900` / `api_calls 20×0.3333=6.6660` / `storage_gb 3×1.2345=3.7035`。
- 发票 PDF：`956` bytes（最终 UI run 中为 `950` bytes，均为 `%PDF-1.4` 起头）。
- 调度：`sys_job_log` 有 `billing.bill.cycle` 和 `billing.subscription.cycle` 的 `SCHEDULE/success=1`；`sys_notification` `计费账单已生成` ≥1。
- `billing_event` 46 行、`billing_audit` 60 行、`billing_callback_log` 5 行（最终残留计数见 §5）。

## 3. 真实浏览器 UI smoke（22 checks；RID `1R8NDL`；16 PNG；0 pageerror / 0 5xx）

Playwright Chromium headless 真实登录 `admin`（真实 Redis 图形验证码）→ 直接访问 4 个计费页面 → 通过真实 UI 交互读/写真实后端/MySQL/Redis：

- 侧边栏出现「计费中心」菜单；/billing/plan、/billing/subscription、/billing/bill、/billing/payment 页面均可见并加载 ProTable。
- 套餐：列表显示 E2E 套餐 DECIMAL 价格与策略；**UI 新建** `S12BUI1R8NDL`（配额 `ui_calls` 5/0.5）→ toast 套餐已创建，表格出现；**UI 编辑**价格 9.9900→11.9900 → toast 套餐已更新（版本 +1），表格显示 11.9900。
- 订阅：列表显示已取消/已过期状态；通过弹窗选择 UI 套餐**开通** → 生效（v2）；**上报用量** 2 → toast 用量已上报，行内配额显示 `UI 调用 2/5`；**续费**（confirm）→ 已续费；**取消**（confirm）→ 已取消。
- 账单：列表显示 110.3595；**详情**弹窗显示 BASE/OVERAGE 明细（99.9900 / 6.6660 / 3.7035）；**生成账单**弹窗走真实 API 返回账单；从 `-INV` 账单**申请发票** → 切到发票 Tab，状态 `已申请`；**开具** → `已开具`；**下载** → context 级响应捕获到 `/billing/public/invoice-download` 200 `application/pdf`。
- 支付：列表显示 E1 支付单 `PAY…`（支付成功 / 渠道交易号 / 10.0000）；**退款** confirm → 已退款；资金流水 Tab 显示 `PAYMENT_REFUNDED`（10.0000）；按事件类型筛选 `PAYMENT_SUCCEEDED` 显示成功入账流水。
- 全局守卫：`pageErrors=[]`、`serverErrors=[]`。

## 4. 验收发现与修复（真实缺陷 / 修正）

1. **【真实缺陷·已修复】V13 与 V4 占位权限冲突导致真实 MySQL Flyway V13 失败（Duplicate entry `1-billing:bill:list`）**：
   V4 种子已有 `billing:bill:list`（id 5114，已授 role1）与旧菜单 1121（`计费管理` `/extend/billing` → `billing/bill/index`）。
   修复：V13 不再插入重复权限 5168 / 菜单 1165，改为**复用** 5114（UPDATE 名称，已有 role_permission 114 保持授权）与 1121
   （UPDATE 为「账单与发票」，挂到 1162 计费中心，route `/billing/bill`），按钮父节点改 1121；其余 20 新权限 5159–5167、5169–5179 全授 role1。
   失败迁移的现场处理（开发环境、非改 schema 语义）：删除本次 V13 已建的 11 张新表并删除 `flyway_schema_history` 中 version=13 success=0 的失败记录 →
   重新启动 Flyway 一次成功（version=13 success=1，V1–V12 未动）。
2. **【真实缺陷·已修复】账期对齐校验不严**：`monthsBetween(start, start+1day)=0`，原校验 `months % cycle == 0` 会错误放行
   「start+1 天」的 periodStart；集成测试抓到（预期 400 却 200）。修复：`validatePeriod` 增加
   `subscription.getStartAt().plusMonths(months).equals(periodStart)` 精确对齐校验，并截断毫秒避免 DB DATETIME(3) 截断误差；
   重新跑测试通过。
3. **【加固】用量数量 >4 位小数的异常**：`BillingMoney.parse` 抛 `IllegalArgumentException` 未转业务错误 → 在 `BillingUsageService.report`
   捕获并转 `BusinessException(PARAM_ERROR)`；支付创建已有同样包装。修复后全量后端门禁重跑通过（124 tests），并重新跑 E2E/UI。
4. **【验收脚本修正，非产品缺陷】**：E2E 脚本初版 token 传参误用对象（应为 `admin.accessToken`）导致 401；部分断言
   计数预期写错（回调日志 5 行而非 8、decimal 列 9 个而非 10）；UI smoke 资金流水默认第 1 页看不到较早的 `PAYMENT_SUCCEEDED` →
   改为先断言最新的 `PAYMENT_REFUNDED`，再用事件类型筛选断言 `PAYMENT_SUCCEEDED`；一次 E2E 因服务重启时 pid 文件指向 subshell 未真正改 poll 间隔 → 改为
   `pgrep` 找 java 进程 + `nohup env JOB_POLL_INTERVAL_MS=1000 java …`，确认日志「poll interval=1000ms」后重跑。
5. **【环境/格式】** `frontend/README.md` 有上一阶段遗留的末尾空行导致 `format:check` 失败 → `prettier --write README.md`；无功能改动。

## 5. 验收残留（数据，非手改 schema）

最终一次 E2E（`1R8EMU`）+ UI（`1R8NDL`）后真实 MySQL 计数（仅说明，无 schema 改动）：

- 权限 `sys_permission` 有效 **178**（`billing:*` 21），role1 持有 178；有效菜单 **164**、role1 菜单 164（新增/复用见 §4.1）。
- `billing_plan` 8（6 E2E + 1 UI + 1 tenant2 fixture 99101）；`billing_plan_quota` 7；`billing_subscription` 7；`billing_usage` 7；`billing_bill` 5；`billing_bill_item` 6；`billing_invoice` 4（2 ISSUED、1 REJECTED、1 CANCELLED）；`billing_payment` 2（1 tenant1 REFUNDED、1 tenant2 SUCCESS fixture 99103）；`billing_payment_callback_log` 5；`billing_event` 46；`sys_audit_log` billing **60**；`sys_notification` billing 6；`sys_job` billing 2（**status=0 disabled**，验收后停掉；真实启用需管理员调 `POST /billing/jobs/ensure`，cron 默认为 `0 */5 * * * *` / `0 5 0 * * *`）；tenant2 fixture 3 行（99101/99102/99103）。
- Redis `billing:cb:nonce:*` 测试键在验收后清理；8080 / 5173 在完成验收后停止。
- 验收脚本 `/tmp/s12b-e2e-acceptance.cjs`、`/tmp/s12b-ui-smoke.cjs` 未提交（同以往阶段约定）；证据 JSON/MD 不含 `BILLING_CALLBACK_SECRET` 等密钥（已 grep 确认 0 命中）。
- 保留的测试数据仅为 API/UI 正常写入（tenant 2 fixture 为隔离验证的直插数据，已文档化）；未手工修改任何 schema/迁移历史（除 §4.1 失败重试现场修复）。

## 6. 验收清单对应（逐项 through）

- [x] 重复支付回调只处理一次，原始回调入 log（含重复次数）→ `E1`（10/10）+ `Stage12BillingIntegrationTests#paymentCallbackIdempotencySignatureReplayAndRefund`
- [x] 伪造/过期/重放回调验签被拒 → `E2`（9/9）+ 集成测试
- [x] 金额 decimal 精确 + 流水 + 审计 → `E3`（19/19）+ 集成测试
- [x] 订阅配额超限（REJECT / OVERAGE）→ `E4`（6/6）+ 集成测试
- [x] 账单周期任务生成正确（真实 JobScheduler）→ `E5`（5/5）+ `Stage12BillingSchedulerTests`
- [x] 跨租户访问计费数据被拒 → `E6`（3/3）+ 集成测试；同租户无权限 403
- [x] 后端 118 基线保持并新增 6 tests → 124/0 failures
- [x] 前端 24 files / 94 tests 基线保持并新增 4 files / 15 tests → 28/109
- [x] `pnpm lint` / `format:check` / `build` 通过
- [x] 真实浏览器 UI smoke 全 PASS、无 pageerror/5xx/失败请求
- [x] 文档：`docs/stage12b-billing.md`（模块边界/表/状态机/接口/验签幂等/拆微服务预留）、本报告、`docs/permission-matrix.md` §15、`HANDOFF.md`、`docs/STATE.md`、README / frontend README / `.env.example`
- [x] `git add -A` → commit `feat(stage12b): billing module (plans, subscriptions, usage, bills, invoices, payments)` → merge `main --no-ff` → tag `stage-12b-done` + `stage-12-done`
