# Stage 10 · CRM 业务模块（module-crm）设计与接口

> 日期：2026-12-24（Asia/Shanghai）
> 范围：客户 / 联系人 / 商机 / 跟进 CRUD、数据权限、客户分配/转移、批量操作、跟进时间线、商机看板拖拽、高级筛选、异步导入导出（进度 + 错误明细）、与审批流（表单引擎）联动、前端页面与集成测试。
> 验收报告：[docs/stage10-acceptance.md](./stage10-acceptance.md)；权限矩阵：[docs/permission-matrix.md](./permission-matrix.md) §12。

## 1. 模块边界与实现结构

- `module-crm` 新增完整业务实现（此前仅 `package-info.java`）；`admin-api` 新增 `module-crm` 依赖（根 `pom.xml` 的 dependencyManagement 同步）。
- `module-crm` 依赖：`common`、`module-iam`（`@DataScope` / `UserDirectoryService`）、`module-workflow`（`WorkflowEngineService` / `WorkflowEvent`）、`spring-boot-starter-webmvc`、`validation`、`security`、`springdoc-openapi-starter-webmvc-api`、`poi-ooxml 5.4.1`（复用 IAM 已有版本）。
- `CrmModuleConfig`：`@MapperScan("com.enterprise.platform.crm.mapper")`。
- `CrmAsyncConfig`：`crmJobExecutor`（`Executors.newVirtualThreadPerTaskExecutor()`，bean 销毁时 `shutdown`）。异步任务在提交线程捕获 `TenantContext.Snapshot`，在任务线程用 `TenantContext.runWith(snapshot, ...)` 恢复；`@DataScope` 的 AOP 在异步线程内重新解析数据范围。
- **跨模块只走 service / 事件，不跨模块查表**：
  - 给 IAM `UserDirectoryService` 增加只读目录接口：`displayNames(Collection<Long>)`、`deptNames(Collection<Long>)`、`existsDept(long)`、`listActiveUsers()`、`listActiveDepts()`（`UserBrief` / `DeptBrief` record）；CRM 的负责人/部门展示、负责人校验走这些方法。
  - CRM 发起审批通过 `WorkflowEngineService.start(InstanceStartRequest)`（`formKey` + `businessKey`）；审批结果通过 Spring `@EventListener` 监听 `WorkflowEvent`（`INSTANCE_APPROVED` / `INSTANCE_REJECTED` / `INSTANCE_CANCELED`）回写 CRM 表；不读取 workflow/form 的 Mapper/表。
  - `formKey` 绑定与校验由 workflow 的 `FormBindingGateway` 端口 + form 模块实现，CRM 不直接调用 form 模块；CRM 详情不读 `form_instance` 表。
- 未引入 Spring Cloud / XXL-JOB / 新前端依赖；`@DataScope` **只在 CRM 相关查询使用**（+ 既有 `/system/users` 列表），未扩散到其他管理列表。

目录（`backend/module-crm/src/main/java/com/enterprise/platform/crm/`）：

```
config/CrmModuleConfig, CrmAsyncConfig
controller/CrmCustomerController, CrmContactController, CrmOpportunityController,
           CrmFollowUpController, CrmJobController, CrmOptionsController
service/CrmCustomerService, CrmContactService, CrmOpportunityService, CrmFollowUpService,
        CrmApprovalService, CrmApprovalEventListener, CrmAsyncJobService,
        CrmExcelSupport, CrmSupport, CrmScopeSupport, CrmViews
entity/BaseCrmEntity + CrmCustomerEntity, CrmContactEntity, CrmOpportunityEntity, CrmFollowUpEntity,
       CrmCustomerTransferEntity, CrmOpportunityStageLogEntity, CrmOpportunityApprovalEntity,
       CrmAsyncJobEntity, CrmImportErrorEntity
mapper/*Mapper（BaseMapper；客户/商机编号唯一性计数为显式 SQL；任务 BLOB 不走 Mapper 映射）
dto/CrmDtos（所有请求/响应 record；Jakarta Validation；Long → String 全局序列化）
```

## 2. Flyway V10（`V10__crm_business.sql`；V1–V9 未改）

真实 MySQL：version=10 success=1（首次执行即成功）；`sys_permission` **128→132**、有效菜单 **134→140**；role1 权限 132 / 菜单 140。

