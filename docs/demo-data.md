# Stage 15-3 · 演示库与演示数据（enterprise_platform_demo）

> 日期：2026-12-25（Asia/Shanghai） · 状态：**PASS**
> 证据索引：[docs/evidence/stage15c/gates.json](./evidence/stage15c/gates.json)（10/10 passed）、[demo-counts-by-tenant.json](./evidence/stage15c/demo-counts-by-tenant.json)、[api-verification.json](./evidence/stage15c/api-verification.json)、[browser-page-tour.json](./evidence/stage15c/browser-page-tour.json)。
> 执行方式：[scripts/demo/README.md](../scripts/demo/README.md)。

## 0. 结果摘要

- 新建 **`enterprise_platform_demo`** 数据库（utf8mb4 / utf8mb4_0900_ai_ci）并给 `app` 账号授权；**未改动 `enterprise_platform`**：操作前备份 67 张表、定稿后 67 张表精确 `COUNT(*)` 与基线逐表一致（0 行差异）。
- 演示库 **Flyway V1–V16 全 success**（`flyway_schema_history` 16 行 success=1；无新增 DDL，V1–V16 未改）。
- **3 套数据范围**：默认租户（id=1，`admin`，平台管理与展示数据）+ **星河科技**（`xinghe`，STANDARD，完整演示）+ **云帆制造**（`yunfan`，ENTERPRISE，完整演示）。
- 种子由 `DemoDataSeeder` 实现，`DEMO_SEED_ENABLED=true` 开关控制；连续执行两次三套范围全部 `SKIP alreadyComplete=true`，**所有表计数一致**；`DEMO_SEED_REBUILD=true` 可清理重建（已实际执行验证）。
- admin `/auth/me` 保持 **C=39 / M=10 / F=106 / 权限=178**；Playwright 以真实 UI 登录逐页打开 **39/39** 个 C 页面（`.placeholder-page=0`、`pageerror=0`）；4.3MB demo dump 全文扫描 **E2E/S1x 前缀 0 命中**。
- 验收 10 项全部 PASS；基线保持全绿：后端 **142 tests / 0 fail**，前端 **37 files · 157 tests**，lint / format:check / build 通过。

---

## 1. 实现方式与理由（方案 1）

**选择方案 1：Spring 启动时按开关灌种子**（不是 `scripts/demo/seed-demo.sql`）。

- 代码：`backend/admin-api/src/main/java/com/enterprise/platform/admin/demo/`：`DemoDataSeeder`、`DemoSeedRunner`。
- 开关：环境变量 `DEMO_SEED_ENABLED=true`（默认 false）；`DEMO_SEED_REBUILD=true` 表示本次启动先清理再重建（默认 false）。
- 启动顺序：Flyway 完成 → `ApplicationRunner` 调用 `DemoDataSeeder.seedAll(rebuild)`；日志标记 `DEMO_SEED_START / SKIP / PURGE / SCOPE / DATA / DONE / FAILED`。失败会让启动失败并保留原错误，避免悄悄生成不完整演示数据。
- **不新增 DDL、不改 `db/migration`**；种子不是 Flyway 的一部分，生产（`DEMO_SEED_ENABLED` 未设定）完全不受影响。

**为什么不用纯 SQL 脚本**：审批流实例 / 任务 / 节点 / 记录、表单实例与字段索引、报表组件、订阅状态机、账单/支付/发票/回调流水都有一致性状态机与唯一键；手写中间表很容易状态不一致。因此：

| 内容 | 落库方式 |
| --- | --- |
| 租户创建 + 初始 admin + `TENANT_ADMIN` 角色/工作台引导 | `TenantAdminService.create`（真实 Stage 15-2 Service，事务） |
| 部门/用户/角色/菜单/权限/字典/配置/CRM 基础行、审计/登录日志 | Seeder 内的显式 tenant_id SQL（配置类数据；只写演示库） |
| 流程定义 + 发布、实例发起、审批/驳回、任务/节点/时间线 | `WorkflowDefinitionService` + `WorkflowEngineService`（引擎写 `wf_*`） |
| 表单定义 v1/v2 + 发布、表单实例、旧版本快照 | `FormDefinitionService` + `WorkflowEngineService.start(formKey)` → `FormInstanceService`（`FormBindingGateway`） |
| 数据集、看板、组件、发布、预览 | `ReportDatasetService.create/testRun`、`ReportDashboardService.create/publish/previewForDesigner` |
| 套餐、订阅、用量、账单、支付、回调、发票 | `BillingPlanService`、`BillingSubscriptionService`、`BillingUsageService`、`BillingBillService`、`BillingPaymentService`、`BillingCallbackService.handle`（HMAC 签名 + 回调有效）、`BillingInvoiceService`（含 PDF issue） |
| 通知、知识库、开放平台 | `NotificationService.send/markRead`、`KbSpaceService` + `KbDocService.create/update/publish`、`OpenAppService.create`、`OpenWebhookService.create` |

