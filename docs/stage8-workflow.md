# Stage 8 设计说明 · 审批流引擎（module-workflow）

> 日期：2026-12-24（Asia/Shanghai）｜对应 `stage-8` → main（`--no-ff`）→ tag `stage-8-done`
> 验收结果与证据见 [`docs/stage8-acceptance.md`](./stage8-acceptance.md)。

## 1. 模块与依赖

- 后端模块 `backend/module-workflow`（`com.enterprise.platform.workflow`）：
  `config/`、`entity/`、`mapper/`、`dto/`、`definition/`（JSON 模型 + 校验）、`expression/`（条件 DSL）、
  `service/`（定义/查询/引擎/审批人解析/超时）、`event/`（领域事件）、`job/`（JobHandler）、`controller/`。
- 依赖：`common`（Result/异常/租户/审计/MyBatis-Plus）、`module-iam`（`UserDirectoryService` 服务接口，不跨模块查表）、
  `module-message`（`NotificationService` 发超时提醒、`JobHandler` 复用轻量调度）；`admin-api` 依赖本模块。
  不引入 Spring Cloud / XXL-JOB；不扩 `@DataScope`。
- 复用 V4 的 14 个 `workflow:*` 权限码与 1060–1074 菜单（流程定义 / 流程实例 / 待办任务）；**V8 没有新增权限点或菜单**。
  V8 新增业务字典 `workflow_task_status`（PENDING/APPROVED/REJECTED/TRANSFERRED/CANCELED）与种子 Job（`workflow.timeout.scan`）。

## 2. 数据表（V2 + V8）

`V2__init_workflow.sql` 已有 `wf_def`、`wf_instance`、`wf_task`、`wf_task_record`（`wf_form_def` 留 Stage 9）。
**V8__workflow_engine.sql** 仅新增/扩展（V1–V7 未改；真实 MySQL version=8 success=1）：

| 表 / 变更 | 作用 |
| --- | --- |
| `wf_def.active_key` + `uk_wf_def_active(tenant_id, active_key)` | ACTIVE 版本写入 defKey，DRAFT/ARCHIVED 为 NULL；唯一索引 + 事务内 `SELECT ... FOR UPDATE` 锁同 key 所有版本，保证**同 defKey 只有一个 ACTIVE** |
| `wf_node_exec`（新表） | 节点执行实例：`instance_id, node_key, node_name, node_type, visit_no, status, approve_mode, required_count, approve_count, entered_at, finished_at, due_at, timeout_action, reminded_at, timeout_at, branch_target` + 审计列；`uk_wf_node_visit(tenant_id, instance_id, node_key, visit_no)` 支持 `TO_PREVIOUS` 驳回重开节点时递增 visit；`idx_wf_node_due(tenant_id,status,due_at)` 供超时扫描 |
| `wf_task.node_exec_id` + `idx_wf_task_node_exec` | 任务归属到 `wf_node_exec`（同一会签/或签节点的任务组），状态判断用它归组 |
| `wf_instance.uk_wf_instance_key_business(tenant_id, def_key, business_key)` | **同 (defKey, businessKey) 只能发起一次**（即使 defKey 已升级到新版本，也受唯一约束阻断）；V2 的 `(tenant_id, def_id, business_key)` 保留 |
| 种子 `sys_job` id=3 | `流程超时扫描` / invokeTarget `workflow.timeout.scan` / cron `0 * * * * *` / status=1 / retry 0；由 `JobScheduler` 按分钟触发，也可 `POST /ops/jobs/3/execute` 手动触发 |
| 字典 `workflow_task_status`（type id14 + data 41–45） | 任务状态标签：待处理/已通过/已驳回/已转交/已取消 |

