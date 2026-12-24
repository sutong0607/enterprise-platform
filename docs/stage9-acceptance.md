# Stage 9 验收报告 · 表单引擎（module-form）

> 日期：2026-12-24（Asia/Shanghai）
> 验收对象：Stage 9 · 表单引擎（schema 版本化 + 渲染器 + 设计器 + 实例/冗余列 + 审批流绑定）。
> 设计 / schema 规范 / 接口 / 组件 API：[docs/stage9-form-engine.md](./stage9-form-engine.md)。

## 0. 结论

- 功能：`module-form` 落地版本化 JSON-Schema 表单定义（13 种字段类型、校验规则、跨字段表达式、联动、栅格/分组/分栏布局；DRAFT 可改 / 发布不可变 / 同 key 单 ACTIVE）；
  `form_instance` + `form_instance_field` 实例与可索引字段冗余列；`FormRenderer`（只读/编辑、前后端同文案校验）、简化设计器（拖拽/属性/校验/联动/布局/JSON 预览/保存/发布）、表单定义/实例页面；
  审批流绑定（`wf_instance.form_key/form_version/form_instance_id`、发起时按版本校验、`$form.*` 条件、`FORM_FIELD` 审批人、审批详情按记录版本只读渲染、待办按 `settings.taskEditable` 编辑表单）。
- **验收：PASS（F 1–7 全部通过）；FAIL 最小修复清单：无。**
  - 真实环境 API E2E：**76/76 checks**，RID `1I9P5M`（`docs/evidence/stage9/e2e-summary.json`）。
  - 真实环境 Playwright UI smoke：**30/30 checks**，RID `1IJGQT`，11 张截图（`ui-summary.json`，`docs/evidence/stage9/01…11*.png`）。
  - 后端门禁：`mvn -B -ntp spotless:check test` → **95 tests / 0 failures / 0 errors**（89 基线 + 6 新增）。
  - 前端门禁：`pnpm test` → **15 files / 70 tests**（13 files/63 基线 + 7 新增）；`pnpm lint` / `pnpm format:check` / `pnpm build` 全绿。

## 1. 验收项逐项结果（F）

