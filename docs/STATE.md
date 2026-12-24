# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-24（Asia/Shanghai）

## 当前目标

**Stage 8（审批流引擎）已完成并通过验收**；下一步 Stage 9（表单引擎），等用户明确指令后再从干净 `main` 开 `stage-9`。

## Stage 8 已完成

- **定义**：`module-workflow` 实现 `wf_def` 版本化：DRAFT 可改；publish 后不可变（update/delete 400「不可变」）；同 defKey 新版本自动 +1（max 含软删）；`wf_def.active_key` + 唯一索引 + 事务 `SELECT ... FOR UPDATE` 锁同 key + 旧 ACTIVE 归档 → **同 key 仅 1 ACTIVE**；`POST /workflow/definitions/{id}/disable` 停用（ARCHIVED，无需新权限，用 `workflow:definition:publish`）。
  JSON 校验（保存+发布）：`nodes`（START/APPROVAL/CONDITION/END）+ `edges`；恰好 1 START、≥1 END、唯一 key、可达性、Kahn **无环 DAG**、CONDITION 恰好 1 条默认边+其余条件、表达式语法、审批人规则结构、timeout 1~2592000、rejectPolicy 枚举、非条件节点出边不得带 condition。
  定义接口：`GET /workflow/definitions`（defKey/keyword/status）、`GET/{id}`（含 definition）、`POST`、`PUT /{id}`（仅 DRAFT、defKey 不可改）、`DELETE /{id}`（仅 DRAFT）、`POST /{id}/publish`、`POST /{id}/disable`；权限复用 V4 `workflow:definition:*`。
- **执行/状态机**：`WorkflowEngineService`。实例 RUNNING→APPROVED/REJECTED/CANCELED；节点 `wf_node_exec` RUNNING→APPROVED/REJECTED/CANCELED；任务 PENDING→APPROVED/REJECTED/TRANSFERRED/CANCELED。START/CONDITION/END 自动节点；CONDITION 依次求值出边 condition、首个 true 命中、否则默认边（记录 branch_target）。
  会签 ALL：`approve_count>=required_count`；或签 ANY：存在非 ADD_SIGN 的 APPROVED 且无 PENDING ADD_SIGN；节点完成取消其余 PENDING→继续。驳回策略 settings/节点 `rejectPolicy`：`TO_STARTER`（默认，实例 REJECTED）/`TO_PREVIOUS`（重开最近上一 APPROVAL 节点，visit_no+1，实例 RUNNING；无则 REJECTED）。转交=原任务 TRANSFERRED + 同节点目标 PENDING TRANSFER；**后加签**=当前任务视为 APPROVED + 同节点 ADD_SIGN PENDING，required_count+1/approve_count+1，不自动完成；撤回仅发起人（instance cancel 或 task withdraw 入口同逻辑），RUNNING 节点/PENDING 任务→CANCELED，非发起人 403。
  超时：节点 timeoutSeconds + timeoutAction `REMIND`（给 PENDING 审批人发站内信 TODO「审批超时提醒：…」linkUrl `/workflow/task`，落库+WS；reminded_at 每节点一次）或 `AUTO_APPROVE`（节点 APPROVED/timeout_at、PENDING 任务 CANCELED、record TIMEOUT_APPROVE、继续）；`WorkflowTimeoutJobHandler`(`workflow.timeout.scan`) → `WorkflowTimeoutService.scanDue()`（跨租户 due + 每节点 TenantContext 快照）→ `handleTimeout`（独立事务+实例锁重验）；V8 种子 `sys_job` id=3 每分钟由 JobScheduler 执行 / `POST /ops/jobs/3/execute` 手动触发。
  并发：每个变更动作先 `SELECT ... FOR UPDATE` 锁 `wf_instance` 再重读任务/节点；任务 WHERE status=PENDING、节点 WHERE status=RUNNING 条件更新 + version+1；0 行→400 冲突。真实并发 approve → `[200,400]`、APPROVE 记录 1、end 节点 1。幂等：`uk_wf_instance_key_business(tenant_id,def_key,business_key)` + 预查，跨版本同 businessKey 仍 400。
  事件：`WorkflowEvent` via `ApplicationEventPublisher`；内置 `WorkflowEventLogger` `@TransactionalEventListener(AFTER_COMMIT)`；14 类事件（INSTANCE_STARTED/APPROVED/REJECTED/CANCELED、NODE_ENTERED/APPROVED/REJECTED、TASK_CREATED/APPROVED/REJECTED/TRANSFERRED/ADD_SIGNED、NODE_TIMEOUT_REMIND/AUTO_APPROVE）；E2E 日志 121 行 14 类、H2 listener 捕获。
