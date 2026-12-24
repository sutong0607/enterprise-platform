# Stage 8 验收报告 · 审批流引擎（module-workflow）

> 日期：2026-12-24（Asia/Shanghai）
> 分支：`stage-8` → 合并 `main`（`--no-ff`）→ tag `stage-8-done`
> 验收证据：[`docs/evidence/stage8/`](./evidence/stage8/)；设计说明（状态机/表/接口/DSL/审批人规则）：[`docs/stage8-workflow.md`](./stage8-workflow.md)

## 0. 结论

**总体：PASS（F 的 10/10 项全部通过）；FAIL 最小修复清单：无。**

- **真实环境 E2E（MySQL 26.7 + Redis 7 + MinIO + 后端 8080 + Vite 5173）**：API/WS E2E **52/52 checks**
  （[`e2e-summary.json`](./evidence/stage8/e2e-summary.json)，RID `1GJES1`）；Playwright UI smoke **13/13 checks**
  （[`ui-summary.json`](./evidence/stage8/ui-summary.json)，RID `1GREYV`，9 张截图 01–08 + 02b）。
- **后端门禁**：`mvn -B -ntp spotless:check test` → **89 tests / 0 failures / 0 errors / BUILD SUCCESS**
  （57 Stage 7 基线 + Stage 8 新增 18：`Stage8WorkflowIntegrationTests` 11 + `WorkflowExpressionTest` 7）。
- **前端门禁**：`pnpm test` → **13 files / 63 tests passed**（57 基线 + workflow 6：WorkflowTask 3 + WorkflowDesigner 3）；
  `pnpm lint`、`pnpm format:check`、`pnpm build` 通过。
- **Flyway**：只新增 `V8__workflow_engine.sql`，真实 MySQL 启动 `Successfully applied 1 migration ... now at version v8`；**V1–V7 未改**、没有手改 schema；
  V4 的 `workflow:*` 14 权限点/15 菜单节点复用（没有新增权限点，权限总数仍 125，有效菜单 131）。
- `@DataScope` **没有扩散**（仍只在 crm demo 与 `/system/users` 的 `list()`）；没有改业务模块；不引 Spring Cloud / XXL-JOB。
- 验收后 8080/5173 已停、Redis `auth:*` 清理；本地数据残留见第 8 节。

## 1. 验收项逐项结果（F）

真实命令：`source .env && java -jar backend/admin-api/target/admin-api-0.1.0-SNAPSHOT.jar`、`pnpm dev`。
`node /tmp/s8-e2e-acceptance.cjs`（临时脚本，未提交）→ `e2e-summary.json`；`node /tmp/s8-ui-smoke.cjs` → `ui-summary.json`。