**菜单/权限在租户内的生成**：读取 demo 库中 V1–V16 刚迁移好的默认租户 catalog（`sys_menu` 164 / `sys_permission` 178），为新租户逐行复制（id = 源 id + 租户偏移：xinghe `+1,000,000`、yunfan `+2,000,000`；父子关系随之平移）。复制后删除 `TenantAdminService` 引导用的那套单菜单 bootstrap 行；默认租户的 catalog 不改。五套角色分别是：

| role_code | 名称 | data_scope | 说明 |
| --- | --- | --- | --- |
| `TENANT_ADMIN` | 租户管理员 | 1 ALL | 本租户全部管理权限（不含平台 `system:tenant:*`，也不含 SUPER_ADMIN 专属的 permission 写操作） |
| `DEPT_MANAGER` | 部门经理 | 3 DEPT_AND_CHILDREN | CRM/审批/表单/报表查看等 |
| `SALES_REP` | 销售专员 | 4 SELF | CRM 客户/联系人/商机/跟进等 |
| `FINANCE` | 财务 | 2 DEPT | 计费全量 + CRM 只读 + 财务审批（任务/表单） |
| `EMPLOYEE` | 普通员工 | 4 SELF | 待办/表单/知识库/通知 |

**幂等与重建**

- 幂等：每个范围先做 `*Complete` 指纹判断（如 xinghe 需 `crm_customer=30`、`sys_user>=19`、`wf_instance>=16`、`billing_subscription>=3` 等）；完整则只记 `DEMO_SEED_SKIP ... alreadyComplete=true`，不改一行。第二次启动后所有表计数逐行相同（见 `demo-counts-after-rebuild.tsv` vs `demo-counts-after-second-start.tsv`，sha256 一致）。
- 自愈：租户存在但指纹不完整时自动走 purge→重建；不会留下半套数据。
- 重建（`DEMO_SEED_REBUILD=true`）：xinghe/yunfan 通过 Stage 14 `TenantLifecycleService.purge()`（归档 `sys_tenant_archive` → 物理删除该 `tenant_id` 全部行）；默认租户只清本阶段的展示业务表（`PLATFORM_SHOWCASE_TABLES`），清空后重新灌入；已实际执行两轮重建验证。
- 清理：把 `DEMO_SEED_ENABLED` 去掉（默认 false）重启即可停止；要清空整个 demo 库可由有权限的 DBA 执行 `DROP DATABASE enterprise_platform_demo;`（不会碰 `enterprise_platform`）。

**密码**：全部演示用户密码 `Demo@123456`（BCrypt，单次生成哈希复用）；默认租户 `admin` 仍为 `Admin@123456`。这些是演示凭据，不能用于生产。

---

## 2. 演示库范围

| 范围 | 租户编码 | 套餐 | 用户 | 部门 | 角色 | 说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 默认租户（id=1） | `default` | STANDARD | 1（`admin`） | 1（V4 的总部） | 1（SUPER_ADMIN） | 平台管理 + 用 admin 展示的同一套业务数据（CRM/流程/报表/计费/KB 等） |
| 星河科技 | `xinghe` | STANDARD | 19 | 18 | 5 | 完整组织/角色/用户 + 全套业务数据 |
| 云帆制造 | `yunfan` | ENTERPRISE | 19 | 18 | 5 | 同上（客户/合同等名称独立编排；当前生效订阅为企业版） |

> 默认租户**只**灌入业务展示数据与 4 条配置，不新增用户/部门/角色（保留 V4 的 `admin`、`SUPER_ADMIN`、164 菜单/178 权限）。所以 admin 登录即可看到全 39 个 C 页面与有数据的业务页。租户 id 是雪花 id，重建后会变化（文档一律以 tenant_code 为准）。

---

## 3. 演示账号

**默认租户（平台）**：`admin` / `Admin@123456`（登录时 tenantCode 留空），角色 `SUPER_ADMIN`，可操作 `/system/tenant`。

**星河科技 / 云帆制造**：租户管理员分别是 `xinghe_admin` / `yunfan_admin`，密码 `Demo@123456`；登录时必须填 `tenantCode=xinghe` 或 `tenantCode=yunfan`。其余 18 个账号两租户同名、同姓名（用户名+租户唯一），密码均为 `Demo@123456`。