| # | 验收项 | 结果 | 证据（API E2E + UI smoke） |
| --- | --- | --- | --- |
| 1 | 按 schema 渲染：字段类型 / 联动 / 校验正确 | **PASS** | API：schema 含 13 种类型（TEXT/TEXTAREA/NUMBER/DATE/DATE_RANGE/SELECT(字典)/RADIO/MULTI_SELECT/SUBTABLE/ATTACHMENT/CASCADER/SWITCH/DESCRIPTION），layout 栅格/分组/跨列、validators 与 4 条 linkage 返回；全类型合法数据发起成功；必填聚合消息、长度/范围/跨字段/字典选项、联动显隐（PERSONAL 丢弃 hidden 值 / SICK 必填 sickNote）、选项覆盖（SICK 时子类型 C/D，旧 A 被拒）、禁用跳过校验均符合预期。UI：发起弹窗 13 种字段控件分别渲染（text/textarea/number/date/date-range/dict-select/radio/multi-select/subtable/attachment/cascader/switch/description），DATE 默认值回填 2026-05-01/2026-05-03；病假说明初始隐藏 → 选“病假”显示 → 切回“事假”再次隐藏（截图 04、05；检查见 `ui-summary.json`）。 |
| 2 | 提交非法值 → 前后端同样报错 | **PASS** | API：`days=11` + `endDate<startDate` → HTTP 400，`表单校验失败：请假天数不能大于10；结束日期必须晚于开始日期`；被拒后不产生实例。UI：发起弹窗 days=11 点提交 → 前端摘要 `表单校验失败：请假天数不能大于10`；同一 payload 直调 API 返回相同 message；`ui-summary.evidence.parity.equal === true`；前端校验失败未发起请求（parity 实例 0 条）。后端另验证空必填聚合消息 `表单校验失败：请假类型不能为空；姓名不能为空；请假天数不能为空；开始日期不能为空；结束日期不能为空`。 |
| 3 | 请假表单绑定流程发起：节点显示对应表单并可提交 | **PASS** | API：`POST /workflow/instances` 带 `formKey` → `formKey/formVersion=1/formInstanceId` 写入；`$form.days=5>3` 命中 longLeave，`FORM_FIELD` 用表单 `approverId` 解析审批人（assigneeType=FORM_FIELD），审批通过 → APPROVED；`days=2` 走默认边 shortLeave，USER 审批人；发起失败事务回滚、修正后同 businessKey 可重试；不带 `formKey` 的 Stage 8 旧路径仍成功且 `formSchema=null`。UI：发起弹窗选 ACTIVE 表单 → 渲染 7 字段（默认日期、联动、病假必填）→ 非法 11 天被拦截 → 改 5 天提交成功 → 实例详情只读渲染（请假类型=事假、天数=5）→ 待办详情同一渲染 → 通过（截图 05、06、07、08）。 |
| 4 | 改 schema（发新版本）后，旧实例仍按旧版本渲染 | **PASS** | API：v1（`请假天数 V1`，无 extra）→ 旧实例；同 key 发 v2（`请假天数 V2`，max 5，新增必填 extra）→ v1 ARCHIVED、仅 1 个 ACTIVE；旧表单实例详情仍 `formVersion=1` + V1 schema + V1 分组 layout；旧流程详情仍 `formVersion=1` + 旧 formSchema/formLayout；旧定义仍可读；新实例走 V2（缺 extra 400；新增 max 校验 `请假天数 V2不能大于5`）；旧实例索引 days 仍 2。UI：/form/instance 打开旧实例详情显示“请假天数 V1”且不含“请假天数 V2”；新实例详情显示“请假天数 V2”+“扩展信息”（截图 11）。 |
| 5 | 冗余列 / 可索引字段：可按其查询筛选 | **PASS** | API：`form_instance_field` 实际写入 `days=5→value_number`、`leaveType=PERSONAL→value_text`、`startDate=2026-06-01→value_date`；`days between 4..6` 精确命中长假日实例；`leaveType eq SICK` 精确命中 2 条病假实例；`startDate eq/between`、`keyword`、`mine=true`（发起人 6 条 / admin 0 条）、时间范围（含未来 0 条）全部正确；非 indexed 字段筛选 → 400 `未标记为可索引`，不存在字段 → 400，非法数字/日期/不支持的 op → 400；列表行 `data=null`。UI：实例页 formKey 过滤显示 UI 实例；详情只读渲染“事假/4 天”；fieldKey=days eq 4 + formKey → 表格精确 1 行动态筛选（截图 09、10）。 |
| 6 | 跨租户 / 越权访问实例 → 被拒 | **PASS** | API：仅有 `form:instance:list` 的 viewer：列表 200、实例详情 403、创建表单定义 403；未认证访问实例 401；直接在 MySQL 写入 tenant_id=2 的 `form_instance` 与 `wf_form_def` 行后：本租户 admin 按 id 读 → 404、404；跨租户行不出现在本租户列表 keyword/统计（total 不变）。后端集成测试同样覆盖（跨租户 404 + list 不变）。 |
| 7 | 设计器拖拽生成 schema：可保存、可发布新版本 | **PASS** | UI（`ui-summary.json`）：真实 Chromium HTML5 拖拽（`nativeDrag=true`）把 TEXT 字段拖入画布生成 `field_1`；属性面板改 label=请假事由；JSON 预览实时含新 label/type；保存并发布 v1 → ACTIVE；在列表点“新建版本”回填 schema → 改 label=请假事由 v2 → 发布 v2 → v1 ARCHIVED、v2 ACTIVE；API 回读发布后 schema 字段 label 正确。截图 01、02、03（另 `check 设计器发布新版本 v2` / `API 回读…`）。API E2E 同时验证设计器产物 JSON 的 DRAFT 保存/修改/发布 v1/新建发布 v2（v1 ARCHIVED、单 ACTIVE）。 |

**总体：PASS。FAIL 最小修复清单：无。**（验收中发现并已修复的缺陷见 §5。）

## 2. 用例清单

### 2.1 后端新增 6（总 95）

`Stage9FormEngineIntegrationTests`（H2 + 真实 MockMvc/Spring 事务）：