| # | 验收项 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | 发起 → 会签 → 条件分支 → 结束：状态正确、无死锁 | **PASS** | 定义 `s8e2e_flow_1gjes1`：start→review(ALL a,b)→gate(`$amount>=1000`)→finance(ANY c)→end。POST /workflow/instances（formData.amount=5000）→ RUNNING/current=review、a/b 各一条 PENDING、review 0/2；a 通过→仍 RUNNING current=review 1/2（**不前进**）；b 通过→review APPROVED、gate APPROVED branchTarget=`finance`、current=finance、c 待办；c 通过→ instance **APPROVED**、endedAt 非空、tasks 全 APPROVED、nodes=`[start,review,gate,finance,end]`、无 PENDING（无死锁）。`evidence.fullFlow` |
| 2 | 会签：全部通过才前进；一人驳回按规则处理 | **PASS** | 同定义新实例：a 先通过后仍 RUNNING（1/2，未前进）；b **REJECT**（默认 TO_STARTER）→ instance **REJECTED**、endedAt、node review REJECTED、a 任务 APPROVED / b REJECTED、无 PENDING、records 同时含 APPROVE 与 REJECT。TO_PREVIOUS 由 H2 集成测试覆盖（重开上一节点 visit_no+1→再次通过→APPROVED）。`evidence.countersignReject` |
| 3 | 或签：一人通过即前进 | **PASS** | 定义 ANY [a,b]；a 一人通过 → instance **APPROVED**；a 任务 APPROVED、b 任务 **CANCELED**；APPROVE 记录仅 1 条、end 节点执行仅 1 个（只推进一次）。`evidence.orSign` |
| 4 | 条件分支：不同表单/变量值走不同路径 | **PASS** | 定义 start→gate→（`$amount >= 1000` → finance ANY c；默认 → end）。**formData.amount=5000** → gate branchTarget=`finance`，current=finance，c 有 PENDING；**variables.amount=100** → gate branchTarget=`end`，实例直接 **APPROVED**，节点中无 finance。`evidence.condition`。H2 加测 `$form.type == 'ANNUAL'`、`$vars`、`&&/||/!/算术` 等 DSL（WorkflowExpressionTest）。 |
| 5 | 转交 / 加签 / 撤回：归属与状态正确 | **PASS** | 转交：a 的 PENDING→TRANSFERRED，同节点 c 新增 PENDING（assigneeType=TRANSFER），记录 TRANSFER，节点仍 RUNNING（approveCount 0/2）→ c 通过 1/2 → b 通过→APPROVED。**后加签**（ALL）：a 的 PENDING→APPROVED（记录 ADD_SIGN），b 新增 PENDING assigneeType=ADD_SIGN，node `requiredCount 1→2`、`approveCount 0→1`，仍 RUNNING；b 通过→节点完成→APPROVED。撤回：非发起人 a 调 task withdraw → **403**（“只有发起人”）；发起人 admin 调 task withdraw → instance **CANCELED**、a/b 任务均 CANCELED、node review CANCELED、记录 WITHDRAW；instance-level withdraw 同样 CANCELED。`evidence.transferAddSignWithdraw` |
| 6 | 幂等：同 businessKey 发起两次 → 第二次被拒 | **PASS** | 第一次 POST 200 RUNNING；同 `(defKey, businessKey)` 第二次 → **400** `该业务流程键已发起过（defKey + businessKey 幂等拒绝）`；实例列表按 businessKey 过滤 total=1。H2 还验证“同 defKey 发布 v2 后同 businessKey 仍被拒”（`uk_wf_instance_key_business`）。`evidence.idempotency` |
| 7 | 并发：两审批人同时通过 → 乐观锁生效、不重复推进 | **PASS** | ANY 节点 a/b 两个 PENDING，`Promise.all` 同时 POST approve → 两个 HTTP 结果 `[200, 400]`（恰好一个成功）；最终 detail：instance APPROVED、**APPROVE 记录 1 条**、任务 1 APPROVED + 1 CANCELED、无 PENDING、end 节点执行仅 1 个（`evidence.concurrency.requestStatuses=[200,400]`, approveRecords=1, endNodeExecutions=1）。机制：实例 `SELECT ... FOR UPDATE` 串行化 + task `WHERE status='PENDING'` / node `WHERE status='RUNNING'` 条件更新 + version+1。 |
| 8 | 调短超时 → 触发提醒/自动流转 | **PASS** | 两个定义 timeoutSeconds=1：`REMIND`（ANY a）/ `AUTO_APPROVE`（ANY a）。V8 种子 job id=3 invokeTarget=`workflow.timeout.scan` 存在，等待 1.5s 后 `POST /ops/jobs/{id}/execute` → job log success=1。REMIND：节点 remindedAt 非空、实例 RUNNING、任务仍 PENDING，a 的站内信列表出现 `审批超时提醒：…`（1 条）；再次 execute 不重复提醒（reminders 仍 1）。AUTO_APPROVE：实例 **APPROVED**、node APPROVED + timeoutAt 非空、task CANCELED、records TIMEOUT_APPROVE、nodes 含 end APPROVED。`evidence.timeout`。JobScheduler 同时按 V8 cron `0 * * * * *` 每分钟扫描（`sys_job.next_run_at`）；本次验收用 `/ops/jobs/3/execute` 手动触发同一 JobHandler |
| 9 | mvn test：分支/驳回/会签用例全绿（列出用例） | **PASS** | 后端 **89/89**（`Tests run: 89, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS）；测试类/用例见第 2 节；前端 63/63。 |
| 10 | 状态变更事件：业务方/监听器可收到 | **PASS** | 内置 `WorkflowEventLogger`（`@TransactionalEventListener(AFTER_COMMIT)`）在真实后端日志产出 `[WORKFLOW_EVENT]` 121 行、**14 类事件全部出现**：INSTANCE_STARTED / INSTANCE_APPROVED / INSTANCE_REJECTED / INSTANCE_CANCELED / NODE_ENTERED / NODE_APPROVED / NODE_REJECTED / NODE_TIMEOUT_REMIND / NODE_TIMEOUT_AUTO_APPROVE / TASK_CREATED / TASK_APPROVED / TASK_REJECTED / TASK_TRANSFERRED / TASK_ADD_SIGNED。H2 集成测试用 `WorkflowEventCapture`（@EventListener bean）捕获并断言关键事件。`evidence.domainEvents`。 |

**额外实机/集成覆盖**：
- 定义生命周期与 JSON 校验（E2E extra）：DRAFT 可编辑、publish 后 update 400 含「不可变」、同 key 新建 v2、发布 v2 后 v1 ARCHIVED 且同 key 仅 1 个 ACTIVE、disable→ARCHIVED、停用后 start 400「未发布或已停用」；
  含环 DAG 被拒（「环」）、缺 START 被拒、条件网关缺默认边被拒、非法表达式被拒（对应 `extra` 项全部 PASS）。
- `GET /workflow/tasks/todo|done|counts` 与 `GET /workflow/instances` 的 defKey/status/keyword/mine/时间筛选（E2E extra）：a 待办 1、通过后已办 1、计数变化、实例列表过滤命中。
- 审批人规则 5 种（H2 `approverRulesResolveUserRoleDeptLeaderStarterManagerAndFormField`）：USER→a；ROLE（S8_APPROVERS）→a,b,c；DEPT_LEADER→a；STARTER_MANAGER（starter 在 leader=a 的部门）→a；FORM_FIELD（formData.approverId=c）→c；逐个通过全流程。
- 受限用户（无 workflow 权限）GET definitions/instances/todo 与 POST start → 403（`workflowEndpointsRequirePermissions`）；非审批人不能操作任务/非发起人不能撤回（403）已覆盖。

## 2. 用例清单（E）

### 后端新增（18）

`Stage8WorkflowIntegrationTests`（11，H2 + MockMvc + 真实 Spring 事件，类路径 `admin-api/.../Stage8WorkflowIntegrationTests.java`）：

1. `fullFlowCountersignThenConditionBranchThenEnd` — 发起→ALL 会签两人→`$amount>=1000` 条件→finance ANY→END；formData 高额 → finance 路径；variables 低额 → 默认 end 路径；任务/节点状态、事件断言。
2. `countersignRequiresAllButOneRejectAppliesConfiguredPolicy` — ALL 会签第一人通过不前进；第二人 REJECT → REJECTED（TO_STARTER）；另定义 TO_PREVIOUS：第二节点驳回→重开 manager visitNo2→再次通过→director 新 visit→通过→APPROVED。
3. `orSignAnyOneApprovalAdvancesAndCancelsSiblings` — ANY 一人通过→APPROVED，其他任务 CANCELED，只有 1 条 APPROVE 记录、1 个 end 节点。
4. `transferAddSignAndWithdrawKeepOwnershipAndStateConsistent` — 转交（TRANSFERRED + 新 TRANSFER 任务 + 会签继续）、后加签（APPROVED + ADD_SIGN 任务 + required/approve 变化 → b 通过完成）、撤回（非发起人 403；task withdraw / instance withdraw 均 CANCELED，任务/节点/记录正确）。
5. `businessKeyIdempotencyRejectsSecondStartEvenAcrossDefinitionVersions` — 第二次 400 含 businessKey、DB 仅 1 行；同 defKey v2 发布后同 businessKey 仍 400；v1 ARCHIVED。
6. `concurrentApprovalsAdvanceOnlyOnce` — 两个线程同时（CountDownLatch 放行）MockMvc approve 同 ANY 节点的 a/b 任务 → HTTP `[200,400]`；实例 APPROVED；仅 1 条 APPROVE 记录、1 APPROVED+1 CANCELED、无 PENDING、1 个 end 节点。
7. `timeoutReminderAndAutoApproveAreTriggeredByTheScanJob` — timeoutSeconds=1；REGISTER `/ops/jobs` invokeTarget `workflow.timeout.scan` 并 execute 触发扫描；REMIND→remindedAt、a 通知 1 条、二次扫描不重复；AUTO_APPROVE→APPROVED/timeoutAt/CANCELED/TIMEOUT_APPROVE；事件 NODE_TIMEOUT_REMIND/AUTO_APPROVE。
8. `approverRulesResolveUserRoleDeptLeaderStarterManagerAndFormField` — USER/ROLE/DEPT_LEADER/STARTER_MANAGER/FORM_FIELD 五个节点依次解析候选并审批到 APPROVED。
9. `definitionLifecycleIsImmutableAfterPublishAndValidatesJson` — DRAFT 可改；publish→ACTIVE；update/delete 400 含不可变；新版本 v2、v1 ARCHIVED、同 key 仅 1 ACTIVE、disable→ARCHIVED、start 400；无环（cycle 400）、缺 START、缺默认边、坏表达式、坏审批人规则均 400。
10. `workflowEndpointsRequirePermissions` — 无 workflow 权限用户：definitions/instances/todo 与 start 均 403。
11. `instanceListTodoDoneCountsAndFiltersWork` — 实例列表 defKey/status/keyword/mine、todo/done 查询（实例标题/处理人）、counts、通过后 done/计数变化、坏时间格式 400。

`WorkflowExpressionTest`（7，纯单元）：`comparisonsAndLogicalOperators`、`nestedFormVariablesAndStringComparison`、`arithmeticAndParentheses`、`missingVariablesEvaluateToNullAndEqualitySupportsNull`、`invalidSyntaxIsRejectedWithHelpfulMessage`、`typeErrorsAreRejectedAtEvaluation`、`collectionValuesCanBeComparedThroughNestedPath`。

> 基线 57 全绿保持不变 → **89 tests**（`mvn -B -ntp spotless:check test`，`BUILD SUCCESS`）。

### 前端新增（6）

- `src/views/workflow/task/__tests__/WorkflowTask.spec.ts` 3：`loads todo tasks, counts and switches to done tasks via the tab`（待办列表/计数/切换已办）；`opens the detail drawer and approves a PENDING task through the prompt + API`（详情→prompt→approveTask('t1','同意')→列表刷新/按钮隐藏）；`hides approve actions for a task already handled (not PENDING)`（已处理/非本人无可操作按钮）。
- `src/views/workflow/definition/__tests__/WorkflowDesigner.spec.ts` 3（mock @antv/x6）：`renders the initial definition into X6 cells and serializes it for saving`（节点/边/审批人规则与 settings 序列化）；`adds an APPROVAL node and exposes the new definition for save; removeSelected drops it again`；`applies an edited JSON definition back into the graph and serializes the saved result`（JSON 编辑→应用到画布→getDefinition 等于编辑后定义，含 rejectionPolicy/timeout）。 
- 基线 11 files / 57 tests → **13 files / 63 tests**；`pnpm lint`/`format:check`/`build` 通过。

## 3. 关键实现与约束核对

- **定义**：`wf_def` 版本自增 + DRAFT 可改 + publish 后不可变；同 key 单 ACTIVE 由 `active_key` 唯一索引 + 事务 `SELECT ... FOR UPDATE` + 旧 ACTIVE 归档共同保证；每次保存/发布解析 + 校验 JSON（唯一 START/END≥1、全节点可达、Kahn 无环、CONDITION 恰好一个默认边、表达式语法、审批人规则结构）。
- **执行**：`WorkflowEngineService`（start/approve/reject/transfer/addSign/withdrawTask/withdrawInstance/handleTimeout/advance）。实例/节点/任务三组状态、全部状态迁移条件更新；事务方法；事件发布。
- **条件网关**：自研 `ConditionExpression` 安全 DSL（无 SpEL/无反射/无方法调用；变量只读 Map）；语法与语义见设计文档 §5。
- **审批人**：`ApproverResolver` 五种规则；`UserDirectoryService` 新增跨模块查询（`findActiveUserIdsByRoleCode`、`findDeptLeaderId`、`findParentDeptId`、`findUserDeptId`、`displayName`）——不跨模块查表。
- **超时**：`WorkflowTimeoutJobHandler`（name `workflow.timeout.scan`）→ `WorkflowTimeoutService.scanDue()`（跨租户 due 查询 + 每节点 TenantContext 快照）→ `handleTimeout`（独立事务，实例锁重验）；V8 种子 sys_job 3；`JobScheduler` 定时/`POST /ops/jobs/3/execute` 手动两路均可触发。
- **事件**：`WorkflowEvent` + `WorkflowEventPublisher`（`ApplicationEventPublisher`）；内置 `WorkflowEventLogger` `@TransactionalEventListener(AFTER_COMMIT)`；14 类事件。H2 测试 `WorkflowEventCapture` 同步 `@EventListener`。
- **权限**：V4 `workflow:*` 14 权限码全部复用（`definition:list/create/update/delete/publish`、`instance:list/start/cancel`、`task:list/approve/reject/transfer/addsign/withdraw`）；所有 `/workflow/**` 接口 `@PreAuthorize`；按 id 查询显式/插件 tenant 归属；任务只能 assignee 操作；撤回只能发起人；跨租户 404。`@DataScope` 未使用/未扩散。
- **审计**：定义新增/修改/删除/发布/停用、实例发起/撤回、任务通过/驳回/转交/加签/撤回均 `@AuditLog(module="workflow", ... resource="wf_def|wf_instance|wf_task")`。
- **V8**：表/字段见设计文档 §2；数据字典 `workflow_task_status`；V4 权限/菜单未新增（真实库 `wfrolemenu` role1=15 个 workflow 菜单节点、workflow 权限 role1=14）。真实库权限 125、有效菜单 131 不变。
- **前端**：见设计文档 §10；动态路由由 `/auth/me` 的 `workflow/*` 菜单 `componentPath` 自动映射；按钮 `v-auth`；状态 `DictTag`（`workflow_status` + V8 `workflow_task_status`）；X6 设计器拖节点/拖端口连线/属性面板/JSON 编辑/保存草稿/保存并发布；详情时间线/表单/变量/任务/记录。

## 4. 真实验收门禁（外部运行）

- 后端：`cd backend && export JAVA_HOME=$(/usr/libexec/java_home -v 21) && mvn -B -ntp spotless:check test`
  → `Tests run: 89, Failures: 0, Errors: 0, Skipped: 0` → `BUILD SUCCESS`（日志临时 `/tmp/s8-full-backend.log`；最终提交前再次运行）。
- 前端：`cd frontend && pnpm lint && pnpm format:check && pnpm test && pnpm build`
  → lint 0；format ok；**13 files / 63 tests passed**；`build` ✓（Vite 打包含 `@antv/x6`）。
- 基础基线：Stage 7 的 71 后端 / 11 files 57 前端保持通过。

## 5. 验收中发现并修复的问题

1. **X6 画布在 el-dialog 中高度为 0 → 节点不可见**（UI smoke 首轮截图发现）：X6 `new Graph` 在构造时把 container 的内联宽高写成当时量到的值；el-dialog 打开过渡中容器高度为 `0`，之后节点 DOM 存在但画布高度 2px，用户看不到图。修复：`new Graph({width: container.clientWidth || 1000, height: 560, ...})`，并在 `window.resize` 时 `graph.resize(clientWidth, 560)`；重新运行 UI smoke 节点可见且尺寸 >20px（截图 `02-workflow-designer.png`）。
2. **已有边覆盖端口导致从 START 输出端口拖线无反应**：edge 与 node 同为默认 z-index、X6 先加 node 后加 edge，SVG 中 edge path 覆盖端口圆点，`elementFromPoint` 命中 `x6-edge`；拖拽事件到不了 magnet。修复：节点 `zIndex: 2`、边 `zIndex: 1`（初始边与 createEdge 都设）；验证：从 START 输出端口拖到新增 APPROVAL 输入端口，边数 1→2（UI smoke `X6 连线交互` PASS；`02b-designer-interaction.png`），节点拖拽位置也变化（PASS）。
3. 设计器 `collectDefinition()` 最初漏了 `settings`（`rejectPolicy` 会在保存时丢失）→ 单元测试发现；新增 `settingsState` 并在 `renderGraph`/`applyJson`/`getDefinition` 保留 settings，重新测试 `WorkflowDesigner.spec.ts` 3 条全绿。
4. 工程小修：`ElMessageBox.prompt` 返回类型 TS 收窄（`as { value?: string }`）；WorkflowTask 单测 radio tab 用 `input.setValue(true)`；测试类 `WorkflowTaskView` 类型别名冲突；`FakeGraph` 构造参数属性在 `erasableSyntaxOnly` 下不允许（改普通参数）；未用 import/赋值 lint 清理。
5. 其它验收内验证：并发 `[200,400]`、幂等跨版本、TO_PREVIOUS 重开 visitNo、后加签 ANY/ALL 语义、超时 reminder 不重复均首次逻辑验证通过（无需业务修复）。

**FAIL 最小修复清单：无。**

## 6. 证据文件

`docs/evidence/stage8/`：
- `e2e-summary.json`（52 checks 全 PASS，RID `1GJES1`，含 `evidence.*`、`requiredItems 1–10`）；`e2e-summary.md`；
- `ui-summary.json`（13 checks 全 PASS，RID `1GREYV`）；
- 截图：`01-workflow-definitions.png`、`02-workflow-designer.png`、`02b-designer-interaction.png`（连线+拖拽后）、`03-designer-saved.png`、`04-workflow-instance-detail.png`、`05-start-dialog.png`、`06-workflow-tasks.png`、`07-workflow-task-detail.png`、`08-workflow-task-approved.png`。

**E2E 关键 evidence 字段**：`fullFlow`（nodeKeys/recordActions）、`countersignReject`、`orSign`、`condition`（high/low 实例与 branch）、`transferAddSignWithdraw`、`idempotency`、`concurrency`（requestStatuses [200,400]、approveRecords 1、endNodeExecutions 1）、`timeout`（reminderCount 1、autoStatus APPROVED、remindAt/timeoutAt）、`domainEvents`（types 14 类、lineCount 121）、`testGate`。

## 7. 本地验收残留（仅 data / 未手改 schema；后端 8080 与 Vite 5173 已停）

- Flyway version=8；`sys_permission` 125、`sys_menu` deleted=0 131、role1 workflow 权限 14 / workflow 菜单 15；`sys_job` 3 行（新增 id3 `流程超时扫描`，status=1，下一执行时间已由调度器维护）；`sys_dict_type` workflow_task_status 1 + `sys_dict_data` 5。
- `wf_def` 19 行（E2E 的 s8e2e_* 定义 + UI smoke 的 s8ui_* 定义，多为 ACTIVE，个别 ARCHIVED）；`wf_instance` 17、`wf_task` 26、`wf_node_exec` 48、`wf_task_record` 20。
- 用户：`s8e2e_{a,b,c}_1gjes1` 3 个 + 角色 `S8E2E_1GJES1`（workflow 14 权限）；UI fixture 使用 admin(user 1) 作审批人，不额外建用户。`sys_notification` 9（超时提醒等）；V8 前已有 Stage7 的 `s7*`/`s7e2e*` 残留保持。
- 审计日志新增 `module=workflow`（definition-*/instance-*/task-*）；登录日志新增 s8e2e 登录若干。
- 未手工改库：只 Flyway V8 + API 写数据；UI smoke 与 E2E 均通过 API 创建/触发，清理的旧文件/证据未影响最终 `e2e-summary.json`。
- 验收后：`auth:*` Redis 键清理；8080/5173 停止。临时脚本 `/tmp/s8-e2e-acceptance.cjs`、`/tmp/s8-ui-smoke.cjs` 未提交（与既有阶段做法一致）。

