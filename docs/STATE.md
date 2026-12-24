# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-24（Asia/Shanghai）

## 当前目标

**Stage 9（表单引擎）已完成并通过验收**；下一步 Stage 10（CRM 业务模块），等用户明确指令后再从干净 `main` 开 `stage-10`。

## Stage 9 已完成

- **定义/版本**：`module-form` 落地 `wf_form_def` 版本化：DRAFT 可改、publish 后不可变（update/delete 400）、同 key 新版本自动 +1；`active_key` + `uk_wf_form_active` + 发布事务行锁 → **同 key 仅 1 ACTIVE**；`POST /form/definitions/{id}/disable` 归档 ACTIVE；旧版本（ARCHIVED）按 `(formKey, formVersion)` 仍可读。
- **Schema（13 类型）**：`TEXT/TEXTAREA/NUMBER/DATE/DATE_RANGE/SELECT(字典或静态)/RADIO/MULTI_SELECT/SUBTABLE/ATTACHMENT/CASCADER/SWITCH/DESCRIPTION`；字段 `required/disabled/indexed/defaultValue/props/rules`；规则 `required/minLength/maxLength/pattern/min/max/minItems/maxItems/minDate/maxDate/maxFiles` + message；跨字段 `validators`（复用 Stage 8 安全 DSL `ConditionExpression`，`$form.*`）；联动 `linkage`（`when→target: visible/disabled/required/options`，按序后者覆盖；隐藏丢弃值、禁用跳过校验、选项覆盖）；布局 `layout_json {columns 1..4, groups[{title,columns,fields}], spans}`；保存与发布均校验。详见 `docs/stage9-form-engine.md`。
- **校验/归一化**：`FormDataValidator`（后端）与 `frontend/src/utils/formSchema.ts`（`validateForm`）同顺序/同文案：默认值回填、空必填、长度/范围/正则/跨字段、子表逐行逐列、附件 `fileId` 形状、级联到叶子、DATE_RANGE 起止；消息汇总 `表单校验失败：errors.join("；")`；隐藏丢弃 / 禁用跳过；NUMBER 数字字符串归一。UI 验收断言 UI 摘要文本 == API 400 message。
- **实例/冗余列**：`form_instance`（form_key/form_name/form_version/business_key/data_json/status/wf_instance_id + 审计列）、`form_instance_field`（value_text/value_number/value_date + uk(tenant,instance,field_key)）；可索引类型 TEXT/TEXTAREA/NUMBER/DATE/DATE_RANGE/SELECT/RADIO/MULTI_SELECT/CASCADER/SWITCH（文本 indexed 须 maxLength ≤1000）；NUMBER→value_number、DATE→value_date、DATE_RANGE→value_date 起始日+`start~end`、MULTI_SELECT 逗号、CASCADER `/`、SWITCH true/false；`/form/instances` 支持 `fieldKey+fieldOp(eq|like|between)+fieldValue(+fieldValue2)`、formKey/businessKey/status/mine/keyword/时间筛选，带字段筛选时 formKey 必填且字段须 indexed（非法 400）；列表行 data=null，详情返回 `{instance{data}, schema, layout}` 且 schema 取实例记录的 form_version 版本。
- **审批流绑定**：`wf_instance` 新增 `form_key/form_version/form_instance_id`；`POST /workflow/instances` 新增可选 `formKey/formVersion`（version 必须 ACTIVE；按版本校验、同事务建 form_instance + 写索引 + 失败回滚）；无 formKey 走 Stage 8 旧路径（formSchema=null）；`$form.*` 条件与 `FORM_FIELD` 审批人沿用 Stage 8 语义（normalize 后 formData 仍平铺 schema 字段）；`GET /workflow/instances/{id}` 返回记录版本的 `formSchema/formLayout`；**待办改表单** `PUT /workflow/tasks/{id}/form-data`（新权限 `workflow:task:editform`，仅 assignee+PENDING+RUNNING+`settings.taskEditable=true`，重校验 → 更新 wf_instance/form_instance/索引 + FORM_UPDATE 记录 + TASK_FORM_UPDATED 事件）。
- **接口**：`/form/definitions` GET list/get / POST / PUT / DELETE / publish / disable（复用 V4 `form:definition:*` 5 权限）；`/form/instances` GET list/detail（`form:instance:list/detail`，V9 新增）；工作流增量接口见上；全部 `@PreAuthorize` + 显式 tenant；`@AuditLog(module="form")` 定义写 + `task-edit-form`；未使用/未扩散 `@DataScope`；跨租户按 id 404、无权限 403、未认证 401。
- **V9**（`V9__form_engine.sql`，真实 MySQL version=9 success=1，V1–V8 未改）：`wf_form_def.active_key`+uk；`form_instance`；`form_instance_field`（text 前缀索引 `value_text(191)`，首次真实迁移因 utf8mb4 全列索引超 3072 失败 → 修复后重跑）；`wf_instance` 三列+idx；新权限 5126–5128、菜单 1132–1134、字典 `form_instance_status`（type15/data46）、role1 授权（role_permission 126–128 / role_menu 132–134）。**真实库：权限 128（+3）、有效菜单 134（+3）；form 7 / workflow 15。**
- **前端**：`types/form.ts`、`api/form.ts`、`utils/formSchema.ts`（表达式 DSL TS 实现 + validateForm/computeFieldStates）；`components/FormRenderer.vue`（schema/layout/readonly/disabled；v-model 可见字段；expose validate/resetValidation/getData；只读标签/子表/附件签名下载）、`FormFieldControl.vue`（13 类型控件，字典 SELECT 复用 DictSelect、附件复用 FileUpload）；`views/form/definition/FormDesigner.vue`（13 类型拖拽/点击、画布重排、属性面板 key/label/必填/可索引/选项/字典/子表列 JSON/级联 JSON/规则/跨字段/联动/布局、JSON 预览、save/publish、expose）；`views/form/definition/index.vue`、`views/form/instance/index.vue`；`types/workflow.ts`/`api/workflow.ts` 增量；`WorkflowInstanceDetail` 只读 FormRenderer + hideForm；发起弹窗「绑定表单」；待办「编辑表单」块。
- **测试**：后端 **95**（89 基线 + `Stage9FormEngineIntegrationTests` 6：schema/发布不可变/单 ACTIVE、校验+联动+跨字段+子表/附件/级联、绑定+$form 条件+FORM_FIELD+旧路径、索引筛选+权限+跨租户、旧版本渲染、待办编辑）；前端 **15 files / 70 tests**（63 + FormRenderer 4 + FormDesigner 3）；`mvn -B -ntp spotless:check test`、`pnpm lint/format:check/test/build` 全绿。
- **真实 E2E**：`docs/evidence/stage9/e2e-summary.json` **76/76 PASS**（RID `1I9P5M`；setup V9/权限/菜单/列/字典 + F1–F7 + extra）；`ui-summary.json` **30/30 PASS**（RID `1IJGQT`，11 张截图：01 定义页/02 设计器/03 发布/04 13 类型/05 发起表单/06 详情只读表单/07 待办编辑表单/08 审批通过/09 实例列表/10 实例详情/11 旧版本渲染）；0 pageerror / 0 5xx；`pageErrors=[]`。**总体 PASS，FAIL 最小修复清单：无**（验收修复：V9 索引前缀；FormRenderer 内部 el-form-item 不带 prop 避免外层 el-form 误校验；测试断言/fixture 修正）。
- **文档**：`docs/stage9-form-engine.md`（schema 规范/表达式/接口/组件 API/设计器说明）、`docs/stage9-acceptance.md`、`docs/permission-matrix.md` §11、HANDOFF、README、frontend/README。