1. `schemaValidationPublishIsImmutableAndSingleActiveIsEnforced` —— 13 类字段 schema/layout 校验通过；重复 key/未知类型/坏正则/坏联动表达式/未知 target/未知 layout 字段/可索引子表/可索引文本缺 maxLength/SELECT 无选项/min>max 均 400；DRAFT 可改；发布后 update/delete 400；同 key 新版本 v2 发布 → v1 ARCHIVED、状态 ACTIVE 仅 1 条；disable → 无 ACTIVE；DRAFT 删除与版本号不复用。
2. `formDataValidationLinkageCrossFieldAndSubmitsRecords` —— 空必填聚合文案、范围/长度/跨字段、联动显隐/必填/选项覆盖/禁用、子表行校验、级联路径、附件 maxFiles/fileId、失败不建实例、同 businessKey 重试成功。
3. `workflowStartValidatesFormDrivesConditionAndFormFieldApprover` —— 发起时校验、`$form.days` 条件分支、`FORM_FIELD` 审批人、表单实例/索引写入与 link、审批详情 formSchema/formLayout、非法提交回滚、非 ACTIVE 版本拒绝、`formVersion` 无 `formKey` 400、不带 formKey 的旧路径兼容。
4. `indexedFieldFilteringPermissionsAndTenantIsolation` —— 数值/日期/文本 eq/like/between 筛选；bad filter 400 列表；businessKey/keyword/mine/status/time 过滤；仅 list 权限 403 详情/创建；viewer 仅可列表；跨租户（DB 注入 tenant2 行）读 404 且列表 total 不变。
5. `oldInstancesKeepRenderingWithTheirRecordedFormVersionSchema` —— v1 实例、v2 发布后旧 form/workflow 详情仍 V1 schema/layout；v1 定义 ARCHIVED 可读；新发起走 v2（缺必填 400、max 5 文案）、旧索引值未变。
6. `pendingTaskFormEditIsGatedByAssigneeAndTaskEditableSetting` —— 非 assignee 403；assignee 改表单成功并同步 wf_instance.form_data/索引/记录 FORM_UPDATE；非法编辑 400 原值不变；任务已处理 400；`taskEditable=false` 400。

### 2.2 前端新增 7（总 15 files / 70 tests）

- `src/components/__tests__/FormRenderer.spec.ts`（4）：全字段类型渲染 + 默认值 + 必填校验/摘要文案；范围/正则/跨字段（与后端同文案顺序，另纯函数日期/范围断言）；联动显隐/必填/禁用/选项覆盖 + 隐藏值从 v-model 丢弃；只读渲染（label/标签/开关/子表表格，无编辑控件）。
- `src/views/form/definition/__tests__/FormDesigner.spec.ts`（3）：调色板 dragstart→canvas drop 生成字段、属性面板改 label、保存/发布 emitted payload；校验规则、跨字段 validator、联动规则、布局分组配置；JSON 预览实时同步、removeSelected 移除字段。

### 2.3 真实环境验收

- API E2E 脚本（临时 `/tmp/s9-e2e-acceptance.cjs`，76 checks）：setup（V9/权限/菜单/新列/字典）+ F1–F7 + extra（审计、列表过滤、ACTIVE 不可删、坏 schema 400）。
- UI smoke 脚本（临时 `/tmp/s9-ui-smoke.cjs`，30 checks）：见 §1 证据；`pageerror=[]`、`serverErrors=[]`；11 张截图。

## 3. 关键实现与约束核对

| 约束 | 核对 |
| --- | --- |
| V1–V8 不可改 | `git diff` 仅新增 `V9__form_engine.sql`；V1–V8 文件未变。真实 MySQL Flyway 从 8 → 9 success=1。 |
| 新 DDL 只写 V9+ | 新表 `form_instance`、`form_instance_field`；ALTER `wf_form_def`（active_key + uk）、`wf_instance`（3 列 + idx）；种子 3 权限/3 菜单/1 字典 type+1 data。 |
| 不引 Spring Cloud / XXL-JOB | 无新 Maven/前端依赖（前端无新增 package）；未引入新中间件。 |
| 模块间只走 service/事件 | `module-workflow` 不含 `module-form` 依赖；端口 `FormBindingGateway` 定义在 workflow，由 `module-form` 的 `FormInstanceService` 实现；`FormDataValidator` 使用 `DictAdminService.options`、`UserDirectoryService.displayName`，不跨模块查表。 |
| 不扩散 `@DataScope` | 新增代码无 `@DataScope`；仍仅 crm demo + `/system/users` list。 |
| 前后端校验一致 | 同顺序/同文案/同默认值/同隐藏丢弃/同 `message` 前缀；UI 验收逐字对比 `uiSummary === apiMessage`；整表 30/30。 |
| 审批流既有接口兼容 | 只新增可选字段；无 `formKey` 请求走原逻辑；Stage 8 89 基线测试全部通过（最终 95）。 |
| 权限 + 租户 | 所有新接口 `@PreAuthorize` + 显式 tenant 谓词；跨租户 404；无权限 403；未认证 401；`@AuditLog` 定义写 + task-edit-form。 |
| 复用 | `@AuditLog`、文件 `FileUpload` + 签名下载 URL、`DictSelect`/`DictTag`、`ProTable`/`SearchForm`/`EditDialog`、Stage 8 条件 DSL（后端复用 `ConditionExpression`；前端同语法 TS 实现）、X6 设计器教训（本阶段设计器为 DOM 拖拽，未改 X6）。 |