- 复用 V3 / V5 的 4 张 CRM 表：`crm_customer`（含 `dept_id`，V5 加）、`crm_contact`、`crm_opportunity`、`crm_follow_up`。
- `ALTER crm_opportunity`：新增 `dept_id`（数据范围归属部门）、`discount_rate DECIMAL(5,2)`、`contract_no VARCHAR(64)`、`contract_amount DECIMAL(18,4)`、`approval_status VARCHAR(16)`、`approval_instance_id BIGINT`；新增 `idx_opportunity_dept(tenant_id, dept_id, status)`（单表命名索引不超过 6 个）。
- 新表（都带 `tenant_id, created_by, created_at, updated_by, updated_at, deleted, version`，无物理外键）：
  - `crm_customer_transfer`：`customer_id, transfer_type(ASSIGN/TRANSFER), from_owner_id, to_owner_id, from_dept_id, to_dept_id, reason`；`idx_transfer_customer`、`idx_transfer_to_owner`。
  - `crm_opportunity_stage_log`：`opportunity_id, from_stage, to_stage, from_status, to_status, remark, operator_id`；`idx_stage_log_opportunity`。
  - `crm_opportunity_approval`：`opportunity_id, instance_id, def_key, form_key, business_key, discount_rate, contract_no, contract_amount, status(RUNNING/APPROVED/REJECTED/CANCELED), remark`；`uk_opp_approval_instance(tenant_id, instance_id)`、`idx_opp_approval_opportunity`。
  - `crm_async_job`（统一导入/导出任务）：`job_type(CUSTOMER_IMPORT/CUSTOMER_EXPORT), status(PENDING/RUNNING/SUCCESS/FAILED), file_name, result_file_name, total_rows, processed_rows, success_rows, failed_rows, params_json, error_message, file_data LONGBLOB`；`idx_async_job_type`、`idx_async_job_status`。
  - `crm_import_error`：`job_id, row_no, field_name, message, raw_row`；`idx_import_error_job`。
- 新权限 4 个（`5129–5132`），授 `SUPER_ADMIN`（role_permission 129–132）：
  `crm:customer:import`、`crm:customer:transfer`、`crm:opportunity:stage`、`crm:opportunity:approval`。
- 新菜单 6 个（`1135–1140`），role_menu 135–140：
  - 1135 `商机看板` C `/crm/opportunity-board` → `crm/opportunity/board`（父 1081，权限 `crm:opportunity:list`）
  - 1136 `任务中心` C `/crm/job` → `crm/job/index`（父 1081，权限 `crm:customer:list`）
  - 1137 `导入` F（1082，`crm:customer:import`）、1138 `转移` F（1082，`crm:customer:transfer`）
  - 1139 `阶段流转` F（1092，`crm:opportunity:stage`）、1140 `发起审批` F（1092，`crm:opportunity:approval`）
- 新字典 6 个 type（16–21）+ 21 个 data（47–67）：`crm_customer_type`（1 企业/2 个人）、`crm_customer_source`（WEB 官网/REFERRAL 转介绍/EXHIBITION 展会/PHONE 电话/OTHER 其他）、`crm_follow_type`（PHONE 电话/WECHAT 微信/EMAIL 邮件/VISIT 拜访/OTHER 其他）、`crm_job_status`（PENDING/RUNNING/SUCCESS/FAILED）、`crm_customer_status`（1 正常/0 停用）、`crm_opportunity_status`（OPEN/WON/LOST）。
- V4 已有的 `crm_customer_level`（A/B/C）与 `crm_opportunity_stage`（LEAD/QUALIFIED/PROPOSAL/NEGOTIATION/WON/LOST）直接复用。
- `backend/admin-api/src/test/resources/test-schema.sql` 同步完整 CRM 表结构 + V10 表 + 22 个 crm 权限 + role1 授权（仅 H2 测试）。

## 3. 数据范围（`@DataScope`）

- `CrmCustomerService` 的 `list / get / exportViews / options / create / update / delete / assign / transfer / batchAssign / batchDelete / transfers` 与 `CrmOpportunityService` 的 `list / board / get / create / update / delete / moveStage` 都标注 `@DataScope`；联系人、跟进、审批的可见性检查也在标注方法内完成。
- 客户、商机的 Mapper 查询用 `DataScopeCriteria.apply(wrapper)`（既有语义）：ALL 无谓词；SELF `created_by = userId`；DEPT `dept_id = deptId`；DEPT_AND_CHILDREN / CUSTOM `dept_id IN (...)`；空范围 `1 = 0`。
- `crm_opportunity.dept_id` 由负责人部门推导（`UserDirectoryService.findUserDeptId(owner)`，无部门时回退客户部门）。客户分配/转移会同步该客户所有商机的 `owner_id` 与 `dept_id`。
- 联系人、跟进没有独立部门列：`CrmScopeSupport.applyCustomerScope(wrapper, "customer_id")` 用 **IN 子查询**（`SELECT id FROM crm_customer WHERE tenant_id=? AND deleted=0 AND <与 DataScopeCriteria 相同的谓词>`）把客户数据范围应用到子表；`ALL` 不附加条件、空范围 `1=0`。审批/详情对商的可见性检查复用同一 `DataScopeCriteria`。
- 所有接口都有 `@PreAuthorize` + 租户归属（MyBatis-Plus 租户拦截器 + 显式 `tenant_id` 条件）；跨租户按 id 读 → 404、列表不含；无权限 403、未认证 401。
- 保护：`requireVisible` 仅在 `@DataScope` 上下文内调用；`CrmScopeSupport` 在无上下文时 `1=0` 兜底。**未扩散**到非 CRM 查询。

