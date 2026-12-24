# Stage 10 验收报告 · CRM 业务模块（module-crm）

> 日期：2026-12-24（Asia/Shanghai）
> 验收对象：Stage 10 · CRM 业务模块 —— 客户 / 联系人 / 商机 / 跟进、数据权限、客户分配/转移、批量、跟进时间线、商机看板拖拽、高级筛选、异步导入导出（进度 + 错误明细）、审批流（合同/折扣）联动、前端页面/看板/详情、集成测试。
> 设计 / schema / 接口 / 组件：[docs/stage10-crm.md](./stage10-crm.md)；权限矩阵：[docs/permission-matrix.md](./permission-matrix.md) §12。

## 0. 结论

- 功能：`module-crm` 完成 **客户 / 联系人 / 商机 / 跟进 CRUD（数据权限 + 审计）**；客户分配/转移（历史表 + 商机责任人/部门同步）与批量操作；**跟进时间线**（倒序分页 + 客户最后联系/商机下次跟进副作用）；**商机阶段流转与看板**（6 阶段分组计数/金额、拖拽更新、阶段日志、终态保护）；**高级筛选 + 排序 + 分页**；**异步客户导入导出**（模板、逐行校验、进度、错误明细、xlsx 下载）；**与审批流/表单引擎联动**（formKey + businessKey 发起合同/折扣审批，`$form.*` 条件、`FORM_FIELD` 审批人、APPROVED/REJECTED/CANCELED 回写）；前端客户/联系人/商机/跟进/看板/任务中心页面并复用 ProTable / SearchForm / DictSelect / DictTag / ConfirmDelete / `@AuditLog` / 通知；V10 迁移、新权限/菜单/字典与文档同步。
- **验收：PASS（F 1–7 全部通过）；FAIL 最小修复清单：无。**
  - 真实环境 API E2E：**75/75 checks**，RID `1LTH7O`（`docs/evidence/stage10/e2e-summary.json`）。
  - 真实环境 Playwright UI smoke：**27/27 checks**，RID `1LXANX`，**18 张截图**（`ui-summary.json` / `docs/evidence/stage10/01…18*.png`）；pageerror=0、5xx=0。
  - 后端门禁：`mvn -B -ntp spotless:check test` → **102 tests / 0 failures / 0 errors**（95 基线 + 7 新增 `Stage10CrmIntegrationTests`）。
  - 前端门禁：`pnpm test` → **18 files / 79 tests**（15 files / 70 基线 + 3 文件 / 9 新增）；`pnpm lint` / `pnpm format:check` / `pnpm build` 全绿。

## 1. 验收项逐项结果（F）