**状态字段**（全部 VARCHAR(16)）：
- 实例 `wf_instance.status`：`RUNNING`（审批中）/ `APPROVED`（已通过）/ `REJECTED`（已驳回）/ `CANCELED`（已撤回）。终态写 `ended_at`。
- 节点 `wf_node_exec.status`：`RUNNING` / `APPROVED` / `REJECTED` / `CANCELED`；`START/CONDITION/END` 为自动节点，进入即 `APPROVED` 并继续流转。
- 任务 `wf_task.status`：`PENDING`（待办）/ `APPROVED`（通过；后加签的当前任务也视为通过）/ `REJECTED`（驳回）/ `TRANSFERRED`（已转交，原任务）/ `CANCELED`（或签他人已通过、撤回、超时自动通过、节点完成时取消）。
- `wf_node_exec.approve_mode`：`ALL` 会签 / `ANY` 或签；`required_count/approve_count` 为该节点的要求/已通过人数。

## 3. 状态机

```mermaid
stateDiagram-v2
    [*] --> RUNNING : start（START 自动通过）
    RUNNING --> RUNNING : APPROVE（会签未满 / 或签仍需后加签人）
    RUNNING --> RUNNING : REJECT + TO_PREVIOUS（重开上一审批节点，visit_no+1）
    RUNNING --> APPROVED : 节点完成 → CONDITION 网关 → END
    RUNNING --> REJECTED : REJECT + TO_STARTER（默认）
    RUNNING --> CANCELED : 发起人 WITHDRAW（task 或 instance 入口）
    APPROVED --> [*]
    REJECTED --> [*]
    CANCELED --> [*]

    state "节点 wf_node_exec" as NODE {
        [*] --> RUNNING : 进入节点
        RUNNING --> APPROVED : 完成条件满足 / 超时 AUTO_APPROVE
        RUNNING --> REJECTED : 任一审批人 REJECT
        RUNNING --> CANCELED : 实例撤回
    }
    state "任务 wf_task" as TASK {
        [*] --> PENDING : 创建（每候选一人一条）
        PENDING --> APPROVED : APPROVE / ADD_SIGN(后加签视为通过) / 超时自动通过(节点级取消则 CANCELED)
        PENDING --> REJECTED : REJECT
        PENDING --> TRANSFERRED : TRANSFER（同节点新建目标用户 PENDING 任务）
        PENDING --> CANCELED : 同节点完成时其余 PENDING / 撤回
    }
```

**节点完成条件**（在实例行锁内计算）：

- `ALL`（会签）：`approve_count >= required_count`。候选 N 人建立 N 条 PENDING，`required_count=N`；后加签一次则 `approve_count+1`、`required_count+1` 并生成一条 `ADD_SIGN` 任务，因此**所有候选和加签人都通过**才前进。
- `ANY`（或签）：存在 `APPROVED` 且 `assignee_type != 'ADD_SIGN'` 的任务，**并且**该节点不存在任何 `PENDING` 的 `ADD_SIGN` 任务。普通情况下（无加签）一人通过即前进，其余同节点 PENDING 任务置 `CANCELED`；若其中一位先做了后加签，则必须等 `ADD_SIGN` 任务通过后前进。
- 节点完成时：将同节点其余 PENDING 任务 `CANCELED`，节点置 `APPROVED`，记录事件，沿唯一出边（APPROVAL 节点）继续。
- 进入 `CONDITION`：按出边顺序求值 `condition`，首个为 true 的边命中；没有为 true 则走**唯一不带 condition 的默认边**并记录 `branch_target`；没有默认可命中 → 运行时报错（发布前校验已经保证恰好一条默认边）。命中后进入目标节点。
- 进入 `END`：节点 `APPROVED`，实例 `APPROVED`、`ended_at`，终止。
- **驳回策略**（`settings.rejectPolicy` 或节点 `rejectPolicy` 覆盖；发布校验只接受枚举值）：
  - `TO_STARTER`（默认）：当前任务 `REJECTED`，当前节点 `REJECTED`，同节点其余任务取消；实例 `REJECTED`、`ended_at`；之后同 businessKey 仍不能重新发起（幂等）。
  - `TO_PREVIOUS`：同上标记当前节点/任务 REJECTED，然后按 `wf_node_exec.id` 找到本实例中最近的上一个 `APPROVAL` 节点执行，以 `visit_no+1` 重新进入该节点（重新按规则解析审批人、生成任务），实例保持 `RUNNING`、`current_node` 指回该节点；没有上一个审批节点时退化为实例 `REJECTED`。
