# Stage 12-2 · 计费模块（module-billing）设计说明

> 状态：已完成（✅）。验收见 [stage12b-acceptance.md](./stage12b-acceptance.md)。
> 约束：模块化单体；不引入 Spring Cloud / XXL-JOB；V1–V12 冻结（只新增 V13）；`@DataScope` 不扩散。

## 1. 模块边界与装配

- 新增独立 Maven 模块 **`backend/module-billing`**（`com.enterprise.platform.billing`），`admin-api` 依赖它并自动装配；
  `backend/pom.xml` 增加 module 与 dependencyManagement，`admin-api/pom.xml` 增加依赖。**无新增第三方依赖**（复用已有的
  Spring Data Redis、springdoc-api 等；文件与消息复用既有模块）。
- 包结构：`config`（`BillingProperties`/`BillingModuleConfig`）· `entity`（11 张表 + `BaseBillingEntity`）· `mapper` ·
  `dto`（`BillingDtos` 全部请求/响应 record，金额一律 `BigDecimal`）· `service`（套餐/订阅/用量/账单/发票/支付/回调/事件/任务）·
  `job`（2 个 `JobHandler`）· `controller`（8 个管理接口 controller + 1 个公开 controller）· `support`（`BillingMoney` 金额规则、
  `BillingCrypto` 验签、`BillingReplayStore` nonce、`BillingPdfSupport` 发票 PDF）。
- **跨模块只走公开 service，不跨模块查表**：
  - `module-message`：`JobService`（创建 `sys_job` 行）、`JobHandler`（`JobScheduler` 调用）、`NotificationService`
    （账单生成/订阅到期 SITE 站内信，内部经 `MessagePushPublisher` 推 WS）；
  - `module-file`：`FileStorage`（发票 PDF / 账单文本对象）、`FileUrlSigner`（HMAC 短时效下载 URL）、`FileProperties`
    （复用现有对象存储桶，对象键加 `billing/` 前缀）；
  - `module-iam`：仅改 `SecurityConfig` 把 `/billing/public/**` 加入 permitAll（公开回调/签名下载由签名自证，不用 JWT）；
    计费数据全部走 MyBatis-Plus 租户插件 + 显式 `tenant_id` 条件，**未使用/未扩散 `@DataScope`**。
- 业务表 **11 张**（无物理外键、全部有 `tenant_id/created_by/created_at/updated_by/updated_at/deleted/version`、金额
  `DECIMAL(18,4)`、时间 `DATETIME(3)`、单表索引 ≤4）：

| 表 | 作用 | 关键唯一索引（租户内 / 全局） |
| --- | --- | --- |
| `billing_plan` | 套餐：编码/名称/周期 MONTH·YEAR/价格/币种/超配额策略/状态/`plan_version` | `uk_billing_plan_code (tenant_id, plan_code)` |
| `billing_plan_quota` | 套餐配额项：`metric_code/metric_name/included_quota/overage_unit_price/sort_no` | 普通索引（套餐修改时软删重插，避免唯一键与软删冲突） |
| `billing_subscription` | 租户订阅：编号/套餐版本与价格快照/状态/起止/自动续费/`active_flag`/`last_paid_at` | `uk_billing_sub_no (tenant_id, subscription_no)`、**`uk_billing_sub_active (tenant_id, active_flag)`**（PENDING/ACTIVE=1，其余 NULL → 租户仅一个有效订阅） |
| `billing_subscription_quota` | 订阅配额快照（`included_quota/used_quota/overage_quantity/overage_unit_price/overage_policy`，`@Version` 乐观锁） | 普通索引（变更套餐整体软删重插） |
| `billing_usage` | 用量流水：指标/数量/周期间隔/来源 API·EVENT/`dedupe_key`/发生时间 | **`uk_billing_usage_dedupe (tenant_id, dedupe_key)`** |
| `billing_bill` | 账单：`bill_no`/订阅/套餐快照/账期/小计·应收·已收/状态/到期日 | `uk_billing_bill_no`、**`uk_billing_bill_period (tenant_id, subscription_id, period_start, period_end)`**（同订阅同账期唯一） |
| `billing_bill_item` | 账单明细：BASE/OVERAGE、指标、数量、单价、金额、说明 | 无唯一（只随账单插入） |
| `billing_invoice` | 发票：`invoice_no`/账单/抬头/税号/邮箱/金额/状态/申请·开具·关闭时间/`file_key` | `uk_billing_invoice_no (tenant_id, invoice_no)` |
| `billing_payment` | 支付单：`payment_no`/账单/订阅/金额/渠道/状态/`provider_txn_id`/`idempotency_key` | `uk_billing_payment_no`、**`uk_billing_payment_idem (tenant_id, idempotency_key)`**、`uk_billing_payment_provider (tenant_id, channel, provider_txn_id)` |
| `billing_payment_callback_log` | 原始回调日志：原文/签名/时间戳/nonce/验签结果/处理状态/重复次数/幂等键 | **`uk_billing_callback_idem (idempotency_key)`**（`paymentNo:callbackId`；拒绝日志 `rejected:UUID`） |
| `billing_event` | 资金流水/事件（只追加）：事件类型/业务类型·ID/`biz_key`/金额/币种/明细 JSON/操作人/发生时间 | **`uk_billing_event_biz_key (tenant_id, biz_key)`** |