## 4. 接口一览（全部 `Result`；写操作 `@AuditLog(module="crm")`）

### 4.1 客户 `/crm/customers`

| 方法/路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /crm/customers` | `crm:customer:list` | 高级筛选 + 排序 + 分页（详见 §5） |
| `GET /crm/customers/{id}` | `crm:customer:list` | 详情：`customer` + `contacts`(≤200) + `followUps`(最近 20) + `opportunities`(最近 20) + `transfers`(最近 50) |
| `POST /crm/customers` | `crm:customer:create` | `customerNo` 留空自动 `CUS-{id}`；负责人默认当前用户；部门默认负责人部门 |
| `PUT /crm/customers/{id}` | `crm:customer:update` | 不能通过 update 改负责人/部门（400 提示使用分配/转移接口）；`customerNo` 唯一（包含软删行） |
| `DELETE /crm/customers/{id}` | `crm:customer:delete` | 逻辑删除（记录仍可审计） |
| `POST /crm/customers/{id}/assign` | `crm:customer:assign` | body `{ownerId, deptId?, reason?}`；写 `crm_customer_transfer(ASSIGN)` |
| `POST /crm/customers/{id}/transfer` | `crm:customer:transfer` | 同上，类型 `TRANSFER`（通常带 deptId） |
| `GET /crm/customers/{id}/transfers` | `crm:customer:list` | 分配/转移历史倒序 |
| `POST /crm/customers/batch-assign` | `crm:customer:assign` | body `{ids(≤500), ownerId, deptId?, reason?}` → `{successCount, failures:[{id,message}]}` |
| `POST /crm/customers/batch-transfer` | `crm:customer:transfer` | 同上 |
| `POST /crm/customers/batch-delete` | `crm:customer:delete` | body `{ids}` → `{successCount, failures}` |
| `GET /crm/customers/import/template` | `crm:customer:import` | 返回 XLSX 字节（不包 Result）：`crm-customer-import-template.xlsx`，2 个 sheet（客户导入 / 填写说明） |
| `POST /crm/customers/import` | `crm:customer:import` | multipart `file`（仅 `.xlsx`，≤5MB）→ 创建异步任务，返回 `JobView` |
| `POST /crm/customers/export` | `crm:customer:export` | body = 与 list 相同的筛选/排序条件（不分页）→ 创建异步导出任务，返回 `JobView` |

补充：
- 创建校验：`customerLevel ∈ {A,B,C}`（也接受 重点客户/普通客户/潜力客户）、`customerSource ∈ 5 个值`、`customerType ∈ {1,2}`、`status ∈ {0,1}`；`ownerId` 必须是本租户启用用户，`deptId` 必须存在；空值归一。
- 更新/分配不修改 `customer_no` 唯一性逻辑；更新时显式传不同 `ownerId`/`deptId` 会被拒。
- 分配同负责人且同部门时是幂等 no-op（不写 history）；`deptId` 省略时默认取新负责人所属部门；`deptId` 显式给出时必须是存在的部门。
- 批量：逐条校验可见性，不可见 id 进 `failures` 不计成功；事务覆盖整批（可见项全部执行）。

### 4.2 联系人 `/crm/contacts`

| 方法/路径 | 权限 |
| --- | --- |
| `GET /crm/contacts`（keyword/customerId/isPrimary/page/size） | `crm:contact:list` |
| `GET /crm/contacts/{id}` | `crm:contact:list` |
| `POST /crm/contacts` | `crm:contact:create` |
| `PUT /crm/contacts/{id}` | `crm:contact:update` |
| `DELETE /crm/contacts/{id}` | `crm:contact:delete` |

- 新建/编辑需客户在当前用户数据范围内；不能把联系人切换到其它客户（400）。
- 一个客户仅一个主联系人：设 `isPrimary=1` 时同客户其他联系人被置 0（同事务）；男女/未知用既有 `gender` 字典（0/1/2）。

### 4.3 商机 `/crm/opportunities`

| 方法/路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /crm/opportunities` | `crm:opportunity:list` | 高级筛选 + 排序 + 分页（§5） |
| `GET /crm/opportunities/board` | `crm:opportunity:list` | 看板：`{stages[6]{stage,count,amountSum,items}, totalCount, totalAmount}`；筛选 keyword/ownerId/deptId/status/stage/limitPerStage(默认 50，1..200)；每列按最近更新取卡片；最多取 2000 行计算 |
| `GET /crm/opportunities/{id}` | `crm:opportunity:list` | `{opportunity, stageLogs(升序), approvals(倒序), followUps(最近20)}` |
| `POST /crm/opportunities` | `crm:opportunity:create` | 新建阶段不能是终态 WON/LOST；默认阶段 LEAD、赢单率按阶段默认值；编号留空 `OPP-{id}` |
| `PUT /crm/opportunities/{id}` | `crm:opportunity:update` | 不能换客户；不能通过 update 改阶段（400 提示用阶段接口）；可改负责人（部门随负责人部门同步） |
| `DELETE /crm/opportunities/{id}` | `crm:opportunity:delete` | 逻辑删除 |
| `POST /crm/opportunities/{id}/stage` | `crm:opportunity:stage` | `{stage, remark?, winRate?, expectedCloseAt?}`；见 §7 |
| `GET /crm/opportunities/{id}/approvals` | `crm:opportunity:list` | 审批记录列表 |
| `POST /crm/opportunities/{id}/approvals` | `crm:opportunity:approval` | 发起合同/折扣审批（§10） |