## 4. 真实验收门禁

| 门禁 | 结果 |
| --- | --- |
| 后端 `mvn -B -ntp spotless:check test`（backend/） | **95 tests / 0 failures / 0 errors / BUILD SUCCESS**（Stage9FormEngineIntegrationTests 6 + 原 89） |
| 前端 `pnpm lint` | 通过（0 errors/0 warnings） |
| 前端 `pnpm format:check` | 通过（All matched files use Prettier code style） |
| 前端 `pnpm test` | **15 files / 70 tests passed**（原 13/63 + FormRenderer 4 + FormDesigner 3） |
| 前端 `pnpm build`（vue-tsc + vite build） | 通过 |

> 运行时需 `JAVA_HOME` 指向 JDK 21+（本机为 JDK 25，Maven 默认 Java 8 会导致 spotless/记录编译失败）。

## 5. 验收中发现并修复的问题

1. **V9 真实 MySQL 索引过长**：`form_instance_field` 的 `idx_form_field_text(tenant_id, field_key, value_text)` 在 utf8mb4 下超 3072 字节（`Specified key was too long; max key length is 3072 bytes`），Flyway 首次执行到 `CREATE form_instance_field` 中止，V9 history 记 success=0。修复：索引改为前缀 `value_text(191)`；清理该次本地失败迁移留下的 `form_instance`/`wf_instance`/`wf_form_def` 部分对象并删除 success=0 的 history 行后重新启动，Flyway v9 success=1（**仅本地修复失败迁移，不是手改业务 schema；V1–V8 未动**）。V9 最终内容已修正，后续干净库可直接执行。
2. **FormRenderer 内 `el-form-item` 的 `prop` 被发起弹窗的外层 `el-form.validate()` 误校验**：真实 UI 提交时报 `leaveType is required`（外层 `startForm` 没有该字段），导致合法/非法校验都进不到 `FormRenderer.validate()`。修复：表单渲染器内部 `el-form-item` 不再设置 `prop`，仅由 `FormRenderer.validate()` 管理 `error`/必填星号；UI 复测提交/同文案通过。属于真实产品缺陷，已修复并回归（前端 70 tests + UI 30/30）。
3. **测试脚本断言修正（非产品缺陷）**：E2E 的 `leaveType=SICK` 断言误要求 businessKey 含 `SICK`（短假实例 key 为 FLOW-SHORT）；跨租户 fixture id 固定值重跑撞主键 → 改为按运行时生成；验收报告中的双版本消息使用标签 `请假天数 V2` 原样。修正后 76/76。

## 6. 证据文件（`docs/evidence/stage9/`）

- `e2e-summary.json` / `e2e-summary.md`：**76/76**，RID `1I9P5M`；含 setup 的 V9/权限/菜单/表列/字典证据、F1–F7 每项 checks、`evidence.parity*`、`evidence.version`、`evidence.fields`、`evidence.designer`。
- `ui-summary.json` / `ui-summary.md`：**30/30**，RID `1IJGQT`；含 `evidence.parity {uiSummary, apiMessage, equal:true}`、`evidence.fixtures`、`evidence.startedInstance`。
- 截图 11 张：`01-form-definitions.png`（表单定义页）、`02-form-designer.png`（拖拽+属性+JSON 预览）、`03-designer-published.png`、`04-all-types-renderer.png`（13 类型渲染）、`05-start-form-renderer.png`（请假表单/默认日期/联动）、`06-workflow-detail-bound-form.png`（实例详情只读表单）、`07-task-edit-form.png`（待办编辑表单）、`08-task-approved.png`、`09-form-instances.png`（实例列表）、`10-form-instance-detail.png`（实例详情只读）、`11-old-version-render.png`（旧版本 V1 渲染）。
- 临时脚本 `/tmp/s9-e2e-acceptance.cjs`、`/tmp/s9-ui-smoke.cjs`（未提交，与 Stage 7/8 惯例一致）。

## 7. 本地验收残留（仅 data / 未手改 schema；8080 与 Vite 5173 验收后已停）