- **转交**（`POST /workflow/tasks/{id}/transfer`）：仅当前 PENDING 任务的处理人可操作。原任务 `TRANSFERRED`，在同一 `node_exec` 下为 `targetUserId` 新建 `PENDING` 任务（`assignee_type=TRANSFER`，沿用审批方式/计数）；记录 `TRANSFER`；不改 `approve_count/required_count`，不推进。目标须为本租户启用用户且不是自己/当前节点已有 PENDING 的人。
- **后加签**（`POST /workflow/tasks/{id}/add-sign`）：仅当前 PENDING 任务的处理人可操作。当前任务按 `APPROVED` 处理（记录 `ADD_SIGN`），同节点新增 `assignee_type=ADD_SIGN` 的 `PENDING` 任务给目标（须启用、非本人、同节点无 PENDING）；`approve_count+1`、`required_count+1`；不自动完成节点（见上）。
- **撤回**：只有**发起人本人**可撤回。`POST /workflow/instances/{id}/withdraw`（`workflow:instance:cancel`）与 `POST /workflow/tasks/{id}/withdraw`（`workflow:task:withdraw`）两个入口同一逻辑：实例须 RUNNING；本实例所有 RUNNING 节点 → CANCELED、所有 PENDING 任务 → CANCELED、实例 → CANCELED + ended_at；记录 `WITHDRAW`；非发起人 → 403 `只有发起人本人可以撤回流程`。
- **超时**：APPROVAL 节点可配置 `timeoutSeconds`（1~2592000）与 `timeoutAction`；进入节点时写 `due_at=now+seconds` 与 `timeout_action`。
  - `REMIND`：`due_at<=now` 且 `reminded_at` 为空时，给节点的所有 PENDING 审批人发站内信（类型 TODO、标题 `审批超时提醒：<实例标题>`、内容含节点名、linkUrl `/workflow/task`；落库并 WS 推送）并写 `reminded_at`；**每个节点执行只提醒一次**。
  - `AUTO_APPROVE`：`due_at<=now` 且 `timeout_at` 为空时，节点直接 `APPROVED`、`timeout_at=now`、`approve_count=required_count`、全部 PENDING 任务 `CANCELED`、记录 `TIMEOUT_APPROVE`，随后按正常流程继续流转。
  - 扫描 JobHandler：`workflow.timeout.scan` → `WorkflowTimeoutService.scanDue()` 跨租户读取 `status='RUNNING' AND due_at<=now`（`@InterceptorIgnore` + 每节点显式 `TenantContext` snapshot），逐节点调用 `WorkflowEngineService.handleTimeout`（独立事务）。由 `JobScheduler`（30s 轮询，`sys_job` cron 每分钟）执行，或 `POST /ops/jobs/3/execute` 手动触发。
- **无环**：定义图必须是 DAG；发布/保存校验用 Kahn 拓扑检测，任何环直接拒绝（结构上的环不允许）。`TO_PREVIOUS` 的运行期重开不改变定义 DAG，用 visit 序号与历史记录表达，不是结构环。

## 4. 定义 JSON 与校验

```json
{
  "nodes": [
    {"key": "start", "name": "发起", "type": "START"},
    {"key": "review", "name": "会签审批", "type": "APPROVAL", "approvalMode": "ALL",
     "approver": {"type": "USER", "userIds": ["2", "3"]}, "timeoutSeconds": 600,
     "timeoutAction": "REMIND", "rejectPolicy": "TO_STARTER"},
    {"key": "gate", "name": "金额条件网关", "type": "CONDITION"},
    {"key": "finance", "name": "财务审批", "type": "APPROVAL", "approvalMode": "ANY",
     "approver": {"type": "ROLE", "roleCode": "FINANCE"}},
    {"key": "end", "name": "结束", "type": "END"}
  ],
  "edges": [
    {"from": "start", "to": "review"},
    {"from": "review", "to": "gate"},
    {"from": "gate", "to": "finance", "condition": "$amount >= 1000"},
    {"from": "gate", "to": "end"},
    {"from": "finance", "to": "end"}
  ],
  "settings": {"rejectPolicy": "TO_STARTER"}
}
```