## 未完成 / 已知边界

- Stage 10 未开始（CRM 业务模块）。
- 表单引擎边界：无公式/计算字段/动态默认值/自定义脚本；联动 options 仅平铺（不支持 CASCADER 覆盖）；表达式无短路、求值异常时联动不命中/跨字段视为通过；筛选字段类型取 ACTIVE/最新定义、`like` 的 `%`/`_` 未转义、单次一个 fieldKey 条件、连接型文本超 1000 截断；附件只校验 fileId 形状（不校验文件归属，下载走签名 URL）；待办编辑仅 `taskEditable=true` 且 PENDING 处理人；未绑定 formKey 的历史实例仍只显示 JSON；没有实例批量迁移/删除 API；设计器为简化版（spans 通过 schema/layout JSON 保留，UI 提供列数/分组）。
- 既有约定不变：PageResult{list,total,page,size}、Long→String、Access 仅 Pinia 内存、Refresh 仅 sessionStorage、字典走接口、不引 Spring Cloud/XXL-JOB。
- 残留 data（详见 HANDOFF/验收报告 §7）：`wf_form_def` 29、`form_instance` 31（tenant2 fixture 2）、`form_instance_field` 83、`wf_instance` 带 form_key 29；`s9%` 用户 9 / 角色 6 / 字典 5；审计 module=form 63；字典 `form_instance_status`；权限 128/菜单 134；8080/5173 已停、Redis `auth:*` 已清；临时脚本 `/tmp/s9-e2e-acceptance.cjs`、`/tmp/s9-ui-smoke.cjs` 未提交。
- 失败重跑残留轮次：API E2E `1I8POI`/`1I9F2E`/`1I9P5M`（最终 PASS），UI `1IC73T`/`1IJGQT`（最终 PASS）；`docs/evidence/stage9/` 已被最终轮覆盖。

## 下一步：Stage 10 准备项

1. 从干净 `main` 新建 `stage-10`；读 HANDOFF、`docs/STAGES.md` Stage 10、本文件、`docs/stage9-acceptance.md`、`docs/stage9-form-engine.md`。
2. 基线：后端 **95 tests**、前端 **15 files / 70 tests**；JDK 21+ 跑 `mvn -B -ntp spotless:check test`；`pnpm lint/format:check/test/build` 全绿。
3. 冻结 V1–V9，新 DDL 只写 `V10+`；CRM 已有 `crm_customer`/V3/V5 demo 与 18 个 `crm:*` 权限；`@DataScope` 只用于 CRM 查询（不扩散）；不引 Spring Cloud / XXL-JOB。
4. 复用 Stage 8/9：CRM 合同/折扣审批通过 `formKey`+`businessKey` 发起（表单校验、`$form.*` 条件、`FORM_FIELD` 审批人）；`form_instance` 按 businessKey/可索引字段查询；模块间只走 service/事件；复用 @AuditLog/ProTable/DictSelect/DictTag/FormRenderer/签名 URL。
5. 范围：客户/联系人/商机/跟进 CRUD（数据权限 + 审计）、客户分配、跟进时间线、商机看板拖拽、高级筛选、导入导出（异步+进度+错误明细）、审批流联动（合同/折扣）、前端页面/看板/详情、集成测试。
6. PASS 后：`docs/stage10-acceptance.md` + `docs/evidence/stage10/` → HANDOFF 标 ✅ → 权限矩阵/STATE/README → commit → merge main --no-ff → tag `stage-10-done`。