- 金额 `DECIMAL(18,4)`，币种 3 位（默认 CNY），赢单率 0–100；`winRate` 未传时按阶段默认（LEAD 10、QUALIFIED 30、PROPOSAL 50、NEGOTIATION 70、WON 100、LOST 0）。
- 新建商机的 `ownerId` 默认客户负责人；`dept_id` 取负责人部门（无部门回退客户部门）。
- 阶段流转：`LEAD → QUALIFIED → PROPOSAL → NEGOTIATION → WON/LOST`；终态（WON/LOST）不能再变更；`WON`/`LOST` 同步 `status`；每次流转写 `crm_opportunity_stage_log`（from/to stage+status、备注、操作人）；使用 `version` 条件更新防并发覆盖，冲突 400；转到终态后 `win_rate` 分别 100/0（可显式传 `winRate` 覆盖）。
- 审批通过/驳回/撤回后 `crm_opportunity.approval_status` 同步（§10）。

### 4.4 跟进 `/crm/followups`

| 方法/路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /crm/followups` | `crm:followup:list` | keyword（content/result）/customerId/opportunityId/followUserId/followType/createdStart/createdEnd/page/size |
| `GET /crm/followups/timeline?customerId&page&size` | `crm:followup:list` | 客户跟进时间线，`created_at DESC, id DESC` 倒序分页 |
| `GET /crm/followups/{id}` | `crm:followup:list` |
| `POST /crm/followups` | `crm:followup:create` |
| `PUT /crm/followups/{id}` | `crm:followup:update` |
| `DELETE /crm/followups/{id}` | `crm:followup:delete` |

- 跟进人默认当前用户（或传入的启用用户）；`contactId`/`opportunityId` 必须存在且属于该客户（400）。
- 新增跟进：`crm_customer.last_contact_at = now`；若带 `opportunityId` 与 `nextFollowAt`，同步 `crm_opportunity.next_follow_at`；更新时同理（有 nextFollowAt 时）；`followType` 缺省 PHONE，非法值 400。
- 跟进内容 ≤5000 字符，结果 ≤500；缺失客户/跟进人可见性按数据范围 404。

### 4.5 异步任务 `/crm/jobs`

| 方法/路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /crm/jobs?page&size&jobType&status` | `hasAnyAuthority(crm:customer:import, crm:customer:export)` | 任务列表（不含 BLOB），`created_at DESC, id DESC`；`jobType ∈ {CUSTOMER_IMPORT, CUSTOMER_EXPORT}`、`status ∈ 4 态` 非法 400 |
| `GET /crm/jobs/{id}` | 同上 | 任务详情含 `progress`（0–100，SUCCESS 固定 100；否则 processed/total 向下取整） |
| `GET /crm/jobs/{id}/errors?page&size` | 同上 | 导入错误明细分页（按 row_no 升序） |
| `GET /crm/jobs/{id}/download` | `crm:customer:export` | 仅 CUSTOMER_EXPORT + SUCCESS；返回 XLSX（`Content-Disposition: attachment; filename="crm-customers-{id}.xlsx"`，`Cache-Control: no-store`） |

- 选项接口：`GET /crm/options/customers?keyword=`（可见客户 ≤200）、`GET /crm/options/users`、`GET /crm/options/depts`、`GET /crm/options/user-dept` → `hasAnyAuthority(任一 CRM list 权限)`；用 `UserDirectoryService` 的启用用户/部门，避免 CRM 角色依赖 `system:user:list`。
- 所有 `/crm/**` 响应均为 `Result`（二进制端点除外）；`@AuditLog` 覆盖：customer-create/update/delete/assign/transfer/batch-assign/batch-transfer/batch-delete/import/export、contact-create/update/delete、opportunity-create/update/delete/stage-move/approval-submit、followup-create/update/delete（module=`crm`）。