- Flyway 当前 version=9 success=1；`sys_permission` **128**、有效菜单 **134**、role1 权限 128 / 菜单 134；`form` 权限 7、`workflow` 权限 15；字典 `form_instance_status` 1 类型 + 1 data。
- `wf_form_def` 29 行、`form_instance` 31 行（其中 tenant_id=2 的跨租户验收 fixture 2 行）、`form_instance_field` 83 行、`wf_instance` 带 `form_key` 29 行。
- 验收用户 `s9%` 9 个、角色 `S9%` 6 个、字典 `s9%` 5 个类型；`sys_audit_log` module=form 63 行；`wf_task/wf_node_exec/wf_task_record` 新增若干（E2E 请假流程/版本流程/UI 请假流程）。
- 覆盖的验收轮次（失败重跑留下的数据，均同一批 fixture 命名）：API E2E RID `1I8POI`、`1I9F2E`、`1I9P5M`；UI smoke RID `1IC73T`、`1IJGQT`；租户 2 的 2 组跨租户行（`form_instance` 2 + `wf_form_def` 2）。最终 PASS 证据为 `1I9P5M` / `1IJGQT`。
- 未手工改业务 schema：仅 Flyway V9 + API/测试数据；另 §5.1 的失败迁移本地修复（清理部分对象与失败 history 行）；Redis 验收后清 `auth:*`；8080/5173 已停。

## 8. 已知边界

- 无公式/计算字段、无动态默认值、无字段级自定义脚本校验（仅规则 + `validators` + 联动）；`pattern` 依赖 Java/JS 正则共性。
- 联动 `options` 只覆盖平铺选项（SELECT/RADIO/MULTI_SELECT）；CASCADER 树形覆盖不支持；联动按数组顺序、后者覆盖前者。
- 表达式无短路；求值异常：联动不命中、跨字段校验视为通过；空值需用必填 + 显式 null 判断。
- 筛选字段类型按 ACTIVE/最新定义解析（旧版本字段类型变化以最新为准）；`like` 的 `%`/`_` 未转义；单次仅一个 `fieldKey` 条件；连接型 `value_text` 超 1000 截断。
- 附件只校验 `fileId` 形状，不做文件归属校验；下载通过文件中心签名 URL；上传需要 `ops:file:upload`。
- 待办编辑仅 `settings.taskEditable=true` 的记录版本且当前 PENDING 处理人；历史未绑定 `formKey` 的实例仍只有 JSON（只读兼容）。
- 发布串行化用同 key 行锁 + `uk_wf_form_active`；没有批量迁移实例版本、没有删除/恢复表单实例 API；没有跨实例批量编辑。
- 设计器为简化版：字段拖拽（调色板→画布、画布内重排）、属性/规则/联动/布局/JSON 预览；不是完整低代码公式/事件脚本 IDE；`spans` 目前通过 schema JSON 或已保存 layout 保留，设计器 UI 提供列数/分组配置。

## 9. Stage 10 准备项（CRM 业务模块）

1. 从干净 `main` 新建 `stage-10`；先读 HANDOFF、`docs/STAGES.md` Stage 10、`docs/STATE.md`、本报告与 `docs/stage9-form-engine.md`。
2. 基线：后端 **95 tests**、前端 **15 files / 70 tests**；`pnpm lint/format:check/build` 全绿；保持 V1–V9 冻结，新 DDL 只写 `V10+`。
3. 复用 Stage 8/9：CRM 合同/折扣等发起审批时传 `formKey` + `businessKey`（由表单引擎校验，条件 `$form.*`/`FORM_FIELD` 可读表单字段），通过 service/事件调用，不跨模块查表；表单实例列表按 `businessKey` 关联业务。
4. Stage 10 范围：客户/联系人/商机/跟进 CRUD（数据权限 + 审计）、客户分配、跟进时间线、商机看板拖拽、高级筛选、导入导出（异步 + 进度 + 错误明细）、与审批流联动（合同/折扣）、前端页面/看板/详情、集成测试。
5. 约束延续：`@DataScope` 只用于 CRM 查询（按现有约定，不扩散到无关管理列表）；`@PreAuthorize` + 租户归属；Long→String、PageResult、错误规范；不引 Spring Cloud / XXL-JOB。
6. 验收：数据范围差异、审计、拖拽更新、导入成功 + 错误明细、异步进度、审批流转、复用通用组件；输出 `docs/stage10-acceptance.md` + `docs/evidence/stage10/` → HANDOFF 标 ✅ → 权限矩阵/STATE/README → commit → 合并 main（--no-ff）→ tag `stage-10-done`。