**保存（create/update）与发布（publish）均校验**（`WorkflowDefinitionSupport.parseAndValidate`）；不合法的 message 明确返回 400：

- 非空 `nodes`（≤100）、非空且合法 JSON；`edges` ≤300；`nodes[].type` 仅 `START/APPROVAL/CONDITION/END`；`key` `^[A-Za-z0-9_-]{1,64}$` 唯一；节点名 ≤128。
- 恰好 1 个 START；至少 1 个 END；START 恰好 1 条出边且无边条件；APPROVAL 恰好 1 条出边且无 condition；END 无出边；CONDITION 至少 1 条出边，**恰好 1 条不带 condition 的默认边**（其余必须条件表达式合法）；不允许自环、重复边；条件只允许出现在 CONDITION 出边。
- 全部节点从 START 可达（忽略条件；不可达 → 拒绝，列出节点）；**Kahn 环检测**：有环直接拒绝（只允许无环 DAG）。
- APPROVAL：`approver` 必填且 `type` ∈ `USER/ROLE/DEPT_LEADER/STARTER_MANAGER/FORM_FIELD`，并校验各类型必填项（USER 的 userIds 正整数、ROLE 的 roleCode、FORM_FIELD 的 field 名格式）；`approvalMode` 缺省 `ALL`，只接受 `ALL/ANY`；`timeoutSeconds` 1~2592000；`timeoutAction` 缺省 `REMIND`，只接受 `REMIND/AUTO_APPROVE`。
- `settings.rejectPolicy` / 节点 `rejectPolicy` 缺省 `TO_STARTER`，只接受 `TO_STARTER/TO_PREVIOUS`。
- 版本策略：同 `defKey` 新建自动 `defVersion = max(包含已软删的旧版本)+1`；**只有 DRAFT 可 update/delete/publish**；publish 后任何 update/delete 返回 400 包含「不可变」，需要新版本必须新建 DRAFT；publish 时事务内 `SELECT ... FOR UPDATE` 锁该 key 所有行，旧 ACTIVE→ARCHIVED（`active_key=NULL`），当前→ACTIVE（`active_key=defKey`）；`POST .../disable` 把 ACTIVE→ARCHIVED 并清 `active_key`。`wf_def.active_key` 唯一索引是最后防线。删除只允许 DRAFT（逻辑删）。
- 启动实例固定使用当前 ACTIVE 版本（`def_id`/`def_key`/`def_version` 快照在 `wf_instance`；详情里返回该快照 definition，不随新版本变化）。停用后 new start 返回 400「未发布或已停用」。

## 5. 条件 DSL（自研安全表达式）

`com.enterprise.platform.workflow.expression.ConditionExpression`；**没有 SpEL、没有反射、没有方法调用、没有函数/属性访问**，只看流程变量 Map。

文法（优先级 low→high）：

```
or      := and (("||" | "or") and)*
and     := compare (("&&" | "and") compare)*
compare := additive (("==" | "!=" | ">" | ">=" | "<" | "<=") additive)?
additive:= multiply (("+" | "-") multiply)*
multiply:= unary (("*" | "/" | "%") unary)*
unary   := ("!" | "not" | "-" | "+") unary | primary
primary := NUMBER | STRING(single/double) | true | false | null | VAR | "(" or ")"
VAR     := "$" IDENT ("." IDENT)*
```