## 5. 高级筛选与排序

- 客户 `CustomerFilter`：`keyword`（名称/编号/简称/电话，`LIKE`）、`ownerId`、`deptId`、`customerLevel`、`customerType`、`industry`（like）、`customerSource`、`status`、`createdStart/createdEnd`、`lastContactStart/lastContactEnd`、`sortBy`、`sortOrder`、`page`、`size`（≤100）。
  - 时间参数接受 `yyyy-MM-dd HH:mm:ss` / ISO / `yyyy-MM-dd`；date-only 结束日期包含当天整天（`< end+1d`）；非法格式 400。
  - 排序白名单：`createdAt`、`updatedAt`、`lastContactAt`、`customerName`、`customerLevel`、`ownerId`；asc/desc；未知字段 400；默认 `created_at DESC, id DESC`。
- 商机 `OpportunityFilter`：`keyword`（名称/编号）、`customerId`、`stage`、`status`、`ownerId`、`deptId`、`expectedCloseStart/End`、`amountMin/amountMax`、`createdStart/End`、`sortBy`、`sortOrder`、`page`、`size`。
  - 排序白名单：`amount`、`expectedCloseAt`、`createdAt`、`updatedAt`、`winRate`、`stage`、`opportunityName`。
- 查询参数通过 `@ModelAttribute` record 绑定；非法枚举值（级别/阶段/来源/状态）在 service 归一化时返回 400 且消息明确。
- 列表响应 `PageResult{list,total,page,size}`；行数据均已填充 `ownerName/deptName/customerName/...`（批量 `displayNames`/`deptNames`，不 N+1）。

## 6. 异步客户导入

- 提交时同步校验：非空、≤5MB、文件名必须以 `.xlsx` 结尾（做大小写不敏感；`.csv` 等立即 400）；合法后写 `crm_async_job(CUSTOMER_IMPORT, PENDING, file_name, file_data)` 并异步执行，立即返回 `JobView`。
- **模板** `GET /crm/customers/import/template` 的列（第 1 行，12 列）：
  `客户名称 | 客户编号 | 客户类型 | 所属行业 | 客户级别 | 客户来源 | 联系电话 | 邮箱 | 网站 | 联系地址 | 负责人ID | 备注`（另有「填写说明」sheet）。
- 解析 `openpyxl` 不参与——后端用 POI `WorkbookFactory` 读第一个 sheet；表头按名称匹配（≥ 必需列「客户名称」；缺列 → 任务 FAILED，error_message 含“缺少必需列”/“导入模板不正确”）。空行跳过；无数据行 → FAILED。
- 逐行校验（出错记录到 `crm_import_error` 并跳过该行，不影响其它行）：
  - 客户名称：必填，≤255；
  - 客户编号：≤64，文件内重复或与 DB 已有（含软删）重复 → 错误；留空自动 `CUS-{id}`；
  - 客户类型：企业/个人 或 1/2（默认企业）；客户级别 A/B/C 或中文标签；客户来源 5 个值或中文标签；非法 → 错误；
  - 电话 ≤32、邮箱格式（简单 `^[^@\s]+@[^@\s]+\.[^@\s]+$`）≤128、网站 ≤255、地址 ≤500、备注 ≤1000；
  - 负责人ID：正整数且本租户启用用户；留空默认当前导入人。
- 处理过程通过 `UpdateWrapper` 每行更新任务：`total_rows`（启动时）、`processed_rows/success_rows/failed_rows/progress`；结束 `status=SUCCESS`（即使有失败行：`failed_rows>0` 代表部分成功）或异常 `FAILED + error_message`（任务级错误 ≤1000）。
- 任务状态：`PENDING → RUNNING → SUCCESS | FAILED`；`progress` 由 `CrmViews.job()` 计算；任务错误明细 `row_no` 为含表头的 Excel 行号（数据首行为第 2 行）。
- 异步线程：捕获 `TenantContext.Snapshot` → `TenantContext.runWith`；`file_data` 的 BLOB 读取走 `JdbcTemplate`（H2 BLOB 的 MyBatis 自动映射不可靠）；逐行调用 `CrmCustomerService.create`（单独事务/`@DataScope` 重解析），单行失败不影响其余行。
- 测试环境证明：120 行导入的轮询快照可见 RUNNING 中间进度（如 1%…）；`sawIntermediate=true`（最终 E2E 证据）。

## 7. 异步客户导出