| # | 验收项（STAGES §Stage 10） | 结果 | 证据（API E2E + UI smoke） |
| --- | --- | --- | --- |
| 1 | **数据范围不同** | **PASS** | API：部门 A/B；`S10_*_DEPT` 角色 dataScope=2 用户的客户/商机列表只看到本部门 1 条（管理员可见 3 条商机/3 客户）；`S10_*_SELF` dataScope=4 用户只看到自己创建的客户/商机，按 id 读他人数据 404；ALL 管理员全量；只有 `crm:customer:list` 的角色可看客户但 POST 客户 403、列表商机 403；无 crm 权限用户列表 403；在 MySQL 写入 tenant_id=2 的 `crm_customer` 行后管理员列表仍 3 条且按 id 读 404。后端集成测试 `dataScopeDiffersForCustomerAndOpportunityLists` 同样覆盖（DEPT/SELF/ALL、越权 404、子表范围）。 |
| 2 | **审计记录** | **PASS** | API：动作 `customer-create/update/assign/transfer/batch-assign/batch-delete/contact-create/followup-create` 的 `sys_audit_log(module='crm')` 行数相对本次运行前增加（异步 recorder 轮询验证）；`auditBefore→auditAfter` 增加；抽查 `customer-create` 的 `success=1`、`request_uri=/crm/customers`；`@AuditLog` 共覆盖客户 10、联系人 3、商机 5、跟进 3 类写动作。后端集成第 1 项也断言 customer-create/update/delete 的 crm 审计记录。 |
| 3 | **拖拽更新** | **PASS** | API：`POST /crm/opportunities/{id}/stage` LEAD→QUALIFIED（winRate 30、status OPEN）→WON（winRate 100、status WON），阶段日志 2 条、操作人正确；终态再流转 400；新建终态 400；PUT 改阶段 400（提示用阶段接口）；看板前后 LEAD 4→3、WON 0→1（金额 10000）。UI：真实 Chromium 上 Playwright `dragTo` 原生 HTML5 拖拽（`nativeDrag=true`）卡片 LEAD→QUALIFIED（winRate 30）→QUALIFIED→WON（winRate 100、日志 2 条含“看板拖拽流转”）；无 `crm:opportunity:stage` 权限卡片不可拖/忽略。 |
| 4 | **导入成功 + 错误明细** | **PASS** | API：下载模板（xlsx，表头 12 列含 `客户名称` + 说明 sheet）；上传 7 行 xlsx → job SUCCESS：total 7 / processed 7 / success 2 / failed 5 / progress 100；2 条导入客户可按关键字查到且 `customerType=2, level=B, source=REFERRAL, customerNo=CUS-…`；`/crm/jobs/{id}/errors` 5 行：Excel 行号 3–7、字段名与消息分别包含 `客户名称不能为空`(3) / `客户编号已存在`(4) / `邮箱格式不正确`(5) / `客户级别不合法`(6) / `负责人不存在或未启用`(7)，`fieldName=客户编号` 且有 `rawRow` 摘要；坏 xlsx → FAILED + “无法解析 Excel”；缺必需列表头 → FAILED + “缺少必需列”；`.csv` → 400。UI：导入 dialog 选文件→跳任务中心→当前任务显示“已完成/处理 3/3/成功 1/失败 2”→错误明细 dialog 显示行号/字段/错误说明/原始行摘要（截图 05–07）。 |
| 5 | **异步导进度** | **PASS** | API：120 行大导入 → 轮询快照 63 个，`RUNNING` 中间进度可见（0%→1%→3%→5%→…→97%→SUCCESS，`sawIntermediate=true`），最终 total 120 / processed 120 / success 120 / failed 0 / progress 100；导出 job 同样异步：totalRows=当前 TAG 客户数、successRows=total、progress=100，下载 xlsx 行数=total+1 且含导入/现有/UI 客户。UI：任务中心当前任务卡片含进度条、`处理 3 / 3 · 成功 1 · 失败 2`，PENDING/RUNNING 时 1.2s 轮询；导入完成 UI 截图 06。 |
| 6 | **审批流转** | **PASS** | API：发布 form（discountRate/contractNo/contractAmount/reason/approverId）+ workflow（START→CONDITION `$form.discountRate > 20`→highDiscount/normal→END，审批人 `FORM_FIELD approverId`）。`POST /crm/opportunities/{id}/approvals`（formKey+businessKey `CRM-OPP-{id}-{snowflake}`）→ RUNNING；商机回写 approvalStatus RUNNING、approvalInstanceId、discountRate 15、contractNo、contractAmount；workflow 实例 businessType=CRM_OPPORTUNITY、formKey、formSchema 4 字段、按折扣 15 进入 normal 节点；`FORM_FIELD` pending task 指派给 admin（assigneeType=FORM_FIELD）；通过→CRM 审批行+商机 APPROVED、workflow APPROVED；缺 contractNo→400 `表单校验失败：合同编号不能为空` 且不新增审批；二次 35 折扣 → RUNNING→highDiscount 分支；RUNNING 期间重复提交 400 “已有审批中”；驳回→REJECTED 且两条审批记录可见（APPROVED+REJECTED）；`crm:opportunity:list` only 用户可看审批但发起 403。UI：商机行“审批”dialog 填 defKey/formKey/折扣/合同/附加 formData JSON→发起成功；API 审批通过后刷新列表显示“已通过”标签（截图 14/15）；详情抽屉显示阶段日志、审批记录、跟进。 |
| 7 | **复用通用组件** | **PASS** | UI：客户/联系人/商机/跟进页使用 `SearchForm + ProTable`（列设置/密度/分页/排序/多选）+ `DictSelect`/`DictTag`（crm_* + gender + workflow_status）+ `ConfirmDelete` + `v-auth` + `notifySuccess` + `formatDateTime`；详情用 el-drawer/el-descriptions/el-timeline/el-table；任务中心用 el-progress / el-pagination；代码/页面证据 `frontend/src/views/crm/**`、`docs/evidence/stage10/*.png`；未引入新前端依赖。同事无关系：`@AuditLog` + 通知照旧，不新增通知/文件依赖。 |