- 迁移：`backend/admin-api/src/main/resources/db/migration/V13__billing.sql`（真实 MySQL `version=13 success=1`）。
  V4 已存在占位 `billing:bill:list`（5114）与旧菜单 1121 → V13 **复用**：不重复插权限 5168；UPDATE 5114 名称；新增
  20 个权限（5159–5167、5169–5179）并全部授 role1（role_permission 159–179 中间空 168）；UPDATE 菜单 1121 为
  「账单与发票」并挂到新目录 1162（/billing/bill，`billing/bill/index`）；新增菜单 1162 目录 + 1163/1164/1166 页 +
  1167–1172 按钮共 10 行（role_menu 155–165 空 158）。真实计数：`sys_permission` **178**（billing 21，role1 178）、
  有效菜单 **164**（role1 164）。H2 `test-schema.sql` 追加 11 张表 + 21 个 `billing:*` 权限（ID 300–320，role1 授权）。
- 配置 `platform.billing.*`（`application.yml`）：`callback-secret`（`BILLING_CALLBACK_SECRET`，默认值仅本地）、
  `timestamp-tolerance-seconds` 300、`nonce-ttl-seconds` 600、`invoice-url-seconds`/`bill-url-seconds` 300、
  `bill-due-days` 7、`invoice-bucket`/`bill-bucket` 空=复用 `platform.file.minio.bucket`。

## 2. 状态机

### 2.1 订阅 `billing_subscription.status`

```
create(startAt<=now) ───────────────▶ ACTIVE ──renew(手动续费: end_at += 周期)──▶ ACTIVE
create(startAt>now) ──▶ PENDING ──activate / 周期 tick(start_at<=now)──▶ ACTIVE
PENDING ──cancel────────▶ CANCELLED          ACTIVE ──cancel──▶ CANCELLED
ACTIVE ──周期 tick(end_at<=now 且 auto_renew=0)──▶ EXPIRED
ACTIVE ──周期 tick(end_at<=now 且 auto_renew=1)──▶ ACTIVE（end_at += 周期，写 SUBSCRIPTION_AUTO_RENEWED）
PENDING/ACTIVE ──changePlan──▶ 同状态（新套餐版本快照；end_at = start_at + 新周期；配额计数归零）
```

- `active_flag` 只在 PENDING/ACTIVE 为 1，取消/过期清 NULL（`@TableField(updateStrategy=ALWAYS)`），`uk_billing_sub_active`
  保证租户唯一有效订阅；非法流转（激活非 PENDING、续费/变更/取消非法状态）返回 400 `BUSINESS_ERROR` 并写中文原因。
- 续费/变更/取消/开通/激活均 `@Transactional`，`@Version` 乐观锁更新（0 行 → 「状态已被并发修改」）；写 `SUBSCRIPTION_*` 事件。
- 到期/激活由 `billing.subscription.cycle` 的 `JobHandler` 处理（`JobScheduler` 调度，见 §5）。

### 2.2 账单 `billing_bill.status`

```
ISSUED ──支付回调成功且 paid_amount>=total_amount──▶ PAID
PAID ──全额退款(paid_amount<total)──▶ ISSUED
```

`VOID` 为保留状态（本阶段无对外作废接口）。`paid_amount` 只能通过回调/退款按笔增减，`paid_amount` 超过应收会被拒绝并回滚。

### 2.3 发票 `billing_invoice.status`