- `POST /crm/customers/export` body 为与 list 相同的筛选/排序 JSON（`page/size` 忽略），写 `CUSTOMER_EXPORT` 任务；初始 `params_json` 保存条件。
- 异步执行：`CrmCustomerService.exportViews(filter)`（`@DataScope`，最多 50000 行）→ `SXSSFWorkbook` 写 17 列：
  `客户编号, 客户名称, 客户简称, 客户类型, 所属行业, 客户级别, 客户来源, 联系电话, 邮箱, 网站, 联系地址, 负责人, 部门, 状态, 最后联系时间, 备注, 创建时间`；
  客户类型/级别/来源/状态用中文标签；时间 `yyyy-MM-dd HH:mm:ss`。导出空结果也会生成只有表头的文件（SUCCESS）。
- `file_data` 写回 LONGBLOB + `result_file_name=crm-customers-{jobId}.xlsx`；`download` 接口只允许 `crm:customer:export` 且要求 SUCCESS；导出文件同样不经过文件中心（Stage 10 范围内自包含任务结果）。
- 进度每 50 行更新；最终 `processed=total, success=total, failed=0, progress=100`。
- 权限：`/crm/jobs/**` 需要 import 或 export 任一权限；下载仅 export；只读客户角色不能列任务/模板/导出（403）。`import-only` 可用模板/任务但下载导出文件 403。
- `GET /crm/jobs` 列表不返回 BLOB（`CrmAsyncJobEntity.fileData` 标 `@TableField(select=false)`）；所有 job 查询都带 tenant 条件。

## 8. 客户分配 / 转移与批量

- `AssignRequest{ownerId(必填,>0), deptId?, reason≤255}`；`resolveTarget`：目标 owner 必须是本租户启用用户（`UserDirectoryService.existsActiveUser`）；`deptId` 缺省 = 目标 owner 的部门（无部门回退旧部门），显式 `deptId` 必须存在（400）。
- `applyTransfer`（同事务）：写 `crm_customer_transfer`（type、from/to owner/dept、reason）→ 更新客户 `owner_id/dept_id`（`version` 乐观锁）→ 同步该客户所有未删除商机的 `owner_id/dept_id`（`version+1`）。同 owner+同 dept no-op。
- 单条 `assign`=(`crm:customer:assign`)，`transfer`=(`crm:customer:transfer`)；批量 `batch-assign` / `batch-transfer` / `batch-delete` 按 id 逐条校验范围，返回 `{successCount, failures:[{id,message}]}`；不可见 id 返回“客户不存在或无权访问”，不泄露跨租户存在性；批量上限 500。
- 详情 `transfers` 包含 from/to 名称、reason、操作人名称、时间；`@AuditLog` 记录 assign/transfer/batch 操作。

## 9. 商机看板与前端的拖拽

- 后端看板：`GET /crm/opportunities/board` 返回按 `CrmSupport.STAGES` 固定顺序（LEAD、QUALIFIED、PROPOSAL、NEGOTIATION、WON、LOST）的 6 个分组，每组 `{stage,count,amountSum,items}` 与全局 `totalCount/totalAmount`；`amountSum` 为 BigDecimal。
- 前端 `views/crm/opportunity/board.vue`：6 列看板，卡片 `draggable`（只有 `canMove = auth.hasPerm('crm:opportunity:stage')` 且状态 OPEN 可拖）；`dragstart` 记 id，列 `dragover/drop` → 调 `moveOpportunityStage(id, {stage, remark:'看板拖拽流转'})` → 成功 toast + `loadBoard()` 重新请求。
- 拖拽使用原生 HTML5 DnD（无需新依赖）；UI 验收用 Playwright `dragTo` 真拖拽（`nativeDrag=true`）：LEAD→QUALIFIED 后 winRate=30、status OPEN；QUALIFIED→WON 后 winRate=100、status WON；阶段日志 2 条。无 `crm:opportunity:stage` 权限时卡片 `draggable=false` 且 drop 被忽略。
- 前端「阶段」dialog 也可选目标阶段/可选赢单率/说明；终态再流转 400 由后端返回并显示错误 toast。

## 10. 与审批流（合同/折扣）联动

- 发起：`POST /crm/opportunities/{id}/approvals`（`crm:opportunity:approval`，`@AuditLog`）body `ApprovalSubmitRequest`：
  `{defKey, formKey, formVersion?, discountRate?, contractNo?, contractAmount?, remark?, formData?}`。