| 账号 | 中文姓名 | 部门 | 角色 | data_scope |
| --- | --- | --- | --- | --- |
| `xinghe_admin` / `yunfan_admin` | 星河科技管理员 / 云帆制造管理员 | 总经办 | 租户管理员 `TENANT_ADMIN` | ALL (1) |
| `zhangsan` | 张三 | 销售部 | 部门经理 `DEPT_MANAGER` | DEPT_AND_CHILDREN (3) |
| `lisi` | 李四 | 研发部 | 部门经理 `DEPT_MANAGER` | DEPT_AND_CHILDREN (3) |
| `sunqi` | 孙七 | 市场部 | 部门经理 `DEPT_MANAGER` | DEPT_AND_CHILDREN (3) |
| `liuyang` | 刘洋 | 人力资源部 | 部门经理 `DEPT_MANAGER` | DEPT_AND_CHILDREN (3) |
| `wangwu` | 王五 | 华东销售组 | 销售专员 `SALES_REP` | SELF (4) |
| `zhaoliu` | 赵六 | 华北销售组 | 销售专员 `SALES_REP` | SELF (4) |
| `linhao` | 林浩 | 大客户组 | 销售专员 `SALES_REP` | SELF (4) |
| `chenyi` | 陈一 | 财务部 | 财务 `FINANCE` | DEPT (2) |
| `zhengshi` | 郑十 | 会计组 | 财务 `FINANCE` | DEPT (2) |
| `guoyu` | 郭宇 | 资金组 | 财务 `FINANCE` | DEPT (2) |
| `zhouba` | 周八 | 研发一组 | 普通员工 `EMPLOYEE` | SELF (4) |
| `wujiu` | 吴九 | 研发二组 | 普通员工 `EMPLOYEE` | SELF (4) |
| `maidong` | 麦冬 | 平台架构组 | 普通员工 `EMPLOYEE` | SELF (4) |
| `xuming` | 徐明 | 渠道运营组 | 普通员工 `EMPLOYEE` | SELF (4) |
| `hujing` | 胡静 | 品牌推广组 | 普通员工 `EMPLOYEE` | SELF (4) |
| `yangfan` | 杨帆 | 招聘组 | 普通员工 `EMPLOYEE` | SELF (4) |
| `huangqi` | 黄琪 | 薪酬绩效组 | 普通员工 `EMPLOYEE` | SELF (4) |
| `qinlan` | 秦岚 | 总经办 | 普通员工 `EMPLOYEE` | SELF (4) |

> 部门：总经办 → 研发部（研发一组/研发二组/平台架构组）、销售部（华东销售组/华北销售组/大客户组）、市场部（品牌推广组/渠道运营组）、财务部（会计组/资金组）、人力资源部（招聘组/薪酬绩效组）＝ **18 个部门**（每租户）。
> `xinghe_admin` 的 38 个 C 菜单（无「租户管理」：`system:tenant:*` 只给平台 SUPER_ADMIN；未授权时菜单被权限双过滤自动隐藏）。39/39 页面检查使用 `admin`。

---

## 4. 业务场景说明

### 4.1 CRM（每租户 30 客户 / 40 联系人 / 18 商机 / 103 跟进）

- **客户**：30 家中文公司名（星河为「上海远航物流有限公司」等，云帆为「广州粤海物流有限公司」等），编号 `XH-C-0001…XH-C-0030` / `YF-C-…`（默认租户 `PT-C-…`），客户级别 A/B/C、来源 官网/转介绍/展会/电话/其他、行业 10 类、电话/邮箱/地址/备注完整。
- **负责人分布**（每租户 30 家）：wangwu 8、zhaoliu 5、linhao 5、zhangsan 4、sunqi 3、chenyi 2、租户管理员 1、liuyang 1、lisi 1 → 销售部子树 22 家、市场部 3、财务部 2、总经办/人力/研发各 1。
- **联系人**：每客户 1 个主联系人，每三客户再加 1 个备选联系人（共 40）；姓名/职位/手机/邮箱/性别。
- **商机**：18 个，6 阶段各 3 个（LEAD/QUALIFIED/PROPOSAL/NEGOTIATION/WON/LOST = 3），金额按阶段分布（1.2 万–198 万，均在 1 万–200 万内），赢率 10/25/45/70/100/0，WON 带合同号与合同金额；每条 1–3 条 `crm_opportunity_stage_log`（共 63），描述与预计成交日。
- **跟进记录**：每客户 2–5 条（共 103），中文内容长度 **37–43 字（均 40.2，全部 20–60 字内）**；方式 PHONE/WECHAT/EMAIL/VISIT/OTHER，时间线由旧到新，结果/下次跟进时间齐全。
- **数据范围实测**（`GET /crm/customers` 的 `total`，见 `api-verification.json`；租户 xinghe）：