```
APPLIED ──issue──▶ ISSUED        (终态)
APPLIED ──reject──▶ REJECTED     (终态)
APPLIED ──cancel──▶ CANCELLED    (终态)
```

仅 APPLIED 可流转；非 APPLIED 的 issue/reject/cancel 一律 400；同账单不能同时存在 APPLIED/ISSUED 发票（驳回/撤销后重新申请）。

### 2.4 支付单 `billing_payment.status`

```
create ──▶ PENDING ──回调 SUCCESS──▶ SUCCESS ──refund(全额)──▶ REFUNDED
                   └─回调 FAILED───▶ FAILED（终态）
```

仅 PENDING 接受有效回调状态变更；SUCCESS 收到重复 SUCCESS 回调按幂等处理；FAILED/REFUNDED 不接受的 SUCCESS 回调；
渠道交易号 `(tenant_id, channel, provider_txn_id)` 唯一，被其他支付单占用则 FAILED 日志并拒绝。

### 2.5 回调日志 `billing_payment_callback_log.process_status`

`RECEIVED → PROCESSED`（成功入账/失败结果回写）或 `FAILED`（金额/币种不符、状态不允许、并发冲突等）；
验签/时间戳/nonce 失败的尝试写 `verify_result=INVALID|EXPIRED|REPLAY` + `process_status=REJECTED`，不触碰资金。

## 3. 金额与舍入规则

- 全程 **`BigDecimal` + `DECIMAL(18,4)`**，Java 侧无 float/double；前端仅做显示（`formatMoney` → `toFixed(4)`），
  不参与任何计算；接口传回的金额是服务端快照。
- `BillingMoney`：`SCALE=4`、`RoundingMode.HALF_UP`。规则：
  - 写入的金额统一 `setScale(4, HALF_UP)`；`quantity × unit_price` 在**每一行明细边界**按 HALF_UP 舍入到 4 位；
  - 账单 `subtotal = Σ 行金额`，`total_amount = subtotal`，`paid_amount` 按支付金额精确相加；
  - 舍入只在行级乘法和最终汇总发生（没有多层重复舍入）；`100 × 0.3333 = 33.3300`、`3 × 1.2345 = 3.7035` 精确。
- 账单明细：① BASE `PLAN_FEE`：数量 1.0000 × 订阅价格快照；② 每个配额指标 OVERAGE：`max(used − included, 0) × overage_unit_price`，
  **仅当策略为 OVERAGE 才计费**（REJECT 的用量在计量阶段就被拒，正常不存在超额）；`plan_version/price/currency/quota` 均为开通时快照。
- 支付创建金额：省略=账单未结金额；>未结金额或 <=0 → 400；超过 4 位小数 → 400（`BillingMoney.parse` 校验）；
  用量数量 >4 位小数或 <=0 → 400（`BillingUsageService` 捕获为 `PARAM_ERROR`）。币种随账单/套餐快照；回调币种与支付单不符 → 拒绝。
- 账期：订阅周期 MONTH=1 月/YEAR=12 月；用量周期为 `[start_at + k×cycle, +cycle)`；账单周期必须对齐（`start_at.plusMonths(months).equals(periodStart)`）且已结束，
  才能生成/手工生成；同订阅同账期唯一（唯一索引 + 应用校验 + 幂等重跑返回同一张账单）。
- 不可变快照：账单明细/金额生成后不随套餐变更而变；套餐改价提升 `plan_version`，订阅保留原版本/价格/配额；`billing_event` 只追加。
- 资金流水 `billing_event` 每个动作一条 `biz_key` 唯一：`PLAN_CREATED/PLAN_UPDATED/PLAN_DELETED`、`SUBSCRIPTION_CREATED/ACTIVATED/RENEWED/AUTO_RENEWED/CHANGED/CANCELLED/EXPIRED`、
  `USAGE_REPORTED`、`BILL_GENERATED/BILL_PAID`、`INVOICE_APPLIED/ISSUED/REJECTED/CANCELLED`、`PAYMENT_CREATED/SUCCEEDED/FAILED/REFUNDED`。
  计数/金额写入 `amount`（用量事件 amount 为空，明细 JSON 记数量）。
- 写操作审计：controller 上 `@AuditLog(module="billing", action=...)`（plan-create/update/delete、subscription-create/activate/renew/cancel/change、
  usage-report、bill-generate、bill-download-url、invoice-apply/issue/reject/cancel/download-url、payment-create/refund、job-ensure）；
  审计异步落 `sys_audit_log`（既有 `AuditLogAspect`）。