- 校验：商机必须可见、`status=OPEN`（已赢单/输单不可发起）、同一商机不能有 RUNNING 审批（400“已有审批中…”）；`defKey` 必须为 ACTIVE 流程、`formKey` 必须为 ACTIVE 表单（workflow 既有规则）。
- 组装：标准 `formData` 键 = `opportunityId, opportunityName, customerId, customerName, amount, discountRate, contractNo, contractAmount, remark`；`request.formData` 可覆盖/追加（例如 `{"approverId":"1"}` 供 `FORM_FIELD` 审批人）；`variables` = `opportunityId, customerId, ownerId, deptId, amount, discountRate` 供工作流条件/审批人（`$form.*` 读取的是合并后的表单数据）。
- 调用 `WorkflowEngineService.start(new InstanceStartRequest(defKey, businessKey, "CRM_OPPORTUNITY", title, formData, variables, formKey, formVersion))`；`businessKey = "CRM-OPP-{opportunityId}-{snowflake}"`；`title = "商机审批：{opportunityName}"`（≤255）。成功返回后写 `crm_opportunity_approval`（instance_id/def_key/form_key/business_key/discount/contract/status）并把 `approval_status`、`approval_instance_id`、`discount_rate`、`contract_no`、`contract_amount` 回写商机。
- 表单引擎校验失败时 workflow 抛出的 `表单校验失败：...` 400 原样返回，事务回滚（不留 approval 行 / workflow 实例）；UI 用 `formData` JSON 文本输入附加字段。
- 回写：`CrmApprovalEventListener` `@EventListener(WorkflowEvent)`，仅处理 `businessKey` 以 `CRM-OPP-` 开头的实例事件：
  `INSTANCE_APPROVED → APPROVED`、`INSTANCE_REJECTED → REJECTED`、`INSTANCE_CANCELED → CANCELED`；更新 `crm_opportunity_approval.status`；当 `crm_opportunity.approval_instance_id = event.instanceId` 时同步 `crm_opportunity.approval_status`。监听器为同步轻量操作；异常捕获记录 warn 不破坏 workflow 事务。
- 审批的正常流转（通过/驳回）仍使用 workflow 的待办接口（`workflow:task:approve`/`reject`）；CRM 不重复实现审批动作。`GET /crm/opportunities/{id}/approvals` 或详情 `approvals` 可查历史。
- 验收：`$form.discountRate > 20` 条件网关按值分流（15 → 普通审批节点，35 → 高折扣节点）；`FORM_FIELD approverId` 解析到 admin；通过/驳回回写 APPROVED/REJECTED；缺 `contractNo` 400 `表单校验失败：合同编号不能为空`。

## 11. 前端交付

- `types/crm.ts`、`api/crm.ts`；`views/crm/useCrmOptions.ts`（用户/部门选择器共享数据，一次 in-flight 请求）。
- `views/crm/customer/index.vue`：SearchForm（关键字/负责人/级别/来源/状态 + 展开：类型/行业/部门/创建时间/最后联系）、ProTable（列设置/密度/分页/排序/多选）、新增/编辑 dialog、分配/转移 dialog（不预填旧部门，默认新负责人部门）、批量分配/转移/删除、导入 dialog（模板下载 + 文件选择）、导出、详情抽屉（基本信息/联系人/商机/分配转移历史/跟进时间线 + 快速新增跟进）。
- `views/crm/contact/index.vue`：客户/关键字/主联系人筛选；CRUD dialog（客户选择、性别 DictSelect、主联系人 switch）。
- `views/crm/followup/index.vue`：关键字/客户/跟进方式/时间范围；CRUD dialog（客户自动带出联系人；跟进内容/下次跟进/结果）。
- `views/crm/opportunity/index.vue`：高级筛选（阶段/状态/负责人/客户/预计成交/金额区间/部门/时间）、CRUD dialog、阶段流转 dialog、审批发起 dialog（defKey/formKey/版本/折扣/合同/附加表单字段 JSON）、详情抽屉（阶段时间线/审批记录/跟进）、看板入口。
- `views/crm/opportunity/board.vue`：6 列看板 + 筛选 + 原生拖动；无权限提示。
- `views/crm/job/index.vue`：当前任务进度卡（`?jobId=`，进度条/状态/处理数/错误明细/下载）、任务筛选列表（类型/状态）、错误明细 dialog（分页）、下载；PENDING/RUNNING 时 1.2s 轮询刷新。
- 复用：`ProTable`、`SearchForm`、`DictSelect`、`DictTag`、`ConfirmDelete`、`el-dialog/el-drawer/el-descriptions/el-timeline/el-progress`、`v-auth`、`notifySuccess`、`saveBlob`、`formatDateTime`、字典（`crm_*` + `workflow_status` + `gender`）。**无新前端依赖**。
- 路由来自 `/auth/me` 动态菜单：1135 `/crm/opportunity-board`、1136 `/crm/job` 为新增菜单页；其余是既有 1082/1088/1092/1096 页面（`crm/customer/index`、`crm/contact/index`、`crm/opportunity/index`、`crm/followup/index`）。
- 前端测试：新增 `views/crm/__tests__/CustomerView.spec.ts`（3）、`OpportunityBoard.spec.ts`（3）、`JobCenter.spec.ts`（3）→ 前端 **18 files / 79 tests**（基线 15/70）。