**总体：PASS。FAIL 最小修复清单：无。**（验收中发现并修复的缺陷见 §5。）

## 2. 用例清单

### 2.1 后端新增 7（总 102）

`Stage10CrmIntegrationTests`（H2 + 真实 MockMvc + Spring 事务 + 真实异步任务线程池）：

1. `customerCrudAdvancedFiltersAuditAndTenantIsolation` —— 创建/筛选（keyword/level/source/status/industry/ownerId + 时间范围）/排序/分页/详情/更新/删除；重复编号/非法级别/非法排序/坏时间 400；异步 `@AuditLog` 断言；跨租户不可见 + 404。
2. `dataScopeDiffersForCustomerAndOpportunityLists` —— DEPT/SELF/ALL 在客户与商机列表的差异；越权按 id 404；自己创建可见；无权限 403；跨租户行不可见。
3. `assignmentTransferHistoryAndBatchOperations` —— 分配/转移历史（ASSIGN/TRANSFER）、商机 owner/dept 同步、批量分配/批量删除 + 失败明细、bad owner 400、只读角色 403。
4. `contactsFollowUpTimelineAndSideEffects` —— 联系人 CRUD/主联系人唯一/不可换客户；跟进 CRUD、倒序分页时间线、`lastContactAt`、`nextFollowAt` 同步、非法关系 400。
5. `opportunityKanbanStageMoveFiltersAndPermissions` —— 看板分组计数/金额、LEAD→QUALIFIED→WON、终态拒绝、阶段日志、PUT 不能改阶段、金额/关键词筛选/排序、无 stage 权限 403。
6. `asyncImportExportProgressErrorDetailsAndPermissions` —— 模板、multipart 导入（2 成功 5 失败，5 条错误行）、导入回读、导出下载解析 xlsx、任务列表/过滤、坏文件/缺表头 FAILED、CSV 400、只读/仅导入权限 403。
7. `opportunityApprovalLinkageWithWorkflowAndFormEngine` —— 表单+流程发布、审批发起（formKey+businessKey）、RUNNING、审批字段回写、FORM_FIELD 审批人、通过回写 APPROVED、缺必填 400 且不留审批、忙碌校验、驳回回写 REJECTED、审批权限区分、$form 条件分支。

### 2.2 前端新增 3 文件 / 9（总 18 / 79）

- `src/views/crm/__tests__/CustomerView.spec.ts`（3）：列表加载与关键字查询传参；新增客户 dialog 提交（trimmed payload）；选择 xlsx 文件导入 → 调 `importCustomers` 并跳 `/crm/job?jobId`。
- `src/views/crm/__tests__/OpportunityBoard.spec.ts`（3）：6 阶段列/计数/可拖卡片；HTML5 dragstart→dragover→drop 调 `moveOpportunityStage('o1', {stage:'QUALIFIED', remark:'看板拖拽流转'})` 并刷新；筛选关键字；无 `crm:opportunity:stage` 权限时 `draggable=false` 且 drop 不调接口。
- `src/views/crm/__tests__/JobCenter.spec.ts`（3）：当前任务进度/处理数 + 任务列表；打开错误明细 dialog 并显示行号/消息/原始行；成功导出任务下载 `downloadCrmJob` → `saveBlob(..., 'crm-customers-j2.xlsx')`。

### 2.3 真实环境验收

- API E2E 脚本（临时 `/tmp/s10-e2e-acceptance.cjs`，75 checks）：setup（V10/列/表/权限/菜单/字典/权限数）+ F1 数据范围/权限/跨租户 + F2 审计/分配转移/批量/联系人/跟进 + F3 看板/阶段 + F4/F5 导入导出/错误明细/进度 + F6 审批联动。
- UI smoke 脚本（临时 `/tmp/s10-ui-smoke.cjs`，27 checks）：客户列表/新增/分配/详情/快速跟进；导入→任务中心→错误明细；导出→下载；商机新增→看板拖拽→审批发起→通过回写→详情；联系人/跟进/任务中心页面；18 张截图。

## 3. 关键实现与约束核对