- **条件 DSL**：自研 `ConditionExpression`（无 SpEL/反射/函数/方法调用）；`$var/$form.x/$vars.x/$starterId/$starterDeptId/$defKey/$businessKey/$instanceId`，variables 覆盖 form 同名；字面量/比较/`&&||!`（and/or/not）/算术/括号/字符串转义；缺失变量→null；类型严格；语法错误保存/发布 400、求值错误 400；文法见 `docs/stage8-workflow.md` §5；`WorkflowExpressionTest` 7。
- **审批人规则** `ApproverResolver`：USER / ROLE（roleCode→启用角色+启用用户）/ DEPT_LEADER（deptId 可选默认发起人部门→leader_id）/ STARTER_MANAGER（部门负责人；本人则沿 parent_id 向上，max 20）/ FORM_FIELD（合并变量，单值/逗号/数组）；空或错误 400 回滚；`UserDirectoryService` 新增 5 个跨模块查询方法（不跨模块查表）。
- **接口**：实例 `GET /workflow/instances`（page/size/status/startedBy/mine/defKey/keyword/startTime/endTime）、`POST /workflow/instances`（defKey/businessKey/title?/businessType?/formData?/variables?）、`GET /{id}`（InstanceDetailView: instance, definition 快照, nodes, tasks, records）、`POST /{id}/withdraw`（workflow:instance:cancel）；任务 `GET /workflow/tasks/todo|done|counts`（workflow:task:list）、`POST /{id}/approve|reject`（task:approve/reject）、`/transfer`（task:transfer）、`/add-sign`（task:addsign）、`/withdraw`（task:withdraw）。
- **前端**：`types/workflow.ts`、`api/workflow.ts`；`views/workflow/{task,instance,definition}/index.vue`；`views/workflow/components/WorkflowInstanceDetail.vue`（表单/变量/节点时间线/任务表/流转记录）；`WorkflowDesigner.vue`（**AntV X6 2.9.7**：显式 width/height+resize、节点 zIndex=2/边 zIndex=1、拖节点、端口拖线、属性面板、JSON 编辑、保存草稿/保存并发布、`getDefinition()` 含 settings.rejectPolicy）；待办/已办 tab+counts、审批 prompt 操作、已处理隐藏；实例筛选与发起弹窗；定义列表 CRUD/发布/停用/新建版本。全部动态路由由 `/auth/me` workflow 菜单映射，按钮 `v-auth`，状态 `DictTag`（workflow_status + V8 workflow_task_status）。
- **V8**（只新增 migration，V1–V7 未改；真实 MySQL version=8 success=1）：`wf_def.active_key`+uk；`wf_node_exec` 新表；`wf_task.node_exec_id`+idx；`wf_instance.uk_wf_instance_key_business`；`sys_job` id3 流程超时扫描；`workflow_task_status` 字典（type14，data41–45）。**无新增权限/菜单**：复用 V4 workflow:* 14 权限+15 菜单节点；权限总数仍 125、有效菜单 131；role1 workflow 权限 14/菜单 15。
- **测试**：后端 **89**（57 基线 + 18 = `Stage8WorkflowIntegrationTests` 11 + `WorkflowExpressionTest` 7）；前端 **13 files / 63 tests**（57 基线 + WorkflowTask 3 + WorkflowDesigner 3）；`mvn -B -ntp spotless:check test`、`pnpm lint/format:check/build` 全绿。
- **真实 E2E**：`docs/evidence/stage8/e2e-summary.json` **52/52 PASS**（10 项 + extra 定义生命周期/待办查询；RID `1GJES1`）；`ui-summary.json` **13/13 PASS**（RID `1GREYV`，9 图：X6 节点可见（>20px 高）、端口拖线 1→2、拖节点位移、设计器 JSON 编辑保存发布、实例详情、发起弹窗、待办列表/详情/UI 通过、0 JS 异常/0 5xx）。**总体 PASS，FAIL 最小修复清单：无**。报告 `docs/stage8-acceptance.md` + 设计 `docs/stage8-workflow.md`。
- 验收修复真实问题：① X6 在 el-dialog 中初始高度 0（X6 把 inline 高写成 0）→ 传显式 width/height+resize → 节点可见；② 已有边覆盖 START 输出端口 → 节点 zIndex=2、边 zIndex=1 → 连线成功；③ 设计器 `collectDefinition` 漏 settings（rejectPolicy 丢失）→ 保留 settingsState；④ prompt 返回类型/radio 测试/FakeGraph 构造参数等 TS/lint 修正。