- 字面量：整数/小数（`123`、`12.5`）、单/双引号字符串（支持 `\\` `\'` `\"` `\n` `\t` 转义）、`true`、`false`、`null`。
- 运算符：比较 `== != > >= < <=`（数字间比较数值、字符串间字典序；`==/!=` 支持 null 与跨数字类型相等）；逻辑 `&& || !`（也接受 `and or not`，**必须是布尔值**）；算术 `+ - * / %`（数字；`+` 对字符串做拼接；除数为 0 → 错误）；括号。
- 变量：`$name`、`$form.amount`、`$vars.amount`、`$starterId`、`$starterDeptId`、`$defKey`、`$businessKey`、`$instanceId`。取值顺序：`formData` 顶层字段 + `variables` 顶层字段（**variables 同名覆盖 formData**），再额外放 `form`（表单 Map）与 `vars`（变量 Map）；支持 Map 点路径。不存在的变量或路径 → `null`（不是错误；与 null 比较可写 `$missing == null`）。
- 校验：保存/发布时只校验语法（token/parse），求值时再校验类型（如 `$amount > 'abc'` → `ExpressionException` → 400「条件表达式求值失败」；结果非布尔同样报错）。表达式长度 ≤500。
- 示例：`$amount >= 1000 && $form.type == 'ANNUAL'`、`$days > 3 || $urgent == true`、`!($level == 'NORMAL')`、`($amount + 500) / 2 == 2750`。
- 单元测试：`WorkflowExpressionTest` 7 个（比较/逻辑、嵌套表单变量与字符串、算术/括号、缺失变量与 null、非法语法、类型错误、集合值路径）。

## 6. 审批人规则

`ApproverResolver.resolve(rule, variables, starterId)` → 去重排序的候选用户列表（空/无效 → 400 明确提示；解析失败使发起/推进事务回滚）。

| type | 配置字段 | 解析 |
| --- | --- | --- |
| `USER` | `userIds: ["2","3"]` | 指定用户 ID；每个必须当前租户启用用户 |
| `ROLE` | `roleCode: "MANAGER"` | 当前租户中持有该启用角色（`sys_role.status=1`）的启用用户（`UserDirectoryService.findActiveUserIdsByRoleCode`） |
| `DEPT_LEADER` | 可选 `deptId` | 指定部门的 `sys_dept.leader_id`；未给 `deptId` 用发起人所在部门；负责人未设置/停用 → 报错；部门 ID 非法/不存在部门 → 报错 |
| `STARTER_MANAGER` | 无 | 发起人部门负责人；若负责人就是发起人本人则沿 `sys_dept.parent_id` 链向上找第一个非发起人的启用负责人（最多 20 层），找不到 → 报错 |
| `FORM_FIELD` | `field: "approverId"` | 从流程变量=表单+variables（同名 variables 覆盖表单）读取字段；值可以是单个数字/字符串、逗号分隔字符串或数组；每个 ID 必须当前租户启用用户；缺失/空 → 报错 |

每种审批人生成 1 条任务（`assignee_type` = 规则 type；后加签为 `ADD_SIGN`，转交为 `TRANSFER`）。ALL 的 `required_count` = 候选人数；ANY 的 `required_count` = 1。`approve_count` 在每次通过/后加签时 +1；多条任务同步展示该节点的 `approve_count/required_count`。

## 7. 接口

全部 `Result<T>` 包装（`PageResult{list,total,page,size}`；Long id 仍为 JSON 字符串）；全部 `@PreAuthorize` + 租户插件/显式 tenant 校验；写接口 `@AuditLog(module="workflow")`。**未新增 `@DataScope`**。