| 约束 | 核对 |
| --- | --- |
| V1–V9 不可改 | `git diff main -- V1…V9.sql` 为空；真实 MySQL Flyway 9→10 success=1（日志 `Migrating schema … to version "10 - crm business"`、`Successfully applied 1 migration … now at version v10`）。 |
| 新 DDL 只写 V10+ | `V10__crm_business.sql`：ALTER `crm_opportunity`（6 列 + 1 索引）、新表 5 张（transfer / stage_log / approval / async_job / import_error）、新权限 4、菜单 6、role 授权、字典 type 6 + data 21。V1–V9 文件未改。 |
| 不引 Spring Cloud / XXL-JOB / 新前端依赖 | 无新中间件；无新前端 package。后端新增 `module-crm` 依赖 `poi-ooxml 5.4.1`（版本与 IAM 已用相同）；异步用 JDK virtual-thread executor。 |
| 模块间只走 service/事件 | CRM 通过 `UserDirectoryService` 读取用户/部门；通过 `WorkflowEngineService.start` 发起审批并 `@EventListener WorkflowEvent` 回写；不跨模块查表/不直接引用 form 表；workflow/form 模块未因 CRM 改动（除 IAM 只读目录方法与 common 审计忽略 MultipartFile）。 |
| 不扩散 `@DataScope` | `git grep @DataScope`：仅 `iam/rbac/UserAdminService`（既有 `/system/users`）、`iam/datascope` 定义、`admin/test/DataScopeDemoService`（demo）、`module-crm` 的客户/商机/联系人/跟进/审批服务。非 CRM 管理列表未加注解。 |
| 权限 + 租户 | 所有 `/crm/**` 接口 `@PreAuthorize`（22 个 crm 权限）+ 显式 tenant 条件/租户拦截器；跨租户按 id 404；无权限 403；未认证 401；写操作 `@AuditLog(module="crm")`。 |
| 复用 | ProTable/SearchForm/DictSelect/DictTag/ConfirmDelete/v-auth/`@AuditLog`/通知约定；FormRenderer 不直接嵌入 CRM 审批（审批表单由 workflow 待办页渲染，CRM 提交时由表单引擎校验）；未新增重复组件。 |
| 审批流联动 | `POST /crm/opportunities/{id}/approvals` 必传 `formKey`；`businessKey=CRM-OPP-{oppId}-{snowflake}`；`businessType=CRM_OPPORTUNITY`；`$form.discountRate > 20` 条件分支与 `FORM_FIELD approverId` 在真实 E2E/集成测试均通过；审批通过/驳回/撤回由 `WorkflowEvent` 监听回写。 |
| 页面与路由 | `/auth/me` 动态菜单：1135 商机看板 `/crm/opportunity-board`、1136 任务中心 `/crm/job` 新页面；1082/1088/1092/1096 原菜单的 `componentPath` 对应新前端页（`crm/customer/index` 等）；未新增前端静态路由。 |

## 4. 真实验收门禁

| 门禁 | 结果 |
| --- | --- |
| 后端 `mvn -B -ntp spotless:check test`（backend/） | **102 tests / 0 failures / 0 errors / BUILD SUCCESS**（95 基线 + `Stage10CrmIntegrationTests` 7） |
| 前端 `pnpm lint` | 通过（0 errors/0 warnings） |
| 前端 `pnpm format:check` | 通过（All matched files use Prettier code style） |
| 前端 `pnpm test` | **18 files / 79 tests passed**（原 15/70 + `CustomerView` 3 + `OpportunityBoard` 3 + `JobCenter` 3） |
| 前端 `pnpm build`（vue-tsc + vite build） | 通过 |
| Flyway 真实 MySQL | version 10 success=1（首次执行成功）；`sys_permission` 132、有效菜单 140、role1 权限 132 / 菜单 140、crm 权限 22、新菜单 1135–1140、字典 6 个 crm_* 新类型 |

> 运行时需 `JAVA_HOME` 指向 JDK 21+（本机 JDK 25；Maven 默认 Java 8 会导致 spotless/记录编译失败）。

## 5. 验收中发现并修复的问题