## 未完成 / 已知边界

- Stage 9 未开始（表单引擎）；V2 已有 `wf_form_def`，`module-form` 空壳；V4 有 `form:definition:*` 5 权限与菜单；新 DDL 只写 `V9+`。
- 流程引擎边界：JSON 仅审批节点+条件网关+START/END（无并行网关/结构循环/动态循环）；TO_PREVIOUS 是运行期回溯不改 DAG；审批人解析失败 400 回滚；DSL 无函数/方法/in/正则/字符串函数，数字按 double 比较；设计器不持久化坐标（自动布局）；表单仅 JSON 文本（Stage 9 接入）；无重新发起已拒/撤回实例；attachment_json 预留；事件是进程内 Spring 事件（非 MQ/Outbox）；超时调度单实例轻量（无分布式锁，reminded_at/timeout_at+实例锁保证幂等）。
- `@DataScope` 边界未变（仅 crm demo + `/system/users` list）；所有 workflow 接口 `@PreAuthorize` + tenant；V1–V7 未改；未手改库。
- 残留 data（详见 HANDOFF/验收报告 §7）：`wf_def` 19、`wf_instance` 17、`wf_task` 26、`wf_node_exec` 48、`wf_task_record` 20；用户 `s8e2e_{a,b,c}_1gjes1` 3 + 角色 `S8E2E_1GJES1`；`sys_notification` 9；`sys_job` 3（id3 超时扫描，next_run_at 由调度器）；字典 workflow_task_status 1 类型+5 data；审计 module=workflow 若干；Stage7 残留保留；8080/5173 已停；Redis auth:* 已清。临时脚本 `/tmp/s8-e2e-acceptance.cjs` `/tmp/s8-ui-smoke.cjs` 未提交。
- 既有约定不变：PageResult{list,total,page,size}、Long→String、Access 仅 Pinia 内存、Refresh 仅 sessionStorage、字典走接口、不引 Spring Cloud/XXL-JOB。

## 下一步：Stage 9 准备项

1. 从干净 `main` 新建 `stage-9`；读 HANDOFF、`docs/STAGES.md` Stage 9、本文件、`docs/stage8-workflow.md`。
2. 盘点 V2 `wf_form_def`（form_key/form_name/form_version/status/schema_json/layout_json，uk tenant+form_key+form_version）与 V4 `form:definition:*` 5 权限、菜单；`module-form` 空壳；V1–V8 不可改，新 DDL 只写 `V9+`。
3. 范围：表单定义 JSON Schema（字段类型/校验/联动/布局）+ 版本；渲染器（只读/编辑）；实例 JSON+关键字段冗余列；与审批流节点绑定；设计器（Formily-Vue 或简化）；数据权限。
4. 与 Stage 8 集成：`wf_instance.form_data`/`variables_json`、条件 DSL `$form.*`、`FORM_FIELD` 审批人读表单字段；旧实例按旧版本渲染；保持 Stage 8 接口兼容。模块间只通过 service 接口/事件；复用 @AuditLog、文件签名 URL、DictSelect/DictTag、ProTable、设计器经验（显式 X6 尺寸/zIndex 踩坑）；不扩散 @DataScope。
5. 基线：后端 89、前端 13 files/63 tests；lint/format/build 全绿；测试覆盖 schema 渲染/校验/版本/越权。
6. PASS 后：`docs/stage9-acceptance.md` + `docs/evidence/stage9/` → HANDOFF 标 ✅ → 权限矩阵/STATE/README → commit → merge main --no-ff → tag `stage-9-done`。