| 方法与路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /workflow/definitions?page&size&defKey&keyword&status` | `workflow:definition:list` | 分页列表（列表行 `definition=null` 以减重；详情含 definition） |
| `GET /workflow/definitions/{id}` | 同上 | 详情（含 definition JSON 对象） |
| `POST /workflow/definitions` | `workflow:definition:create` | `{defKey,defName,definition,remark?}`，自动版本+1，DRAFT；校验失败 400 |
| `PUT /workflow/definitions/{id}` | `workflow:definition:update` | 仅 DRAFT 可改（defKey 不可改），校验后保存 |
| `DELETE /workflow/definitions/{id}` | `workflow:definition:delete` | 仅 DRAFT 可删（逻辑删） |
| `POST /workflow/definitions/{id}/publish` | `workflow:definition:publish` | DRAFT→ACTIVE；旧 ACTIVE 归档；不可变 |
| `POST /workflow/definitions/{id}/disable` | `workflow:definition:publish` | ACTIVE→ARCHIVED（停用） |
| `GET /workflow/instances?page&size&status&startedBy&mine&defKey&keyword&startTime&endTime` | `workflow:instance:list` | 租户内实例列表；`mine=true` 强制 `startedBy=当前用户`；时间格式 `yyyy-MM-dd HH:mm:ss`；started 倒序 |
| `POST /workflow/instances` | `workflow:instance:start` | `{defKey,businessKey,title?,businessType?,formData?,variables?}`；用 ACTIVE 定义；幂等拒绝 400；返回 InstanceDetailView |
| `GET /workflow/instances/{id}` | `workflow:instance:list` | InstanceDetailView：`instance, definition(快照), nodes, tasks, records`（时间线数据） |
| `POST /workflow/instances/{id}/withdraw` | `workflow:instance:cancel` | 发起人撤回 RUNNING 实例 → CANCELED |
| `GET /workflow/tasks/todo?page&size&keyword` | `workflow:task:list` | 当前用户的 PENDING 任务（实例 RUNNING；keyword 匹配 title/businessKey/nodeName），带实例信息 |
| `GET /workflow/tasks/done?page&size&keyword` | `workflow:task:list` | 当前用户已办：assignee=自己且状态 ∈ APPROVED/REJECTED/TRANSFERRED（按 finished_at 倒序） |
| `GET /workflow/tasks/counts` | `workflow:task:list` | `{todo,done}` 当前用户计数 |
| `POST /workflow/tasks/{id}/approve` | `workflow:task:approve` | 仅 assignee；body `{comment?}`；返回最新 InstanceDetailView |
| `POST /workflow/tasks/{id}/reject` | `workflow:task:reject` | 仅 assignee；按 rejectPolicy → REJECTED 或 TO_PREVIOUS |
| `POST /workflow/tasks/{id}/transfer` | `workflow:task:transfer` | 仅 assignee；`{targetUserId,comment?}` |
| `POST /workflow/tasks/{id}/add-sign` | `workflow:task:addsign` | 仅 assignee；`{targetUserId,comment?}`；**后加签** |
| `POST /workflow/tasks/{id}/withdraw` | `workflow:task:withdraw` | 只有发起人；撤回实例（与 instance withdraw 同逻辑） |

错误约定：未认证/无权限 → 401/403 标准 `Result{code,message,data,traceId}`；非审批人操作任务 / 非发起人撤回 → **403**；非法定义/非法状态/已被处理（并发）/幂等冲突/空审批人 → **400**（`ErrorCode.PARAM_ERROR=400` 或 `BUSINESS_ERROR=1000`，HTTP 400）；实例/任务不存在或跨租户 → 404；所有列表只返回当前租户数据。
并发冲突 message 示例：`任务已被处理或不可操作（并发冲突），请刷新后重试` / `节点状态已变化（并发冲突），请刷新后重试`。

## 8. 并发与幂等（实现要点）

- 每个会改状态的审批动作（approve/reject/transfer/addSign/withdraw/timeout）**先 `SELECT ... FOR UPDATE` 锁 wf_instance 行**（`WfInstanceMapper.selectForUpdate`，显式 tenant），然后重新读取任务/节点最新状态。这样同一实例上的审批、撤回、超时自动通过完全串行化。
- 所有状态更新仍是**条件 UPDATE**：任务 `WHERE id=? AND tenant_id=? AND status='PENDING'`、节点 `WHERE id=? AND status='RUNNING'`，并 `version=version+1`；影响 0 行 → 抛冲突 400。实例更新也 `version=version+1`。
- 两审批人同时批准同一 ANY 节点：一个事务先拿到实例锁并完成节点/取消另一任务；另一个拿到锁后重读看到任务已 CANCELED → 400 冲突，不产生第二条推进；结果：1 个 APPROVED 任务、1 个 CANCELED 任务、1 条 APPROVE record、1 个 end 节点执行（H2 集成 + 真实 MySQL E2E 均验证）。
- 幂等：`wf_instance.uk_wf_instance_key_business (tenant_id, def_key, business_key)` 唯一 + 应用预查；第二次/跨版本同 businessKey 均 400；并发插入由唯一索引兜底（`DuplicateKeyException` → 400）。
- 应用事件异常不应改变审批结果：事件是 `ApplicationEventPublisher.publishEvent` 同步调用（内置日志监听器用 `@TransactionalEventListener(AFTER_COMMIT)`，仅在提交后打印）；业务监听器应保持轻量。

## 9. 领域事件

`WorkflowEvent(type, tenantId, instanceId, defKey, businessKey, taskId, nodeKey, action, status, actorId, detail, occurredAt)`，
通过 Spring `ApplicationEventPublisher` 发布（`WorkflowEventPublisher`）。监听方式：`@EventListener`（同步）或 `@TransactionalEventListener(phase=AFTER_COMMIT)`（提交后）。
内置 `WorkflowEventLogger` 在提交后输出 `[WORKFLOW_EVENT] type=...` 日志（真实 E2E 用它验证监听器收到 121 行、14 类事件）。

| type | 触发 |
| --- | --- |
| `INSTANCE_STARTED` | 新实例插入后（继续流转前） |
| `NODE_ENTERED` | 进入任意节点（含 START/CONDITION/END/APPROVAL，自动节点） |
| `TASK_CREATED` | 审批候选任务创建 / 转交或加签生成的新任务 |
| `TASK_APPROVED` | 审批通过（含后加签动作，另发 TASK_ADD_SIGNED） |
| `TASK_REJECTED` | 驳回 |
| `TASK_TRANSFERRED` | 转交原任务 |
| `TASK_ADD_SIGNED` | 后加签动作 |
| `NODE_APPROVED` | 自动节点完成 / 审批节点完成 / END |
| `NODE_REJECTED` | 审批节点被驳回 |
| `INSTANCE_APPROVED` | 到达 END，实例通过 |
| `INSTANCE_REJECTED` | TO_STARTER 驳回使实例结束 |
| `INSTANCE_CANCELED` | 发起人撤回 |
| `NODE_TIMEOUT_REMIND` | 超时提醒已发送 |
| `NODE_TIMEOUT_AUTO_APPROVE` | 超时自动通过并继续流转 |

注意：`NODE_ENTRY` 与 `NODE_APPROVED` 对 CONDITION/START/END 也会触发；`WorkflowEventLogger` 日志格式见报告证据。

## 10. 前端

- `src/types/workflow.ts`、`src/api/workflow.ts`：上面接口的类型化封装（Long id 保持 string）。
- `views/workflow/task/index.vue`（路由 `/workflow/task`，待办任务）：待办/已办两个 tab（`el-radio-group`）、任务计数、关键字搜索、ProTable 分页；点击「查看/审批」打开详情抽屉；PENDING 且 assignee 是自己时显示 通过/驳回/转交/加签（`v-auth` 各权限）；
  发起人是自己且实例 RUNNING 时显示「撤回流程」（`v-auth workflow:task:withdraw`）；操作通过 `ElMessageBox.prompt` 收集意见；成功后刷新详情、列表、计数。
- `views/workflow/instance/index.vue`（`/workflow/instance`）：状态/DictSelect（`workflow_status`）/defKey/关键字/只看我发起的/发起时间范围筛选；ProTable 分页；「发起流程」弹窗（选/输入 ACTIVE defKey、title、businessKey、businessType、`formData` JSON、`variables` JSON，做 JSON 对象本地校验）成功后打开详情；详情抽屉含发起人撤回（`workflow:instance:cancel`）。
- `views/workflow/definition/index.vue`（`/workflow/definition`）：定义列表/状态筛选；新增/编辑设计/发布/停用/新建版本/删除（v-auth，ConfirmDelete/ElMessageBox 二次确认）；设计器弹窗含 defKey/defName/remark + `WorkflowDesigner`；保存草稿 / 保存并发布。
- `views/workflow/definition/WorkflowDesigner.vue`：**AntV X6 2.9.7** 简化设计器。
  - 画布：`new Graph({container, width, height:560, grid, panning, mousewheel, connecting:{router:'manhattan', connector:'rounded', anchor:'center', allowBlank:false, allowMulti:true, snap...}})`；显式宽高（el-dialog 过渡期间容器高度可能为 0，X6 会把 inline 宽高写成 0 → 节点不可见；已修复并 resize 同步）；节点 zIndex=2、边 zIndex=1，保证端口圆点在连线之上可点击（修复了已有边覆盖端口导致拖线无反应）。
  - 节点：START/END/APPROVAL/CONDITION；右侧输入端口 + 左侧输出端口（`magnet:true`）；节点可拖拽（X6 内置）；从输出端口拖到目标输入端口生成边（`edge:connected` 新边→写 condition 空值）。
  - 属性面板：选中节点编辑名称、审批方式（ALL/ANY）、审批人规则类型+对应字段（userIds/roleCode/deptId/field）、超时秒数/动作、驳回策略；选中边编辑 condition；`el-input` 的双向绑定写回 cell data/标签。
  - 增删节点/删除选中边、JSON 文本框（`从画布同步` / `应用到画布`）——复杂条件可用 JSON 直接编辑；JSON 应用后重新渲染图。
  - `defineExpose({ getDefinition, setDefinition, applyJson, addNode, removeSelected })`；`getDefinition()` 从 X6 cells 生成 `{nodes,edges,settings}`（保留 `settings.rejectPolicy`），父页面保存/发布时提交的是该序列化结果。
  - 动态路由来自 V4 菜单（`componentPath`: `workflow/definition/index` 等）；`v-auth` 控制按钮；`workflow/status` 与 `workflow_task_status` 用 `DictTag`（字典来自 V8 种子）。
- 单测：`views/workflow/task/__tests__/WorkflowTask.spec.ts` 3（待办列表/计数/tab、通过操作 prompt→API→按钮隐藏、已处理任务无操作按钮）；`views/workflow/definition/__tests__/WorkflowDesigner.spec.ts` 3（X6 mock：初始定义序列化、加/删节点后的保存 payload、JSON 应用后 `getDefinition()` 等于编辑后定义）→ 前端 63 tests。

## 11. 已知边界

- 流程定义只支持**审批**类人工节点 + 条件网关 + 自动开始/结束；没有并行网关、没有动态循环（DAG 发布校验拒绝环）；`TO_PREVIOUS` 是运行期回溯，不改变定义 JSON。
- 审批人规则任一失败（空候选/角色无启用用户/负责人不存在/表单字段缺失）整次发起/推进的事务回滚并返回 400；需要配置正确。
- 超时扫描单实例轻量调度（无分布式锁；多实例 cron 可能重复触发，由 `reminded_at`/`timeout_at` + 实例锁/条件更新保证幂等，不会重复提醒或双推进）；`workflow.timeout.scan` 手动执行与定时执行等价。
- 条件表达式是自定义 DSL，不支持函数/方法/正则/in/字符串函数等；数字以 double 比较（金额精确业务判断请用整数分/字符串或自研扩展）。
- 设计器保存不持久化节点坐标（模型 = nodes+edges+settings；打开时按层自动布局）；`getDefinition()` 从图读取当前节点/边/设置；只是简化版设计器。
- 实例业务 data 都是 JSON；与 Stage 9 表单引擎的字段映射/渲染留待 Stage 9（当前表单仅以 JSON 文本输入并在详情展示）。
- 无“重新激活已驳回/已撤回实例”接口（同 businessKey 不可重新发起）；业务需重新发起请用新 businessKey。
- `wf_task_record.attachment_json` 已预留但本阶段不写；文件附件展示可由后续阶段通过签名 URL 接入。
- 事件是进程内 Spring 事件（非消息队列/Outbox）；event listener 失败不会回滚审批（`@TransactionalEventListener AFTER_COMMIT` 日志器只记录；同步 `@EventListener` 抛异常会影响事务，业务监听器需自行容错）。