## 12. 测试

- 后端 `Stage10CrmIntegrationTests`（H2 + MockMvc + 真实异步任务）7 项：
  1. `customerCrudAdvancedFiltersAuditAndTenantIsolation`：创建/筛选（keyword/level/source/status/industry/ownerId/时间）/排序/分页/详情/更新/删除；重复编号/非法级别/非法排序/坏时间 400；异步 `@AuditLog` 验证；跨租户不可见 + 404。
  2. `dataScopeDiffersForCustomerAndOpportunityLists`：DEPT / SELF 在客户与商机列表的差异、越权按 id 404、自己创建可见、ALL 全量、无权限 403、跨租户。
  3. `assignmentTransferHistoryAndBatchOperations`：分配/转移历史（ASSIGN/TRANSFER）、商机 owner/dept 同步、批量分配/删除、bad owner 400、只读角色 403。
  4. `contactsFollowUpTimelineAndSideEffects`：联系人 CRUD/主联系人唯一/不可换客户、跟进 CRUD、倒序时间线、客户 lastContactAt、商机 nextFollowAt、非法关系 400。
  5. `opportunityKanbanStageMoveFiltersAndPermissions`：board 分组计数/金额、LEAD→QUALIFIED→WON、终态拒绝、阶段日志、更新接口不可改阶段、金额/关键词筛选/金额排序、无 stage 权限 403。
  6. `asyncImportExportProgressErrorDetailsAndPermissions`：模板下载、multipart 导入（2 成功 5 失败 + 5 条错误行）、导入客户回读、导出下载解析 xlsx、任务列表/过滤、坏文件/缺表头 FAILED、CSV 400、只读/仅导入权限的 403。
  7. `opportunityApprovalLinkageWithWorkflowAndFormEngine`：表单+流程发布、审批发起（formKey+businessKey）、RUNNING、审批字段回写、FORM_FIELD 审批人、通过回写 APPROVED、缺必填 400 且不留审批、二次审批 RUNNING/忙碌校验、驳回回写 REJECTED、审批权限区分。
  → 后端 **102 tests / 0 failures / 0 errors**（基线 95 + 7）。
- 真实环境 API E2E：**75/75**（RID `1LTH7O`，`docs/evidence/stage10/e2e-summary.json`）。
- 真实环境 Playwright UI smoke：**27/27**（RID `1LXANX`，18 张 PNG，`ui-summary.json`；pageerror=0、5xx=0）。
- 门禁：`mvn -B -ntp spotless:check test`；`pnpm lint` / `format:check` / `test` / `build`。

## 13. 已知边界（Stage 10 范围内）

- 跟进/联系人没有独立负责人列，数据范围通过“所属客户可见”判定；对跨用户协作的记录，可见性取决于客户的数据范围，不按跟进创建人再细分。
- 跟进时间线只有倒序分页与关键字/方式过滤，不做按月聚合与导出。
- 导入仅 `.xlsx`（POI 读取第一个 sheet）；不支持更新已有客户、导入联系人/商机；导出上限 50000 行，结果存 LONGBLOB（不做断点续传）；同一时刻仅 1 个审批 RUNNING 的检查是普通查询（高并发下可能两个同时通过，缺少唯一部分索引），并发控制沿用 workflow 实例锁。
- 审批字段 `discount_rate / contract_no / contract_amount` 为最近一次申请的冗余值；历史全部在 `crm_opportunity_approval` 中。`approval_status` 在审批撤回后是 CANCELED（商机本身仍 OPEN 可再次发起）。
- 分配/转移/批量操作在单事务内；若中途某个可见行乐观锁冲突，整批回滚（前端会收到 400 错误并需重试）。批量返回是“全量执行后汇总”，不是部分提交。
- 看板单次最多取 2000 行用于聚合，每列仅返回最多 `limitPerStage` 张卡片（count/amountSum 来自全部命中行）；`amountSum` 按全部命中行计算。
- 看板拖拽用原生 HTML5 DnD，移动端触摸不支持拖拽；键盘无障碍操作未实现（可通过「阶段」dialog 完成）。
- 导入任务/导出文件不走文件中心 `sys_file`，因此不能复用文件回收站/签名 URL；任务记录逻辑删除/清理未提供 API（仅列表/详情/错误/下载）。
- `@DataScope` 仍仅用于 CRM（`crm_customer`/`crm_opportunity` 及其子表）与既有 `/system/users` 列表；其他 Stage 7–9 管理列表不变。