| 账号 | 角色 / data_scope | 客户可见 | 商机可见 |
| --- | --- | --- | --- |
| `xinghe_admin` | 租户管理员 / ALL | **30** | 18 |
| `zhangsan` | 部门经理 / DEPT_AND_CHILDREN（销售部） | **22** | 18 |
| `sunqi` | 部门经理 / DEPT_AND_CHILDREN（市场部） | **3** | 0 |
| `wangwu` | 销售专员 / SELF | **8** | 8 |
| `zhaoliu` | 销售专员 / SELF | 5 | 5 |
| `linhao` | 销售专员 / SELF | 5 | 5 |
| `chenyi` | 财务 / DEPT（财务部） | **2** | 0 |

### 4.2 审批流（每租户 3 定义 / 16 实例）

| defKey | 名称 | 审批链 |
| --- | --- | --- |
| `leave_request` | 请假申请 | START → 部门负责人审批（`STARTER_MANAGER`，逐级找申请人部门的负责人）→ END |
| `contract_approval` | 合同审批 | START → 部门负责人审批 → 财务负责人审核（USER `chenyi`）→ END |
| `discount_approval` | 折扣审批 | START → 销售负责人审批 → 总经理审批（USER 租户管理员）→ END |

- xinghe/yunfan 每租户 **16 个实例**：`APPROVED 7 / RUNNING 6 / REJECTED 3`（覆盖 approval/reject/撤回前状态），`wf_node_exec 47 / wf_task 24 / wf_task_record 18`（完整节点流转记录与批注，如 RUNNING 详情含 3 节点/2 任务/1 记录，APPROVED 详情含 4 节点/2 任务/2 记录）。
- 待办/已办（xinghe）：`xinghe_admin` todo 2 / done 2；`zhangsan` todo 1 / done 7；`chenyi` todo 3 / done 3；`sunqi` todo 0 / done 3。待办标题如「赵六的请假申请（调休 2 天）」、合同审批等。
- 默认租户的 3 个定义使用 USER=admin 审批人（不走部门链），10 个实例覆盖同样 3 状态。
- 流程引擎邮件/站内信事件另行生成 2 条系统通知（因此通知总数 10 = 8 条人工 + 2 条引擎事件）。

### 4.3 表单（每租户 4 版本 / 12 实例，含旧版本实例）

| formKey | 版本 | 实例数 | 说明 |
| --- | --- | --- | --- |
| `leave_request` | v1 (ARCHIVED) | 3 | 请假 v1：请假类型/天数/起止日期/事由（5 字段） |
| `leave_request` | v2 (ACTIVE) | 4 | 增加「工作交接说明」「紧急联系人」 |
| `contract_approval` | v1 (ARCHIVED) | 2 | 合同编号/名称/相对方/金额/签订日期/期限/付款条款/补充说明 |
| `contract_approval` | v2 (ACTIVE) | 3 | 增加合同类型 SELECT、归档编号 |

- 表单通过流程引擎的 `formKey` 绑定：发起时由 `FormInstanceService` 校验、生成 `form_instance` 与 `wf_instance.form_version`。旧版本实例（v1）在 v2 发布后仍按记录版本渲染：`GET /form/instances/{id}` 返回的 schema 只有 5 个 v1 字段（不含 handover/urgentContact）。
- 表单实例状态均为 SUBMITTED；`form_instance_field` 为空是预期：本演示 schema 没有设置 `indexed` 字段（不做字段检索演示）。

### 4.4 报表（每租户 2 数据集 / 1 看板 / 6 组件）

- 数据集：**商机阶段汇总**（stage、opportunity_count、amount_sum）与 **商机总览**（opportunity_count、amount_sum、customer_count）；均为参数化只读 SQL，走 `ReportSqlValidator` + tenant 谓词注入。`testRun` 返回行数：6 / 1。
- 看板 **销售经营总览**（已发布）：`METRIC 商机总数 18`、`METRIC 商机总金额 10,336,500`、`BAR 各阶段商机金额`、`PIE 商机阶段占比`、`LINE 阶段商机数量`、`TABLE 商机阶段明细`；`POST /report/dashboards/{id}/view` 6 个组件全部 `error=null`、`rowCount>0`（6 行/指标 1 行）。
- 浏览器实测（`dashboard-browser-verification.json`）：标题「销售经营总览」、6 个 `viewer-widget`、3 个 canvas、`viewer-error=0`、页面 `pageerror=0`，截图 `screenshots/xinghe-admin-dashboard-rendered.png`。