## 8. 已知边界

见 [`docs/stage8-workflow.md`](./stage8-workflow.md) §11（DAG 无结构环、无并行网关、无动态循环；审批人解析失败整事务回滚 400；超时调度单实例轻量无分布式锁但 reminded_at/timeout_at + 实例锁保证不重复；DSL 不支持函数/方法/in/正则/字符串函数；设计器不持久化坐标；表单仅 JSON 文本，Stage 9 表单引擎对接；无重新发起已拒/撤回实例；附件 `attachment_json` 预留未用；事件是进程内 Spring 事件不是 MQ/Outbox，同步监听器异常会影响事务）。
整理一句话：**状态机/并发正确性优先，验证覆盖 10 项 + 额外定义生命周期/审批人规则/待办列表；无 FAIL 项。**

## 9. Stage 9 准备项（表单引擎）

1. 从干净 `main` 新建 `stage-9`；先读 HANDOFF、`docs/STAGES.md` Stage 9（High）、`docs/STATE.md`、`docs/stage8-workflow.md` 与本报告。
2. V2 已有 `wf_form_def`（`form_key/form_version/status/schema_json/layout_json`；uk `(tenant, form_key, form_version)`）；`module-form` 仍空壳；V4 已有 `form:definition:*` 5 个权限与 `form/definition/index` 菜单。V1–V8 不可改，新 DDL 只写 `V9+`。
3. 范围（STAGES Stage 9）：表单定义 JSON Schema（字段类型/校验/联动/布局）+ 版本；渲染器（只读/编辑）；实例 JSON + 关键字段冗余列；与审批流节点绑定；设计器（Formily-Vue 或简化）；数据权限。
4. 与 Stage 8 集成：`wf_instance.form_data` / `variables_json` 作为表单/条件变量来源；Stage 9 表单定义与节点绑定后可替代当前的 JSON 文本 formData 入口；审批人规则 `FORM_FIELD` 读取表单字段；条件 DSL 的 `$form.*` 已可用；保持 Stage 8 接口兼容。复用 `@AuditLog` / `PageResult` / Long→String / 错误规范 / `@DataScope` 边界（不扩散）。
5. 测试基线：后端 **89**、前端 **13 files / 63 tests**；`pnpm lint/format:check/build` 保持；新测试不得减少基线。
6. PASS 后：`docs/stage9-acceptance.md` + `docs/evidence/stage9/` → HANDOFF/权限矩阵/STATE/README → commit → 合并 `main --no-ff` → tag `stage-9-done`。