## 4. 接口清单（全部 `Result<…>`；错误统一 `Result{code,message,data,traceId}`）

### 4.1 管理接口（`@PreAuthorize` 权限码 + 租户隔离）

| 方法与路径 | 说明 | 权限 |
| --- | --- | --- |
| `GET /billing/plans`（page,size,keyword,status） / `GET /billing/plans/{id}` | 套餐分页/详情（含配额项） | `billing:plan:list` |
| `POST /billing/plans` | 新建套餐（配额项） | `billing:plan:create` |
| `PUT /billing/plans/{id}` | 修改套餐（`plan_version+1`，订阅保留旧快照） | `billing:plan:update` |
| `DELETE /billing/plans/{id}` | 删除套餐（存在 PENDING/ACTIVE 订阅则拒绝） | `billing:plan:delete` |
| `GET /billing/subscriptions`（page,size,status,planId,keyword） / `GET /{id}` | 订阅分页/详情（含配额快照与已用） | `billing:subscription:list` |
| `POST /billing/subscriptions` | 开通（startAt 未来→PENDING，否则 ACTIVE） | `billing:subscription:create` |
| `POST /billing/subscriptions/{id}/activate` | PENDING→ACTIVE（未到时间拒绝） | `billing:subscription:update` |
| `POST /billing/subscriptions/{id}/renew` | ACTIVE 续费一个周期 | `billing:subscription:update` |
| `POST /billing/subscriptions/{id}/cancel` | PENDING/ACTIVE→CANCELLED | `billing:subscription:update` |
| `PUT /billing/subscriptions/{id}/plan` | 变更套餐（新版本快照、配额重置） | `billing:subscription:update` |
| `GET /billing/usage`（page,size,subscriptionId,metricCode,source,from,to） | 用量分页 | `billing:usage:list` |
| `POST /billing/usage/report` | 上报用量（dedupeKey 幂等、配额校验、REJECT/OVERAGE） | `billing:usage:report` |
| `GET /billing/bills`（page,size,status,subscriptionId,keyword） / `GET /{id}` | 账单分页/详情（含明细） | `billing:bill:list` |
| `POST /billing/bills/generate` | 指定订阅+账期生成；都省略按周期任务规则生成到期账单 | `billing:bill:generate` |
| `GET /billing/bills/{id}/download-url` | 返回短时效签名 URL（FileStorage） | `billing:bill:download` |
| `GET /billing/invoices`（page,size,status,billId,keyword） / `GET /{id}` | 发票分页/详情 | `billing:invoice:list` |
| `POST /billing/invoices/apply` | 按账单申请发票（金额=账单应收快照） | `billing:invoice:apply` |
| `POST /billing/invoices/{id}/issue` | APPLIED→ISSUED（生成 PDF 入 FileStorage） | `billing:invoice:issue` |
| `POST /billing/invoices/{id}/reject` · `/cancel` | APPLIED→REJECTED / CANCELLED | `billing:invoice:update` |
| `GET /billing/invoices/{id}/download-url` | 仅 ISSUED 返回短时效签名 URL | `billing:invoice:list` |
| `GET /billing/payments`（page,size,status,billId,keyword） / `GET /{id}` | 支付单分页/详情 | `billing:payment:list` |
| `POST /billing/payments` | 创建支付单（`idempotencyKey` 幂等；金额<=未结） | `billing:payment:create` |
| `POST /billing/payments/{id}/refund` | SUCCESS 全额退款（回退账单已收，写流水） | `billing:payment:refund` |
| `GET /billing/events`（page,size,eventType,bizType,bizId,from,to） | 资金流水/事件查询 | `billing:event:list` |
| `GET /billing/jobs` · `POST /billing/jobs/ensure` | 查看/确保 `billing.subscription.cycle` 与 `billing.bill.cycle` 的 `sys_job` 行 | `billing:job:manage` |

### 4.2 公开接口（`/billing/public/**` permitAll；**不依赖 JWT**，由签名认证）