### 4.5 计费（每租户 3 套餐 / 3 订阅 / 14 用量 / 2 账单 / 2 发票 / 2 支付）

- 套餐（MONTH，CNY，OVERAGE，ENABLED）：
  - 基础版 `BASIC` ¥199：API 10,000 次（超额 0.002/次）/ 存储 5GB（2.00/GB）/ 席位 10（20/个）
  - 标准版 `STANDARD` ¥699：API 50,000 次（0.001/次）/ 存储 50GB（1.00/GB）/ 席位 50（15/个）
  - 企业版 `ENTERPRISE` ¥2999：API 200,000 次（0.0005/次）/ 存储 500GB（0.50/GB）/ 席位 200（10/个）
- 订阅状态：`ACTIVE 1 / CANCELLED 2`（历史 2 个按月订阅依次取消，当前为 3 天前开通的生效订阅；xinghe 当前标准版、yunfan 当前企业版、默认租户标准版）。用量 **14 行**（历史首期 API 60,000/存储 60GB/席位 48 → 超额；第二期、当前期常规用量）。
- 账单：**PAID 719.00**（首期：基础费 699 + API 超量 10,000×0.001=10 + 存储超量 10×1=10，3 个明细项，已通过 `BillingCallbackService.handle` 的 HMAC 签名回调确认支付）；**ISSUED 699.00**（第二期，1 个明细项，未支付）。
- 支付：SUCCESS 1（首期）/ PENDING 1（第二期，微信渠道待支付）；`billing_payment_callback_log` 1 条有效回调；`billing_event` 31 条流水（套餐/订阅/用量/账单/支付/发票/回调均走 Service 记账）。
- 发票：ISSUED 1（首期已开具，文件已生成并尝试入对象存储）/ APPLIED 1（第二期待开票申请）。
- 未调用 `POST /billing/jobs/ensure`：避免后台调度自动补生成计划外账单；演示数据保持上述精确计数。

### 4.6 通知 / 知识库 / 开放平台 / 审计

- **通知**：每租户 10 条站内信（3 已读 / 7 未读；含 TODO、SYSTEM、ANNOUNCEMENT），由 `NotificationService.send` 发送、`markRead` 标记；标题/内容中文（请假审批、合同待确认、销售例会、客户跟进提醒、账单到期、知识库更新等）。
- **知识库**：每租户 1 个 PUBLIC 空间、5 个节点 = 2 个目录（「销售与客户管理」「人事与行政」）+ 3 篇已发布文档（《客户分级与跟进规范》《商机阶段推进指南》《员工入职指引》）；第一份文档已更新并发布到 v2（`kb_doc_version` 4 行）。`search_document` 3 行（KB 发布后 after-commit 索引）。
- **开放平台**：每租户 1 个应用（星河「星河科技客户数据开放应用」/ 云帆「云帆制造客户数据开放应用」/ 平台「平台数据开放应用」，rate limit 120/min，scopes profile/crm.read/workflow.read）+ 1 个 Webhook 订阅（「商机成交通知订阅」，events `crm.opportunity.won, workflow.instance.approved, kb.doc.published`，回调地址 `https://open.<domain>/webhooks/crm`）。secret 只展示一次不落文档。
- **审计 / 登录**：每租户 10 条审计（crm/workflow/form/report/billing/kb/open 的 create/update/start/approve/publish 等）+ 12 条登录日志种子（含 1 条失败）；之后真实验收登录会追加 `sys_login_log`。`sys_config` 4 条/租户（平台名称、演示公告、默认主题、上传上限）；`sys_dict` 22 类型 / 70 数据复制；`sys_notification_template` 2 条、`sys_job` 3 条、定时任务日志由调度器运行时产生（默认租户 35 行，demo 租户 3 行，会随时间变化）。

### 4.7 各表计数（最终状态，exact COUNT(*)）

来源：`docs/evidence/stage15c/demo-counts-by-tenant.json`（由真实 `COUNT(*)` 生成，`WHERE deleted=0`）。