1. **UI 分配 dialog 默认带上旧部门 → 分配后部门不跟随新负责人**（真实缺陷）：`openAssign` 预填了 `row.deptId`，用户选新负责人后提交仍带旧 deptId，`resolveTarget` 按显式 dept 使用旧部门 → owner 变了、dept 没变（部门数据范围错位）。修复：分配/转移 dialog 的 deptId 默认留空（placeholder “默认负责人所属部门”），提交时不带 dept 由后端按新负责人部门推导；重新 UI smoke 通过（`ownerId` 变为新用户、`deptId` 变为其部门、history 1 条）。
2. **H2 上 `crm_async_job.file_data` 的 `byte[]` MyBatis 直接结果映射失败**（真实实现缺陷）：`selectFileData` 返回 `byte[]` 在 H2（BLOB）报 `Data conversion error converting "BINARY LARGE OBJECT to TINYINT"`，导致导入 job 一启动就 FAILED。修复：`CrmAsyncJobMapper.selectFileData` 移除，`CrmAsyncJobService.readFileData` 用 `JdbcTemplate` 读取 BLOB（`rs.getBytes(1)`）；任务实体保持 `@TableField(select=false)` 避免列表/详情加载 BLOB。真实 MySQL E2E 正常（导入/导出/下载全通），后端 102 tests + UI 27/27。
3. **`AuditLogAspect` 试图序列化 MultipartFile 参数**（真实噪音/缺陷）：`@AuditLog` 的 `customer-import` 接口把 `MultipartFile` 参数交给 Jackson 序列化 → `FileNotFoundException: MultipartFile resource [file] cannot be resolved to URL` 警告（每次导入一条，虽然不影响请求）。修复：`isIgnoredArgument` 新增 `arg instanceof MultipartFile` 忽略上传参数（common 小改；不影响既有审计参数）。
4. **验收脚本/测试修正（非产品缺陷）**：E2E `roleIds` 用 `Number(roleId)` 丢精度（雪花 ID 超 JS 安全整数，改传字符串，Jackson 转 Long）；看板检查未加 keyword 过滤导致历史数据混入（改 `?keyword=TAG`）；跟进关联商机用了其它客户的 opp（改用 o1）；UI 断言等待当前任务文案时误把统计字“失败 0”当成终态（改为只匹配“已完成”）；导出 xlsx 断言行数把未成功的导入行算进去（改为 ≥3 且含两个实际成功客户）；审批详情断言字段路径写错（`opportunity.approvalStatus`）。**这些均为脚本修正，产品行为无问题。**

## 6. 证据文件（`docs/evidence/stage10/`）

- `e2e-summary.json` / `e2e-summary.md`：API E2E **75/75**，RID `1LTH7O`；含 setup（Flyway 10、列/表/权限 132/菜单 140/字典）、F1–F6 检查、`evidence.scope`、`evidence.audit`、`evidence.board`、`evidence.stageFlow`、`evidence.import`（含 errors 行号/字段/消息）、`evidence.progress`（63 个 RUNNING 快照，`sawIntermediate=true`）、`evidence.export`、`evidence.approval`（formKey/defKey/两个实例/两种审批结果）、`evidence.actors`。
- `ui-summary.json` / `ui-summary.md`：UI smoke **27/27**，RID `1LXANX`；pageErrors=[]、serverErrors=[]；`evidence.boardDrag`（nativeDrag=true、logs）、`evidence.formKey/defKey`、UI 创建/分配的 customer 与用户/部门 ID、import/export jobId、approvalOppId 等。
- 截图 18 张：`01-crm-customer-list.png`、`02-crm-customer-create-dialog.png`、`03-crm-customer-detail-timeline.png`、`04-crm-customer-assign-dialog.png`、`05-crm-import-dialog.png`、`06-crm-job-progress.png`、`07-crm-import-errors.png`、`08-crm-contact-list.png`、`09-crm-opportunity-list.png`、`10-crm-opportunity-create.png`、`11-crm-board-before-drag.png`、`12-crm-board-after-drag.png`、`13-crm-board-won.png`、`14-crm-approval-dialog.png`、`15-crm-approval-approved.png`、`16-crm-opportunity-detail.png`、`17-crm-followup-list.png`、`18-crm-job-center.png`。
- `crm-ui-export.xlsx`：UI 导出任务下载得到的 xlsx（3 行含表头；客户编号/客户名称…），用于人工核对导出内容。
- 临时脚本 `/tmp/s10-e2e-acceptance.cjs`、`/tmp/s10-ui-smoke.cjs` 未提交（与 Stage 7/8/9 惯例一致）。

## 7. 本地验收残留（仅 data / 未手改业务 schema；8080/5173 已停）