| 方法与路径 | 认证 | 说明 |
| --- | --- | --- |
| `POST /billing/public/payment-callback` | `X-Billing-Signature` + `X-Billing-Timestamp` + `X-Billing-Nonce`（HMAC-SHA256） | 渠道支付回调：验签→时间窗→nonce→幂等→入账/回写账单·订阅→事件 |
| `GET /billing/public/invoice-download?tenantId=&fileId=&expires=&variant=invoice&signature=` | `FileUrlSigner` HMAC + 过期时间（默认 300s） | 下载已开具发票 PDF（`application/pdf`）；`variant` 必须匹配，篡改/过期 → 403 |
| `GET /billing/public/bill-download?…variant=bill…` | 同上 | 下载账单文本（`text/plain; charset=utf-8`） |

公开回调请求体（JSON）：`paymentNo`、`callbackId`、`providerTxnId`、`amount`、`currency`、`status`（`SUCCESS`/`FAILED`），可选 `paidAt`。
响应 `data`：`logId,paymentNo,callbackId,accepted,duplicate,paymentStatus,billStatus,message`。

## 5. 复用：JobScheduler / NotificationService+WS / FileStorage / ProTable / @AuditLog

- **周期任务**（复用 Stage 7 `JobScheduler`/`JobService`/`JobHandler`，无 XXL-JOB）：
  - `POST /billing/jobs/ensure` 为当前租户保证两条 `sys_job`：`billing.subscription.cycle`（默认 `0 */5 * * * *`）、
    `billing.bill.cycle`（默认 `0 5 0 * * *`）；`job_group=billing`，enabled=1，retry=0。管理员也可在 `/ops/jobs` 调整/手动执行。
  - `billing.subscription.cycle`：`BillingSubscriptionService.processDue()` —— 到点 PENDING→ACTIVE、到期 autoRenew 续期或 ACTIVE→EXPIRED，写事件 + 到期 SITE 通知。
  - `billing.bill.cycle`：`BillingBillService.generateDue()` —— 对每个订阅取**最近一个已结束账期**，若尚未出账则生成账单（含 BASE+OVERAGE 明细），
    唯一周期索引保证重复 tick 不重复出账；生成后写 `BILL_GENERATED` + SITE 通知「计费账单已生成」。
  - `ensure` 是显式配置动作（未在启动时自动创建），真实环境首次启用需管理员调用一次；本次验收真实环境以 cron=`*/5 * * * * *` 触发 `JobScheduler`，
    `sys_job_log` 出现 `trigger_type=SCHEDULE, success=1`（证据 E5）。
- **通知**：`NotificationService.send(SendNotificationRequest(receiverId=subscription.created_by, notificationType=SYSTEM, channels=[SITE], linkUrl=/billing/...))`，
  经既有 `MessagePushPublisher` 推 WebSocket；失败仅 warn（不影响资金/账单事务）。
- **文件**：发票 PDF 由 `BillingPdfSupport` 生成最小 PDF1.4（Helvetica）存入对象存储 `billing/invoice/{tenant}/{id}.pdf`；账单文本存 `billing/bill/{tenant}/{id}.txt`；
  下载仅返回短时效 `FileUrlSigner` 签名 URL（`/api/billing/public/...` 经 Vite `/api` 代理）。
- **审计**：所有写接口 `@AuditLog(module="billing")`（含回调回调不属于用户审计，回调/入账由 `billing_event` + 回调日志审计）；
  管理接口 `@PreAuthorize`；前端按钮 `v-auth`。
- **前端**：`views/billing/{plan,subscription,bill,payment}/index.vue`（ProTable + Element Plus 既有组件；套餐配额动态编辑、订阅开通/激活/续费/变更/取消/用量上报、
  账单详情/生成/申请发票/创建支付单/下载、发票开具/驳回/撤销/下载、支付单列表/退款/资金流水筛选）+ `api/billing.ts`、`types/billing.ts`、`utils/money.ts`。
  无新依赖。

## 6. 回调验签、幂等与一致性（重点）

### 6.1 验签与防重放

- 请求头：`X-Billing-Signature`（小写 hex HMAC-SHA256）、`X-Billing-Timestamp`（Unix 秒）、`X-Billing-Nonce`（随机串）。
- 规范串：`timestamp + "." + nonce + "." + rawBody`（**原始报文体字节**，控制器 `@RequestBody String`，不重新序列化）；
  key=`platform.billing.callback-secret`（生产用 `BILLING_CALLBACK_SECRET` 注入，默认值仅本地开发）。比较用 `MessageDigest.isEqual` 常量时间。