| 表 | default | xinghe | yunfan |
| --- | ---: | ---: | ---: |
| `sys_user` | 1 | 19 | 19 |
| `sys_dept` | 1 | 18 | 18 |
| `sys_role` | 1 | 5 | 5 |
| `sys_role_menu` | 155 | 358 | 358 |
| `sys_role_permission` | 178 | 353 | 353 |
| `sys_menu` | 164 | 164 | 164 |
| `sys_permission` | 178 | 178 | 178 |
| `sys_dict_type` | 22 | 22 | 22 |
| `sys_dict_data` | 70 | 70 | 70 |
| `sys_notification_template` | 2 | 2 | 2 |
| `sys_notification` | 10 | 10 | 10 |
| `sys_config` | 4 | 4 | 4 |
| `sys_audit_log` | 10 | 10 | 10 |
| `sys_login_log` | 14 | 21 | 13 |
| `sys_job` | 3 | 3 | 3 |
| `sys_job_log` | 35 | 3 | 3 |
| `crm_customer` | 30 | 30 | 30 |
| `crm_contact` | 40 | 40 | 40 |
| `crm_opportunity` | 18 | 18 | 18 |
| `crm_follow_up` | 103 | 103 | 103 |
| `crm_opportunity_stage_log` | 63 | 63 | 63 |
| `wf_def` | 3 | 3 | 3 |
| `wf_instance` | 10 | 16 | 16 |
| `wf_task` | 14 | 24 | 24 |
| `wf_task_record` | 11 | 18 | 18 |
| `wf_node_exec` | 29 | 47 | 47 |
| `wf_form_def` | 4 | 4 | 4 |
| `form_instance` | 8 | 12 | 12 |
| `form_instance_field` | 0 | 0 | 0 |
| `report_dataset` | 2 | 2 | 2 |
| `report_dashboard` | 1 | 1 | 1 |
| `report_widget` | 6 | 6 | 6 |
| `billing_plan` | 3 | 3 | 3 |
| `billing_plan_quota` | 9 | 9 | 9 |
| `billing_subscription` | 3 | 3 | 3 |
| `billing_subscription_quota` | 9 | 9 | 9 |
| `billing_usage` | 14 | 14 | 14 |
| `billing_bill` | 2 | 2 | 2 |
| `billing_bill_item` | 4 | 4 | 4 |
| `billing_payment` | 2 | 2 | 2 |
| `billing_payment_callback_log` | 1 | 1 | 1 |
| `billing_invoice` | 2 | 2 | 2 |
| `billing_event` | 31 | 31 | 31 |
| `kb_space` | 1 | 1 | 1 |
| `kb_doc` | 5 | 5 | 5 |
| `kb_doc_version` | 4 | 4 | 4 |
| `open_app` | 1 | 1 | 1 |
| `open_webhook` | 1 | 1 | 1 |
| `search_document` | 3 | 3 | 3 |

- xinghe 明细状态：wf_instance `APPROVED 7 / RUNNING 6 / REJECTED 3`；订阅 `ACTIVE 1 / CANCELLED 2`；账单 `PAID 1 / ISSUED 1`；发票 `ISSUED 1 / APPLIED 1`；支付 `SUCCESS 1 / PENDING 1`；通知 `未读 7 / 已读 3`。
- 计数里的 `sys_login_log`、`sys_job_log` 会因后续真实登录和调度器运行继续增长，属正常运行时变化；幂等证据使用同一时间点的两次快照（见 §6）。`sys_tenant_archive` 4 行 = 2 轮重建 × 2 租户（Stage14 purge 归档，非业务脏数据）。

---

## 5. 切换 / 重建 / 清理

**切换演示库**（`.env` 是 gitignored；不要提交）：

```bash
# 1) 停止现有 8080 后端；备份 .env
cp .env .env.bak
# 2) 把 .env 的 DB_NAME 从 enterprise_platform 改成 enterprise_platform_demo
# 3) 重启后端（新 JWT / 权限缓存需要重新登录）
scripts/demo/run-demo-backend.sh
# 4) 浏览器用 admin/Admin@123456 登录（默认租户），或 tenantCode=xinghe + xinghe_admin/Demo@123456
```

也可以只对本次命令覆盖：`DB_NAME=enterprise_platform_demo scripts/demo/run-demo-backend.sh`。切回时把 `DB_NAME` 改回 `enterprise_platform` 并重启；**切库后请退出重新登录**（不同库的用户/权限不通用；旧 token 不应跨库复用）。

**执行/重建**（详细见 [scripts/demo/README.md](../scripts/demo/README.md)）：