- Flyway 当前 version=10 success=1；`sys_permission` **132**、有效菜单 **140**、role1 权限 132 / 菜单 140；crm 权限 22；menu 1135–1140 已授 role1；字典 6 个新 crm_* 类型（+ V4 的 2 个 crm 字典）。
- 业务数据（含失败重跑 + Stage 4 demo 旧数据）：`crm_customer` 151（含已删除）、`crm_contact` 10、`crm_opportunity` 16、`crm_follow_up` 12、`crm_customer_transfer` 17、`crm_opportunity_stage_log` 6、`crm_opportunity_approval` 4、`crm_async_job` 12（CUSTOMER_IMPORT SUCCESS 6 / FAILED 2、CUSTOMER_EXPORT SUCCESS 4）、`crm_import_error` 13。
- 验收账号/组织残留：E2E 6 位小写前缀用户 **29** 个（`<rid>_self/dept/read/oppread/noperm/imponly/ownera/ownerb/uiuser`）；`S10_*` 角色 **21** 个（每个 RID 5–6 个）；`S10*` 部门 **13** 个；审计 module=crm **116** 行、15 种 action。
- 覆盖的验收轮次（失败重跑 + 最终）：
  - API E2E：`1LSNLX`（失败：role id 精度）→ `1LSTLH`（失败：跟进商机关联）→ `1LT0GK`（失败：看板检查未带 keyword）→ **`1LTH7O` PASS**。
  - UI smoke：`1LVL8K`（失败：分配 dialog 旧部门，真实缺陷修复）→ `1LVYB9`（失败：导出 xlsx 行数断言）→ `1LWAV4`（失败：任务中心等待条件误匹配）→ `1LWMXH`（失败：审批详情断言字段路径）→ **`1LXANX` PASS**。
  - `docs/evidence/stage10/` 已被最终 PASS 轮覆盖；`ui-summary.json` RID 为最终 `1LXANX`、`e2e-summary.json` 为最终 `1LTH7O`。
- 未手工改业务 schema：只 Flyway V10 + API/UI/测试数据；验收后未手改 DDL；8080/5173 已停、Redis `auth:*` 已清。

## 8. 已知边界

- 见 [docs/stage10-crm.md](./stage10-crm.md) §13（联系人/跟进的范围跟随客户、导入仅 xlsx 第一个 sheet 且不更新已有客户、导出 50000 行上限/存 BLOB、审批并发只做普通 RUNNING 检查、页面无移动端拖拽/键盘拖拽等）。
- `@DataScope` 仍仅 CRM（客户/商机及子表）与既有 `/system/users` 列表；不扩展到其它管理列表。
- 异步任务用进程内 virtual-thread executor（单实例；多实例部署时各自消费自己的提交，任务表已持久化但无分布式 worker/抢锁）；未做任务清理/重试 API（可后续阶段加）。
- 附件/文件中心未接入 CRM 导入导出（导出结果存 `crm_async_job.file_data`），不享受 Stage 7 的签名下载/回收站；但复用其 `FileUpload` 思路与 `saveBlob` 下载工具。

## 9. Stage 11 准备项

1. 从干净 `main`（已合并 Stage 10，tag `stage-10-done`）新建 `stage-11`；先读 HANDOFF、`docs/STAGES.md` Stage 11、`docs/STATE.md`、本报告与 [docs/stage10-crm.md](./stage10-crm.md)。
2. 基线：后端 **102 tests**、前端 **18 files / 79 tests**；`mvn -B -ntp spotless:check test` 与 `pnpm lint/format:check/test/build` 全绿。
3. 冻结 V1–V10，新 DDL 只写 `V11+`；`@DataScope` 只在 CRM/既有用户列表（Stage 11 数据集行/列权限应走自己的数据集权限，不扩散 `@DataScope` 到无关管理列表）。
4. 复用：Stage 8/9 的流程 + 表单引擎（报表订阅通知可按 `ops:notification:send`/模板）、Stage 7 的通知通道、文件导出（复用 `saveBlob`/XLSX 流式写法）；定时任务沿用 `sys_job` + JobHandler 白名单（不引 XXL-JOB）。
5. PASS 后：`docs/stage11-acceptance.md` + `docs/evidence/stage11/` → HANDOFF 标 ✅ → 权限矩阵/STATE/README → commit → 合并 `main --no-ff` → tag `stage-11-done`。