- 校验顺序（失败即拒，`403` 标准 Result，未触碰资金）：
  1. 头部缺失/格式非法 → 403；
  2. 时间窗：`|now − timestamp| > 300s` → 403 `回调时间戳已过期`（`verify_result=EXPIRED`）；
  3. HMAC 不匹配 → 403 `回调签名校验失败`（`verify_result=INVALID`）；
  4. nonce：`billing:cb:nonce:{nonce}` → Redis `SETNX`（TTL 600s，value=callbackId；Redis 不可用回退进程内 Map）。
     同 nonce 同 callbackId（精确重复投递）放行到 DB 幂等；同 nonce 不同 callbackId → 403 `回调重放被拒绝`（`verify_result=REPLAY`）。
     注意 nonce 失败/伪造尝试也写 `billing_payment_callback_log`（`rejected:UUID` 幂等键、tenant_id=0、`process_status=REJECTED`，仅留证不改资金）。
  5. 通过后按 `payment_no` 找到所属租户（`BillingPaymentMapper.findTenantIdByPaymentNo`，唯一跨租户查询，`@InterceptorIgnore(tenantLine)`，
     仅返回 tenant_id），设置租户上下文再进入租户隔离的全部后续处理。找不到支付单 → 404。

### 6.2 幂等（唯一索引 + 应用校验 + 事务）

| 动作 | 幂等键/约束 | 重复投递行为 |
| --- | --- | --- |
| 支付回调 | `billing_payment_callback_log.idempotency_key = paymentNo:callbackId`（唯一索引） | 第一次插入 `RECEIVED` 并在同一事务处理入账、更新为 `PROCESSED`；后续相同键：**只 `duplicate_count+1`**、返回 `duplicate=true`、`accepted=true`；不改 payment/bill/event；并发重复由唯一索引决定赢家，`DuplicateKeyException` 外层（新事务）仅累加计数。同 callbackId 新 nonce 也按此幂等。 |
| 支付单创建 | `uk_billing_payment_idem (tenant_id, idempotency_key)` + 应用校验 | 相同键相同 `billId/amount/channel` 返回既有支付单；同键不同请求 → 400；未传键则 `auto:UUID`（每次新建）。 |
| 用量上报 | `uk_billing_usage_dedupe (tenant_id, dedupe_key)`（未传时 `event:sourceEventId` 或 `auto:UUID`） | 相同键、相同 `subscriptionId/metricCode/quantity` 返回 `duplicate=true` 且不重复计量；同键不同内容 → 400；并发唯一索引回查。 |
| 账单生成 | `uk_billing_bill_period (tenant_id, subscription_id, period_start, period_end)` | 同订阅同账期重复生成（手工/周期 tick）返回同一账单，不重复扣费；并发/唯一冲突由索引兜底。 |
| 资金/事件 | `uk_billing_event_biz_key (tenant_id, biz_key)` | 每类动作按业务单号/版本拼 `biz_key`；重复写事件被忽略（`DuplicateKeyException` 忽略）；只追加。 |
| 订阅有效唯一 | `uk_billing_sub_active (tenant_id, active_flag)` | PENDING/ACTIVE=1 唯一，取消/过期置 NULL 释放；第二个有效订阅 400。 |
| 支付渠道交易号 | `uk_billing_payment_provider (tenant_id, channel, provider_txn_id)` | 回调成功时先查重，被其他支付单占用 → FAILED 拒绝并回滚。 |

- **事务边界**：用量上报（插 usage + 配额更新 `@Version`）、回调成功/失败（日志 + payment + bill + subscription + 事件 + 日志状态）在同一
  `TransactionTemplate`/`@Transactional` 中；账单生成（bill + items + 存文件 + 事件 + 通知）同一事务（文件写失败仅 warn 不阻断，下载时补生成）；
  发票开具/驳回/撤销、支付创建/退款、套餐/订阅写操作均事务 + 乐观锁（`@Version`，0 行=并发冲突 400）。
- **顺序与回滚**：回调在修改支付单**之前**先校验金额/币种/状态/账单存在且未 VOID/未超应收/渠道交易号唯一；支付成功后更新 bill.paid_amount
  （>=total→PAID/paidAt），订阅 `last_paid_at=now`（PENDING→ACTIVE），写 `PAYMENT_SUCCEEDED`，若结清写 `BILL_PAID`，最后日志 `PROCESSED`。
  任一步失败 → 返回 accepted=false → 已提交的 `FAILED` 日志保留（`process_status=FAILED`，`error_message` 原因），资金状态不变；
  修改后并发冲突抛异常回滚整个事务（不留半更新）。回调业务校验失败返回 HTTP 400（`BUSINESS_ERROR`）+ 日志仍记录。