```bash
# 构建（JDK 25 本机实测；源码 target 21）
JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home \
  mvn -B -ntp -f backend/pom.xml -pl admin-api -am -DskipTests package

# 首次 / 自愈灌数据（默认 DB_NAME 覆盖为 demo；完整则自动 skip）
DEMO_SEED_ENABLED=true DEMO_SEED_REBUILD=false scripts/demo/run-demo-backend.sh

# 强制清理重建（只设一次；完成后去掉 REBUILD）
DEMO_SEED_REBUILD=true scripts/demo/run-demo-backend.sh rebuild
```

- 建库（由 DBA 账号执行一次；`app` 只有该库 ALL 权限）：
  `CREATE DATABASE IF NOT EXISTS enterprise_platform_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;`
  `GRANT ALL PRIVILEGES ON enterprise_platform_demo.* TO 'app'@'localhost';`
- 清理：关闭 `DEMO_SEED_ENABLED` 重启即可；要整库清空用 `DROP DATABASE enterprise_platform_demo;`（需 DBA；**不要对 `enterprise_platform` 执行**）；或从 `sys_tenant` 删除 xinghe/yunfan 走租户 purge API。
- 备份：操作前的原库备份在 `/tmp/stage15c-backup-20261225-214421/enterprise_platform.sql`（不在 git；1.9MB，sha256 见 `backup.json`）。**不要提交 dump/备份**。

---

## 6. 验收逐项结果

| # | 验收项 | 结果 | 证据 |
| ---: | --- | :---: | --- |
| 1 | 备份存在；原 `enterprise_platform` 关键表行数未变 | **PASS** | `backup.json`；67 表 `COUNT(*)` 基线/定稿 diff 0（`prod-row-counts-baseline.tsv` vs `prod-row-counts-after.tsv`） |
| 2 | demo 库 Flyway V1–V16 全 success | **PASS** | `flyway-history.tsv` 16 行 success=1；`flyway-v1-v16.log.txt`：`Successfully applied 16 migrations ... v16` |
| 3 | 种子幂等：连续执行 2 次计数一致 | **PASS** | 重建后快照 `demo-counts-after-rebuild.tsv` == 第二次启动 SKIP 后 `demo-counts-after-second-start.tsv`（逐行一致）；日志 `seed-run-rebuild.log.txt` / `seed-run-skip.log.txt`；两轮 rebuild 实际通过 |
| 4 | admin + 租户管理员登录成功；两租户数据互不可见 | **PASS** | `api-verification.json`：admin/xinghe_admin/yunfan_admin 登录 200；xinghe 30 且编号 XH-*，yunfan 30 且 YF-*；跨租户 GET 客户 → 404；xinghe_admin 访问 `/system/tenants` → 403；admin 看到 3 租户（含 xinghe/yunfan） |
| 5 | 各模块数据量符合 C 的预期（贴各表计数） | **PASS** | §4.7 表 + `demo-counts-by-tenant.json` + `demo-counts-final.tsv`（67 表 exact counts） |
| 6 | CRM 不同角色数据范围不同（贴条数） | **PASS** | `api-verification.json.crm_scope`：30 / 22 / 3 / 8 / 5 / 5 / 2 与商机 18/18/0/8/5/5/0 |
| 7 | 审批流/表单实例状态覆盖与时间线可渲染 | **PASS** | `api-verification.json.workflow`（16、7/6/3、3 defs、待办/已办 2/2 等、详情 nodes/tasks/records）与 `forms`（12 实例，v1/v2 计数，旧版 detail schema 5 字段）；截图 `xinghe-admin-workflow-task.png` |
| 8 | 看板渲染有数据；计费账单/发票可见；通知/知识库/开放平台有数据 | **PASS** | `api-verification.json.reports`（6/6 widgets rows>0）、`dashboard-browser-verification.json`（6 widget/3 canvas/0 error）、`billing`（3/3/14/2/2/2 与状态）、通知/KB/Open 计数；截图 `xinghe-admin-dashboard-rendered.png` |
| 9 | 39 个 C 页面全部可进、无 placeholder；无 E2E 前缀数据 | **PASS** | `browser-page-tour.json`：admin 39/39、placeholder 0、pageerror 0；`test-prefix-scan.json`：4.3MB dump 的 `(?i)(?<![A-Za-z0-9])(e2e|s1[0-9])` 0 命中 |
| 10 | 测试基线全绿 | **PASS** | 后端 `mvn -B -ntp -f backend/pom.xml spotless:check verify`：**Tests run: 142, Failures: 0, Errors: 0, Skipped: 0**；前端 **37 files / 157 tests passed** + `pnpm lint`、`format:check`、`build` exit 0（`backend-tests-summary.txt`、`frontend-tests-summary.txt`、`frontend-gates.txt`） |

**总体：PASS（10/10）。FAIL 最小修复清单：无。**

### 验收中实际执行过的额外检查

- 登录：admin（UI + API）、xinghe_admin / yunfan_admin（UI + API）、zhangsan/wangwu/zhaoliu/linhao/sunqi/chenyi（API）全部成功；登录会写入真实 `sys_login_log`。
- 跨租户：xinghe 客户 id 用 yunfan token 访问 → 404；xinghe_admin 的平台租户列表 → 403。
- 浏览器：119 次页面跳转布局后，admin 39 条 C 路由全部可达；xinghe_admin 的 CRM 列表页出现 10 个当页客户名称（有数据），看板 viewer 截图有 6 个组件、3 个 canvas。
- 幂等：首轮 seed → 一次重启 SKIP（计数不变）；→ 权限补齐后 rebuild → 再重启 SKIP（计数不变）；→ 文案润色后 rebuild → 再重启 SKIP（计数不变）。最终重建后的两次快照见证据。
- 环境：本机 Homebrew MySQL 26.7（兼容 8.4 LTS）、Redis 7、MinIO 兼容对象存储在运行；后端用 JDK 25 运行（源码 release 21），8080 health=UP。

---

## 7. 已知边界与说明

- **演示专用**：数据均为人工编排、公司与税号为虚构（含「演示」备注），不能当作真实客户数据；`Demo@123456` 不可用于生产；`.env` 与备份不提交。
- 默认租户（id=1）没有复制 xinghe/yunfan 的部门/用户/角色；它仅保留 V4 的 1 个 dept/1 个 SUPER_ADMIN/164 菜单/178 权限 + 业务展示数据，因此其 `/auth/me` 仍为 39 C、10 M、106 F、178 权限。其业务数据归属 `admin` 与总部 dept。
- `xinghe_admin`/`yunfan_admin` 不能进入「租户管理」（`system:tenant:*` 仅平台 SUPER_ADMIN；菜单按权限隐藏），所以其 `/auth/me` 是 38 C、10 M、100 F、171 权限。不要在演示中把该 403 当故障。
- `TENANT_ADMIN` 无 `system:permission:create/update/delete`（Service 另行要求 SUPER_ADMIN），权限点页只读 + 角色分配；`system:menu` CRUD 仅按权限码校验，演示租户管理员具备（本轮未另改 Service guard）。
- `max_user_count`（300）只是管理展示，创建用户未做配额拦截；`package_code` 只是租户管理元数据，不联动 billing_plan。
- `form_instance_field` 为 0：演示表单 schema 没选 `indexed` 字段；渲染走 `form_instance.data_json` 与经济版本 schema。
- 未灌演示数据的非 C 核心表：`sys_file`/`sys_file_upload`、`report_subscription`/`report_snapshot`、`crm_async_job`/`crm_import_error`、`crm_customer_transfer`、`crm_opportunity_approval`、`open_webhook_delivery`、`open_oauth_*`。对应页面仍是可进入的空状态（文件管理可以真的上传）；C 要求范围内的模块全部有数据。
- `sys_job` 是从默认租户复制的 3 个任务（`system.heartbeat`、`system.flaky`、`workflow.timeout.scan`），调度器会按 cron 产生 `sys_job_log`；`private DEMO_SEED` 不会自动调用 `billing/jobs/ensure`（避免补生成计划外账单）。
- 重建会把被清除的 demo 租户整包归档到 `sys_tenant_archive`（每轮 2 条，归档快照在 demo 库内、体积较大），这是 Stage 14 既有的租户销毁行为；当前 4 条。归档不计入 active 业务计数。
- 演示数据依赖复制 demo 库默认租户的 V16 catalog；若以后 V17+ 新增系统菜单/权限，需要同步调整 seeder 的复制逻辑（当前按全量复制，天然包含未来新增行）。
- 时间相关人员：行为日期为 2026-12；预计成交/下次跟进日期相对生成时间（`LocalDateTime.now()`）动态计算；重建后日期会刷新。
- 切换后旧 JWT/Redis 权限缓存可能仍在内存/Redis：请重启后端并重新登录；如需彻底清理可清 `auth:perm:*` 和 `auth:refresh:*`（可选）。
- 备份是 `mysqldump --skip-lock-tables`（app 账号无 `RELOAD/FLUSH_TABLES`，不能使用 `--single-transaction` 的 flush 步骤）；dump 有完整 67 张表的 CREATE/INSERT 并以 `-- Dump completed` 结尾。备份路径在 /tmp，属本地临时目录，不入 git。