## 7. 拆微服务预留

1. **包内已按聚合分 service/mapper/entity**；跨模块只依赖 `JobService`/`JobHandler`/`NotificationService`、`FileStorage`/`FileUrlSigner`/`FileProperties`，
   对它们的调用都是接口/Spring bean（可替换为远程适配器）。module-billing 不访问其他业务模块表。
2. **资金状态自包含**：11 张表只属于 billing，所有资金/用量/账单/发票/订阅数据在一个模块内可独立拆库；`billing_event`（带 biz_key）可作为
   事务外发 outbox 的雏形；回调用唯一索引 + 事务保证幂等，天然支持多实例部署（nonce 用 Redis，可水平扩展）。
3. **对外入口稳定**：管理 API 已按资源划分 controller；`/billing/public/**` 与内部管理 API 分离；JWT 鉴权与公开签名鉴权解耦，
   拆分后只需把 `/billing/**` 路由到独立 billing 服务网关，保留同一路径/契约。
4. **依赖降级**：`JobService`/`NotificationService`/`FileStorage` 是端口，拆分后分别走消息队列/通知服务/对象存储客户端；
   `JobScheduler` 的 per-tenant `sys_job` 可迁移到独立调度器（仍不引入 XXL-JOB，仍用现有 JobScheduler 或在独立服务复用）。
5. **数据库迁移**：V13 已是独立迁移脚本，搬库时原样带 `billing_*` 表与 `billing:*` 权限/菜单种子；权限码/菜单路径作为稳定契约。
6. **幂等/签名配置**：`platform.billing.*` 可独立部署注入 `BILLING_CALLBACK_SECRET`；默认 secret 仅本地，生产必须覆盖。
7. 预留但本阶段未做：按 provider 的验签 SPI（当前一对 HMAC Mock）、MQ 事件发布（目前同步事件表+本地事务）、跨服务分布式事务（无需要）。

## 8. 已知边界（本阶段）

- 支付渠道为**通用 HMAC 回调 Mock 通道**：没有接入真实第三方支付 SDK/证书验签/对账；`channel` 仅存储，回调统一同一 HMAC secret；
  `providerTxnId` 可不传时由服务端生成（`TXN...`）用于入账。真实网关接入需替换 `BillingCrypto`/回调验签策略。
- 退款仅支持**全额退款**（无部分退款/多次退款/退款回调）；退款仅由管理接口发起并即时生效（Mock）。
- 发票为 Mock 开具：生成简单 PDF 文本件（Helvetica，ASCII 安全），不接税务/电子发票平台；邮箱不发送（字段存储）。
- 用量配额是「周期内累计」：变更套餐/续费不结转或退还已用量；**配额重置只在 changePlan 时**（续费以新周期计，旧周期用量仍可被账单按发生时间聚合）；
  用量上报要求订阅处于 ACTIVE 且发生在有效期内。
- 周期账单任务只自动生成**最近一个已结束账期**；更早缺失账期需用 `POST /billing/bills/generate` 手工指定 `subscriptionId+periodStart` 补生成
  （幂等、按周期唯一）。`generate` 在未指定订阅时只补最近一期，不会回填全部历史。
- `active_flag` 唯一 → 每租户同一时间仅一个 PENDING/ACTIVE 订阅（取消后可重新开通）；多套餐并行订阅不在本阶段。
- `@DataScope` 未用于 billing；同租户内计费数据由权限码控制，租户隔离由 MyBatis-Plus 租户插件 + 显式 tenant_id 保证；
  跨租户按 id 访问统一 404。单租户内没有按创建人/部门的行级范围（管理员可看本租户全部账单）。
- `billing.jobs.ensure` 需要管理员显式调用（或 `/ops/jobs` 手工创建）；未启动时自动建 job，避免测试/多租户启动副作用。
- 默认 `BILLING_CALLBACK_SECRET` 为本地开发值；**生产必须通过环境变量注入**（见 `.env.example`，真实 `.env` 未提交）。
- 发票/账单文件对象键在共享文件 bucket 下以 `billing/` 前缀区分；`FileStorage` 不可用时开具仍可成功（file_key 空），下载时尝试补生成；`download-url` 失败返回业务错误。
