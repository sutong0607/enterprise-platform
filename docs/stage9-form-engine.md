# Stage 9 · 表单引擎（module-form）设计 / Schema 规范 / 组件 API

> 日期：2026-12-24（Asia/Shanghai）
> 范围：版本化 JSON-Schema 表单定义、表单渲染器、简化设计器、表单实例 + 可索引字段、与 Stage 8 审批流的绑定。
> 约束：V1–V8 迁移未改，新 DDL 全部在 `V9__form_engine.sql`；模块间只通过 service 接口（`FormBindingGateway`）交互；不扩散 `@DataScope`；不引 Spring Cloud / XXL-JOB。

## 1. 模块与依赖

- `module-form` 新增：
  - `form/schema`：`FormSchemaValidator`（定义 schema/layout 校验）、`FormDataValidator`（提交数据校验 + 归一化 + 联动状态）。
  - `form/service`：`FormDefinitionService`（版本生命周期）、`FormInstanceService`（实例保存/查询/索引/工作流网关实现）。
  - `form/controller`：`FormDefinitionController`（`/form/definitions`）、`FormInstanceController`（`/form/instances`）。
  - `form/entity|mapper|dto|config`：`wf_form_def`、`form_instance`、`form_instance_field`。
- 依赖方向：`module-form -> module-workflow`（复用 `ConditionExpression` 表达式引擎与 `FormBindingGateway` 端口）、`module-form -> module-iam`（`DictAdminService.options` 校验字典选项、`UserDirectoryService.displayName`）；`module-workflow` 不依赖 `module-form`（端口接口定义在 `workflow.service.FormBindingGateway`，由 `FormInstanceService` 实现）。
- `admin-api/pom.xml` 引入 `module-form`；`FormModuleConfig` 只扫描 `com.enterprise.platform.form.mapper`。
- 前端新增依赖：无（复用 Element Plus + `FileUpload` + `DictSelect`/`DictTag` + `ProTable` + `SearchForm`）。

## 2. 数据模型（V9）

`backend/admin-api/src/main/resources/db/migration/V9__form_engine.sql`（真实 MySQL version=9 success=1；V1–V8 未改）：

| 对象 | 变更 / 说明 |
| --- | --- |
| `wf_form_def`（V2 已有） | 新增 `active_key` + `uk_wf_form_active(tenant_id, active_key)`：ACTIVE 版本写 `form_key`，其余 NULL → **同 formKey 单 ACTIVE**；配合发布事务内 `SELECT ... FOR UPDATE` 锁同 key 所有版本。 |
| `form_instance` | 新表：`id, tenant_id, form_key, form_name, form_version, business_key, data_json(LONGTEXT 存 JSON 文本), status(SUBMITTED), wf_instance_id` + 审计列（`created_by/created_at/updated_by/updated_at/deleted/version`）；索引 `idx_form_instance_key(tenant, form_key, form_version, created_at)`、`idx_form_instance_business`、`idx_form_instance_wf`、`idx_form_instance_creator`。 |
| `form_instance_field` | 新表：`id, tenant_id, instance_id, field_key, value_text VARCHAR(1000), value_number DECIMAL(38,10), value_date DATETIME(3)` + 审计列；`uk_form_field_instance_key(tenant, instance_id, field_key)`；`idx_form_field_text(tenant, field_key, value_text(191))`（utf8mb4 索引长度保护）、`idx_form_field_number`、`idx_form_field_date`。 |
| `wf_instance` | 新增 `form_key VARCHAR(64) NULL`、`form_version INT NULL`、`form_instance_id BIGINT NULL` + `idx_wf_instance_form(tenant, form_key, form_version)`；未绑定表单的旧流程为 NULL。 |
| 权限 | 5126 `form:instance:list`、5127 `form:instance:detail`、5128 `workflow:task:editform`（module=workflow）。 |
| 菜单 | 1132「表单实例」C `/form/instance` → `form/instance/index`（父 1075 表单中心，权限 `form:instance:list`）；1133 F「详情」（父 1132，`form:instance:detail`）；1134 F「修改表单」（父 1069 待办任务，`workflow:task:editform`）。 |
| 授权 | 3 权限 / 3 菜单均授 `SUPER_ADMIN`(role1)：`sys_role_permission` 126–128、`sys_role_menu` 132–134。 |
| 字典 | `form_instance_status`（type 15；data 46 `SUBMITTED` 已提交）。 |

真实库计数：`sys_permission` **128**（125+3）、有效菜单 **134**（131+3）、role1 权限 128 / 菜单 134；`V9` 应用后权限点 `form` 7 个、`workflow` 15 个。

> 说明：`data_json` / `schema_json` / `layout_json` 使用 `LONGTEXT` 保存 Jackson 序列化的 JSON 文本（与既有 `wf_instance.form_data` 一致）；MySQL 端不依赖 JSON 列函数，筛选走索引表。

## 3. Schema 规范（`schema_json`）

### 3.1 顶层结构

```json
{
  "fields": [ { "key": "leaveType", "label": "请假类型", "type": "SELECT", "...": "..." } ],
  "validators": [ { "expression": "$form.endDate > $form.startDate", "message": "结束日期必须晚于开始日期" } ],
  "linkage": [ { "when": "$form.leaveType == \"SICK\"", "target": "sickNote", "visible": true, "required": true } ],
  "settings": { "taskEditable": true }
}
```

- `fields` 必填、非空数组，最多 200 个；`key` 正则 `^[A-Za-z_][A-Za-z0-9_]{0,63}$` 且唯一；`label` 非空 ≤64。
- `validators` / `linkage` 可选数组，各 ≤100；`settings` 可选对象，`taskEditable`（默认 false）为布尔。
- 校验任一处失败 → 统一 `BusinessException(PARAM_ERROR, 400)`，消息包含 `schema.fields[i].xxx` 路径。
- `schema_json` / `layout_json` 保存与发布时都校验；发布后版本不可变。

### 3.2 字段对象

| 属性 | 说明 |
| --- | --- |
| `key` / `label` / `type` | 必填；`type` 见 3.3 |
| `required` | 布尔；等价于追加一条 `{type:"required"}` 规则 |
| `disabled` | 布尔；默认禁用（联动可覆盖）；禁用字段保留值但**跳过校验**（隐藏字段则**丢弃值**） |
| `indexed` | 布尔；可索引字段，写入 `form_instance_field`；仅 3.4 允许类型 |
| `defaultValue` | 任意 JSON；提交时缺失或为 null 则回填（前后端一致） |
| `props` | UI/选项属性，见 3.5 |
| `rules` | 校验规则数组，见 3.6 |

### 3.3 字段类型（13 种）

| type | 含义 | 值形状 / 渲染 |
| --- | --- | --- |
| `TEXT` | 单行文本 | string / `el-input` |
| `TEXTAREA` | 多行文本 | string / `el-input type=textarea` |
| `NUMBER` | 数字 | number（数字字符串会被归一化为数字）/ `el-input-number` |
| `DATE` | 日期 | `yyyy-MM-dd` 字符串 / `el-date-picker` |
| `DATE_RANGE` | 日期区间 | `[start, end]`，两元素均 `yyyy-MM-dd` 且 start ≤ end / `el-date-picker type=daterange` |
| `SELECT` | 下拉（静态选项或**字典**） | string；`props.dictType` → 复用 `DictSelect`（`GET /system/dicts/options/{dictType}`） |
| `RADIO` | 单选 | string / `el-radio-group` |
| `MULTI_SELECT` | 多选 | string[]（去重）；`el-select multiple` |
| `SUBTABLE` | 子表（明细） | array<object>，每列是字段定义（`props.columns`，≤100 列，`props.maxRows` 默认 500、≤500） |
| `ATTACHMENT` | 附件 | array<{fileId:string, name?:string}>；上传复用 `FileUpload`（sha 秒传/分片），只读点击走 `GET /files/{id}/download` 签名 URL |
| `CASCADER` | 级联 | string[] 完整路径（到叶子）；`props.options` 树（≤5 层） |
| `SWITCH` | 开关 | boolean / `el-switch`（只读显示 是/否） |
| `DESCRIPTION` | 说明文本 | 不产出值；`props.description` 或 `label` 展示；不能 `required`/`indexed` |

**选项来源**：`props.options`（`[{label,value}]`，value 必须为非空字符串，≤100 项，value 唯一）或 `props.dictType`（字典 type，`^[A-Za-z0-9_-]{1,64}$`）；两者至少一个，**静态 options 优先**（若有）；`linkage.options` 可覆盖当前选项。字典值成员校验：前端在字典加载完成后与后端同样校验；字典无可用选项时返回“字段引用的字典 X 没有可用选项”。

**子表列**：`props.columns` 的元素与字段对象相同（`key/label/type/required/disabled/rules/props`），可用类型：TEXT/TEXTAREA/NUMBER/DATE/SELECT/RADIO/MULTI_SELECT/CASCADER/SWITCH/ATTACHMENT（不支持嵌套 SUBTABLE / DESCRIPTION；`indexed` 不支持）。

### 3.4 可索引字段与冗余列

- 允许 `indexed=true` 的类型：`TEXT, TEXTAREA, NUMBER, DATE, DATE_RANGE, SELECT, RADIO, MULTI_SELECT, CASCADER, SWITCH`；其余类型/子表列 `indexed` 直接 400。
- `TEXT/TEXTAREA` 若 `indexed=true`，**必须**有 `maxLength` 规则且 ≤1000（`value_text` 长度上限）；其它连接型文本超过 1000 会截断。
- 写入规则（实例保存/审批中编辑后重建，先物理删除旧索引行——索引是派生数据）：

| 字段类型 | `value_text` | `value_number` | `value_date` |
| --- | --- | --- | --- |
| TEXT/TEXTAREA/SELECT/RADIO | 值 | — | — |
| NUMBER | — | 数值 | — |
| DATE | — | — | 当日 00:00 |
| DATE_RANGE | `start~end` | — | 起始日 00:00 |
| SWITCH | `true` / `false` | — | — |
| MULTI_SELECT | `a,b`（逗号连接） | — | — |
| CASCADER | `a/b`（斜杠连接完整路径） | — | — |

- 查询筛选参数：`fieldKey` + `fieldOp`（`eq`|`like`|`between`，默认 eq）+ `fieldValue`（+ `fieldValue2`）。
  - 按 `formKey` 解析定义：优先 ACTIVE，否则取最新版本；字段必须存在且 `indexed=true`，否则 400（`表单字段不存在` / `字段未标记为可索引（indexed=true）`）。**带 `fieldKey` 时 `formKey` 必填**。
  - `NUMBER`：`eq` / `between`（值必须能解析为数字）；`DATE` / `DATE_RANGE`：`eq` / `between`（`yyyy-MM-dd`，按整天边界 `>= start 00:00 AND < end+1 00:00`）。
  - 文本型：`eq` / `like`（SQL `LIKE '%value%'`，通配符 `%`/`_` 生效）；`like` 不支持数字/日期；`between` 不支持文本。
  - 多值字段用 `like` 可命中单个选项；`eq` 为整串相等。

### 3.5 props

| 属性 | 适用 | 说明 |
| --- | --- | --- |
| `options` | SELECT/RADIO/MULTI_SELECT/CASCADER | 平铺选项（CASCADER 为树形，含 `children`） |
| `dictType` | SELECT/RADIO/MULTI_SELECT | 字典 type（走 `DictSelect`/字典 store） |
| `columns` / `maxRows` | SUBTABLE | 列定义 / 最多行数（1–500，默认 500） |
| `accept` | ATTACHMENT | 文件类型提示（如 `.pdf,image/*`） |
| `placeholder` / `description` | 任意 | 占位提示 / 帮助说明（DESCRIPTION 字段的正文） |

### 3.6 校验规则（`rules`）

`{ "type": "...", "value": ..., "pattern": "...", "message": "..." }`；`message` 非空时覆盖该规则的默认提示。

| type | value | 适用类型 | 默认提示 |
| --- | --- | --- | --- |
| `required` | — | 除 DESCRIPTION | `{label}不能为空` |
| `minLength` / `maxLength` | 整数 0–100000 | TEXT/TEXTAREA | `{label}长度不能少于{n}个字符` / `{label}长度不能超过{n}个字符` |
| `pattern` | `pattern` 字符串（Java 正则，`find()` 语义） | TEXT/TEXTAREA | `{label}格式不正确` |
| `min` / `max` | 数字 | NUMBER | `{label}不能小于{n}` / `{label}不能大于{n}` |
| `minItems` / `maxItems` | 非负整数 | MULTI_SELECT（去重后计数） | `{label}至少选择{n}项` / `{label}最多选择{n}项` |
| `minDate` / `maxDate` | `yyyy-MM-dd` | DATE | `{label}不能早于{date}` / `{label}不能晚于{date}` |
| `maxFiles` | 1–50 | ATTACHMENT | `{label}最多上传{n}个附件` |

- 额外内置：DATE_RANGE 的 start ≤ end → `{label}的开始日期不能晚于结束日期`；子表行 `{label}第{i}行...` 逐列递归同一套规则；附件条目 `{label}第{i}个附件缺少 fileId`；级联 `{label}必须选择到最后一级` / `{label}的值不在可选项内`。
- 类型错误消息：`{label}必须是文本`、`{label}必须是数字`、`{label}必须是日期（yyyy-MM-dd）`、`{label}必须是有效的日期（yyyy-MM-dd）`、`{label}必须是布尔值`、`{label}必须是数组`、`{label}必须是附件数组` 等。
- **每个顶层字段只取第一条错误**（字段顺序）；子表按行列顺序取第一条；`validators` 可继续追加错误。
- 汇总消息固定：`表单校验失败：{errors.join("；")}`（中文分号）。前端 `FormRenderer.validate()` 返回的 `message` 与后端 400 的 `message` 完全一致（验收中 UI 摘要文本与 API message 逐字相等）。

### 3.7 跨字段校验（`validators`）

```json
{ "expression": "$form.endDate > $form.startDate", "message": "结束日期必须晚于开始日期", "fields": ["endDate"] }
```

- `expression` 必填字符串（≤500），语法用 Stage 8 的 `ConditionExpression`（同一实现）；结果必须为布尔；可取 `$form.<fieldKey>`，也可直接用 `$<fieldKey>` 或其它上下文变量（`$form` 为整个表单数据）。
- 求值发生在字段校验之后，上下文取**归一化后的可见数据**（隐藏字段已丢弃、数字已归一）。
- 求值抛错（例如可选日期缺失导致 `null > null`）时**该条校验视为通过**；联动 `when` 求值抛错视为**不命中**。需要“缺值时提示”的规则请用必填 + 显式 `$form.x == null || ...` 写法。
- 未给 `message` 时默认 `表单跨字段校验失败`；`fields` 只是前端提示用的字段列表，不限制求值。

### 3.8 联动（`linkage`）

```json
{ "when": "$form.leaveType == \"SICK\"", "target": "sickNote",
  "visible": true, "disabled": false, "required": true,
  "options": [ { "label": "病假-门诊", "value": "C" } ] }
```

- 顶层按数组顺序求值；`when` 命中则把给出的 `visible/disabled/required/options` 应用到 `target`（后命中的规则覆盖先命中的值；未给出的属性保持原值/之前结果）。
- 基准：`visible=true`、`disabled=field.disabled`、`required=field.required || 有 required 规则`、`options` 初始为 `props.options`。
- `visible=false`：字段不渲染、值从 v-model 与归一化数据中删除、跳过校验；`disabled=true`：保留值但跳过校验；`required` 可覆盖必填；`options`（平铺数组）替换 SELECT/RADIO/MULTI_SELECT 的选项来源（包括字典字段）。
- `when` 使用同一表达式 DSL；求值异常 → 规则不命中。保存/发布时 `when` 语法非法 → 400。

### 3.9 表达式语法（复用 Stage 8 DSL，摘录）

```text
or      := and (("||" | "or") and)*
and     := compare (("&&" | "and") compare)*
compare := additive (("==" | "!=" | ">" | ">=" | "<" | "<=") additive)?
additive:= multiply (("+" | "-") multiply)*
multiply:= unary (("*" | "/" | "%") unary)*
unary   := ("!" | "not" | "-" | "+") unary | primary
primary := NUMBER | STRING | true | false | null | VAR | "(" or ")"
VAR     := "$" IDENT ("." IDENT)*
```

无函数/方法调用/反射；字符串单双引号 + `\n \t \r \\ \' \"` 转义；`&&`/`||` **两边都会求值**（无短路；前端已按同语义实现）；数字按 double 比较，字符串按字典序比较；缺失变量为 null；`==`/`!=` 对 null 与数字/字符串严格。前端 `src/utils/formSchema.ts` 的 `evaluateFormExpression` 逐条对齐。

### 3.10 `layout_json`

```json
{
  "columns": 2,
  "groups": [ { "title": "请假信息", "columns": 2, "fields": ["leaveType", "days"] } ],
  "spans": { "reason": 2 }
}
```

- `columns` 1–4（默认 2，栅格列数）；`groups[].columns` 可覆盖本组列数（分栏）；`groups` 可空/缺省；
  `groups[].fields` 必须引用存在的字段 key，且同一 key 不能出现在多个分组；
- 未出现在任何分组里的**可见字段**按 schema 顺序追加到最后一组；`spans[fieldKey]` 1–4 控制跨列（不超过组列数）；`layout` 可省略/null。
- 校验拒绝未知字段引用、重复字段、非法列数/span。

## 4. 数据校验与归一化（提交 / 审批中编辑同一函数）

1. 从 rawData 拷贝；对缺失/null 且定义了 `defaultValue` 的字段回填默认值（深拷贝）。
2. 计算联动状态（基于回填后的数据 + `$form` 上下文）。
3. 遍历 schema 字段顺序：
   - 不可见 → 丢弃，不校验；
   - `DESCRIPTION` → 忽略；
   - 禁用 → 保留原值，跳过校验/归一化；
   - 空值：`null/undefined/空白字符串/空数组/空对象`；必填 → `{label}不能为空`；非必填 → 略过且不写入结果；
   - 类型校验 + 归一化 + 规则校验（首条错误即停）。
4. `validators` 对归一化后的结果求值，追加错误。
5. 返回 `{data, errors}`；`data` **只包含可见且有值的 schema 字段**（整数 number、去重数组、附件只保留 `{fileId:string,name}`、子表只保留列 key）。

归一化：NUMBER 接受数值或数字字符串（`[+-]?digits/fraction/e`）→ number；日期必须合法 `yyyy-MM-dd` 且真实日期；DATE_RANGE 校验起止；SELECT/RADIO 成员校验；MULTI_SELECT 去重后检查 minItems/maxItems；CASCADER 校验到叶子；ATTACHMENT 检查 `fileId` 为字符串/数字并统一为 string；SWITCH 仅布尔；子表逐行逐列递归。

前后端一致性：`frontend/src/utils/formSchema.ts` 的 `validateForm()` 按同一顺序、同一文案构建错误；`FormRenderer.validate()` 返回 `{valid,data,errors,fieldErrors,message}` 并显示 `form-renderer-summary`（与后端 400 `message` 一致）。字典成员校验在字典已加载时执行（`dictOptions` 由字典 store 提供），未加载时跳过成员校验但必填/规则仍执行（服务端始终是最终权威）。

## 5. 表单实例与工作流绑定

### 5.1 生命周期（`FormDefinitionService`）

- `create`：校验 schema/layout → `formVersion = max(form_version) + 1`（含软删）→ DRAFT；同 formKey 新建即新版本。
- `update`：仅 DRAFT；`formKey` 不可改；重新校验后更新（含 layout/remark 的清空）；已发布不可改（400）。
- `delete`：仅 DRAFT（逻辑删）。
- `publish`：事务内 `SELECT ... FOR UPDATE` 锁同 formKey 所有版本 → 重校验 → 旧 ACTIVE 置 ARCHIVED、`active_key=NULL` → 本版 ACTIVE、`active_key=form_key`；唯一索引 `uk_wf_form_active` 兜底“单 ACTIVE”；非 DRAFT 发布 400。
- `disable`：ACTIVE → ARCHIVED + active_key=NULL（无需新权限，复用 `form:definition:publish`）；历史实例仍可读。
- 旧版本（ARCHIVED）通过 `(tenant, formKey, formVersion)` 永远可读：`GET /form/definitions/{id}`、表单实例详情、工作流详情都取**实例记录的 `form_version`** 对应 schema（不是当前 ACTIVE）。

### 5.2 发起绑定（`WorkflowEngineService.start` + `FormBindingGateway`）

- `POST /workflow/instances` 原有字段不变，新增可选 `formKey`、`formVersion`。
  - `formKey` 缺省：完全走 Stage 8 旧行为（`formData` 自由 JSON，`form_key/form_version/form_instance_id` 为 NULL，`formSchema` 为 NULL）。
  - `formVersion` 非空但无 `formKey` → 400。
  - 有 `formKey`：调用 `FormBindingGateway.createForStart`：按当前 ACTIVE 版本（或显式指定且必须为 ACTIVE 的 `formVersion`）→ `FormDataValidator` 校验/归一化 → 在同一事务插入 `form_instance`（`form_name` 快照、`business_key` 来自 `wf_instance.businessKey`、`status=SUBMITTED`）并写索引字段；失败直接 400 且不写任何实例。
  - `wf_instance` 写入 `form_key / form_version / form_instance_id`，`form_data` 存归一化后的数据；插入后 `linkInstance` 回填 `form_instance.wf_instance_id`。任一步失败 → 整个事务回滚（发起的事务边界与 Stage 8 一致）。
  - 幂等：仍由 `wf_instance.uk_wf_instance_key_business(tenant, def_key, business_key)` 保证（跨 defKey 版本）；重复键 400 且回滚表单实例。
- 条件与审批人：`buildVariables` 原本把 `formData` 平铺 + `form` 别名；归一化后的 formData 仍含 schema 字段 key，因此 `$form.days` 条件与 `FORM_FIELD` 的 `field: "approverId"` 自然可用（Stage 8 实现未改语义）。`variables` 同名仍覆盖 form 字段（Stage 8 原规则）。
- 详情：`GET /workflow/instances/{id}` 新增 `formSchema`、`formLayout`（按 `instance.formVersion` 快照）；`instance` 新增 `formKey/formVersion/formInstanceId`。旧实例（未绑定）两字段为 null。前端 `WorkflowInstanceDetail` 有 `formSchema` 时用 `FormRenderer` 只读渲染，否则保留原 JSON `<pre>`。
- `FormBindingGateway` 方法：`createForStart`、`linkInstance`、`snapshot`、`updateDataForTask`；`module-workflow` 通过 `ObjectProvider<FormBindingGateway>` 取（没有实现时带 `formKey` 的发起报 400，无 formKey 仍可用）。

### 5.3 审批中改表单（按配置）

- 记录版本 schema `settings.taskEditable === true` 才允许；前端待办详情在 `canAct`（当前用户是 PENDING 任务处理人）+ 该配置 + 存在 `formInstanceId` 时显示「编辑表单」按钮（`v-auth="'workflow:task:editform'"`）。
- `PUT /workflow/tasks/{id}/form-data`（权限 `workflow:task:editform`，`@AuditLog`）：任务必须 PENDING、当前用户必须是 assignee、实例 RUNNING；加实例行锁后调用 `gateway.updateDataForTask`（锁 `form_instance` 行 → 按记录版本 schema 重新校验 → 检查 `taskEditable` → 更新 `data_json` 并重写索引行）→ 更新 `wf_instance.form_data`（归一化）→ 写 `FORM_UPDATE` 操作记录 → 事件 `TASK_FORM_UPDATED`。
- 错误：非处理人 403；任务已处理/实例非 RUNNING 400（`BUSINESS_ERROR` 1000）；未开启 `未开启审批中编辑（settings.taskEditable=false）` 400；校验失败与发起同一套文案；校验失败/并发冲突时原数据不变。
- 只读/编辑：`FormRenderer` 在发起弹窗、工作流实例详情、待办详情、表单实例详情使用；编辑只在发起弹窗与待办编辑块。

## 6. 接口

所有接口返回 `Result{code,message,data,traceId}`；`Long → String`；分页 `PageResult{list,total,page,size}`；全部 `@PreAuthorize` + 显式 tenant；写定义 `@AuditLog(module="form", action="definition-create|update|delete|publish|disable")`；任务编辑 `@AuditLog(module="workflow", action="task-edit-form")`。

### 6.1 表单定义 `/form/definitions`

| 方法与路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /form/definitions?page&size&formKey&keyword&status` | `form:definition:list` | 分页；行中 `schema/layout` 为 null（大字段不随列表返回）；`keyword` 匹配 formKey/formName；`formKey` 精确；`status` DRAFT/ACTIVE/ARCHIVED |
| `GET /form/definitions/{id}` | `form:definition:list` | 含解析后的 `schema`、`layout`（任意状态，含 ARCHIVED） |
| `POST /form/definitions` | `form:definition:create` | body `{formKey, formName, schema, layout?, remark?}`；同 key 自动新版本（DRAFT） |
| `PUT /form/definitions/{id}` | `form:definition:update` | 仅 DRAFT；formKey 不可改；body 同上（可清空 layout/remark） |
| `DELETE /form/definitions/{id}` | `form:definition:delete` | 仅 DRAFT；已发布不可删 |
| `POST /form/definitions/{id}/publish` | `form:definition:publish` | 仅 DRAFT；旧 ACTIVE 归档 + 本版 ACTIVE |
| `POST /form/definitions/{id}/disable` | `form:definition:publish` | 仅 ACTIVE → ARCHIVED |

### 6.2 表单实例 `/form/instances`

| 方法与路径 | 权限 | 说明 |
| --- | --- | --- |
| `GET /form/instances` | `form:instance:list` | 参数：`page,size,formKey,businessKey,status,mine,keyword,startTime,endTime,fieldKey,fieldOp,fieldValue,fieldValue2`；`keyword` 匹配 formName/businessKey/formKey；时间对 `created_at`（`yyyy-MM-dd HH:mm:ss` / ISO 日期）；`mine=true` → `created_by=当前用户`；列表行 `data=null`（详情才返回数据） |
| `GET /form/instances/{id}` | `form:instance:detail` | 返回 `{instance(含 data), schema, layout}`；`schema` 来自实例记录的 `form_version`（不是最新版本）；跨租户/不存在 → 404 |

`fieldKey` 筛选规则见 §3.4；筛选的实现为 `EXISTS (SELECT 1 FROM form_instance_field f WHERE f.tenant_id = form_instance.tenant_id AND f.instance_id = form_instance.id AND f.field_key = ? AND ...)`（不跨表 JOIN 主查询，避免重复行）；`fieldKey` 对应的字段类型从 `formKey` 的 ACTIVE/最新定义的 schema 读取。

### 6.3 工作流接口增量（保持 Stage 8 兼容）

| 方法与路径 | 权限 | 说明 |
| --- | --- | --- |
| `POST /workflow/instances` | `workflow:instance:start` | 新增可选 `formKey`,`formVersion`；其余同 Stage 8；返回 `InstanceDetailView` 增加 `formSchema/formLayout`，`instance` 增加 `formKey/formVersion/formInstanceId` |
| `GET /workflow/instances/{id}` | `workflow:instance:list` | 绑定实例返回 `formSchema/formLayout`（记录版本快照）；未绑定为 null |
| `GET /workflow/instances` | `workflow:instance:list` | `InstanceView` 新增三个 form 字段（列表不返回 schema） |
| `PUT /workflow/tasks/{id}/form-data` | `workflow:task:editform`（V9 新增） | body `{formData: {...}}`；见 §5.3；返回更新后的 `InstanceDetailView` |

错误语义：跨租户按 id → 404；无权限 → 403；表单数据非法 → 400（统一 `表单校验失败：...`）；业务状态冲突（任务已处理/实例结束）→ HTTP 400 但业务码 1000（`BUSINESS_ERROR`，沿用 Stage 8）；审批流既有接口字段仅新增可选字段，无破坏性改动。

### 6.4 权限与数据范围

- V9 新增 3 个权限点（5126/5127/5128），菜单 1132/1133/1134，授予 SUPER_ADMIN；其余定义权限复用 V4 `form:definition:*` 5 个。
- 数据范围：**只做租户 + 业务归属**（显式 `tenant_id` 条件 + MyBatis-Plus 租户拦截器；`created_by` 记录创建人，列表支持 `mine=true`；详情做租户内存在性判断）；**未使用/未扩散 `@DataScope`**（仍仅 crm demo + `/system/users` list）。
- 跨租户行在列表/统计中不可见；按 id 读取返回 404（不泄漏存在性）；无相应权限 403/未认证 401。

## 7. 前端

### 7.1 `src/utils/formSchema.ts`

- `validateForm(schema, rawData, {dictOptions?}) → {valid,data,errors,fieldErrors,message}`：与后端 `FormDataValidator` 同顺序/同文案；默认值回填、联动状态、隐藏丢弃、禁用跳过、跨字段/子表/附件/级联校验。
- `computeFieldStates(schema,data) → Record<key,{visible,disabled,required,optionsOverride?,dictType?}>`。
- `evaluateFormExpression(expression, context)`：Stage 8 DSL 的 TS 实现（变量路径、算术、比较、`&&||!`、`and/or/not`、转义字符串；无函数调用）。
- 其它：`cloneJson`、`fieldLabel`、`fieldType`、`isEmptyValue`、`hasRequiredRule`、`allowedRuleTypes`、`canIndexField`、`optionLabel`。

### 7.2 `components/FormRenderer.vue`

```ts
props: { schema: FormSchemaModel|null, layout?: FormLayoutModel|null, readonly?: boolean, disabled?: boolean }
v-model: Record<string, unknown>              // 只含可见字段的数据；联动隐藏字段自动从 v-model 移除；默认值自动回填
defineExpose({ validate(): FormValidationResult, resetValidation(), getData() })
```

- 布局：按 `layout.columns` 栅格；`groups`（标题 + 组列数 + 字段顺序）；`spans` 跨列；未分组字段补在末尾。
- 编辑：`FormFieldControl` 按类型渲染（文本/多行/数字/日期/区间/下拉(静态或字典 `DictSelect`)/单选/多选/级联/开关/附件 `FileUpload`/子表 `el-table` 可增删行）；`readonly` 时改为只读文本、选项 label、`DictTag`/字典标签、子表只读表格、附件 `el-link`（点击调 `GET /files/{id}/download` 获取签名 URL 新窗口打开）。
- 校验：`validate()` 设置每字段错误与顶部 `el-alert`（`data-testid="form-renderer-summary"`，文本=后端同文案）；改字段会清除对应错误；`resetValidation()`。
- 字典：加载 schema 中所有 `props.dictType`（含子表列）到字典 store；`validate()` 传入 `dictOptions`。
- `data-testid`：`form-renderer`、`form-field-<key>`、`form-readonly-<key>`、`form-readonly-subtable`、`form-renderer-summary`。
- 注意：表单内 `el-form-item` **不带 `prop`**，不与外层（发起弹窗）`el-form` 的 `validate()` 冲突；错误由本组件自行管理。

### 7.3 `components/FormFieldControl.vue`

`props: {field, modelValue, disabled?, state?}`，`emit update:modelValue`；`state`（`optionsOverride`/`dictType`）来自 `computeFieldStates`。附件值 `[{fileId,name}]`，上传成功事件 `uploaded` 推入；超过 `maxFiles`/禁用时不显示上传；移除按钮。`data-testid` 位于外层 `form-field-<key>`。

### 7.4 `views/form/definition/FormDesigner.vue`

```ts
props: { modelValue: FormDesignerModel, saving?: boolean, formKeyLocked?: boolean }
// FormDesignerModel = { formKey, formName, remark, schema: FormSchemaModel, layout: FormLayoutModel }
emits: update:modelValue(value), save(payload), publish(payload)
defineExpose({ addField(type), selectField(index), removeSelected(), getPayload() })
```

- 左侧 13 种字段类型：可**拖拽**到画布（HTML5 dragstart/drop，`data-testid="designer-palette-<TYPE>"` / `designer-canvas`）或点击添加；画布字段可拖拽重排；`designer-field-<key>` 选中。
- 属性面板：字段标识（key 修改会同步 layout/spans/linkage/validator 引用）、字段名称、占位/说明；必填/可索引（TEXT 勾选可索引自动补 `maxLength:200`）；选项来源 静态/字典；选项增删；CASCADER 树形 JSON；SUBTABLE 列 JSON + maxRows；ATTACHMENT accept；校验规则新增/删除（类型由字段类型过滤、数字/日期/正则/自定义 message）；跨字段校验列表；联动规则列表（when/target/显隐/禁用/必填/选项覆盖 JSON）。
- 布局：全局列数 1–4、分组（标题/列数/字段多选）、删除分组；添加分组自动填默认标题。
- 工具条：JSON 预览（`designer-json-preview`，`{schema,layout}` pretty JSON，随编辑实时更新）、「保存草稿」(`designer-save`)、「保存并发布」(`designer-publish`)。
- 使用流程：表单定义页点「新增表单」→ 填 formKey/formName → 拖拽/点击字段 → 选中字段配置 → 可加校验/联动/布局 → 保存草稿或保存并发布；在列表对 ACTIVE 行点「新建版本」会回填现有 schema/layout 到新 DRAFT（formKey 锁定），修改后发布 → 旧版本自动 ARCHIVED。
- 保存/发布由页面 `views/form/definition/index.vue` 调 API（DRAFT 用 `PUT`，新建用 `POST` + 可选 `publish`）；失败保留弹窗并显示后端消息。

### 7.5 页面与工作流联动

- `views/form/definition/index.vue`：ProTable（formKey/keyword/status 筛选）+ 状态标签 + 操作（编辑设计/发布/删除草稿、新建版本、停用、确认弹窗）；设计器弹窗；`data-testid` 见脚本（`form-definition-*`）。
- `views/form/instance/index.vue`：ProTable 筛选（formKey/businessKey/keyword/status 字典/只看我的/时间/关键字段 fieldKey+op+value(+value2)）；详情抽屉用 `FormRenderer` 只读渲染 + 原始 JSON 展开；`data-testid`：`form-instance-table`、`form-instance-filter-key`、`form-instance-field-key`、`form-instance-field-value`、`form-instance-detail-drawer`、`form-instance-detail`、`form-instance-open-<id>`。
- 发起流程弹窗（`views/workflow/instance/index.vue`）：流程定义下方新增「绑定表单」（ACTIVE 表单下拉，可选）；选中后 `GET /form/definitions/{id}` 取 schema/layout → `FormRenderer` 编辑；未选表单保留原 JSON `formData` 输入（完全兼容）。提交时调用 `renderer.validate()`；非法则不请求并显示同款消息；成功后仍打开实例详情。
- `WorkflowInstanceDetail.vue`：`formSchema` 存在时用只读 `FormRenderer`；否则原 `<pre>` JSON（`data-testid=workflow-detail-form` 保留）；新增 `hideForm` prop（待办编辑时隐藏只读块）。
- 待办页（`views/workflow/task/index.vue`）：`canEditForm = canAct && settings.taskEditable===true && formInstanceId`；显示「编辑表单」（`v-auth workflow:task:editform`）→ `FormRenderer` 可编辑块（`task-form-editor`）→ 保存调 `PUT /workflow/tasks/{id}/form-data` → `afterAction` 刷新详情/列表/计数；`task-form-save` / `task-form-cancel`。
- `types/form.ts`、`api/form.ts`；`types/workflow.ts` 增加 form 字段与 `formSchema/formLayout`；`api/workflow.ts` 增加 `updateTaskFormData`。

## 8. 测试与验收

- 后端：`Stage9FormEngineIntegrationTests` 6 条：定义校验 + 发布不可变 + 单 ACTIVE；数据校验/联动/跨字段/子表/附件/级联；工作流绑定 + `$form.*` 条件 + `FORM_FIELD` + 旧路径兼容；可索引字段筛选 + 权限 + 跨租户；旧版本实例渲染；待办改表单（taskEditable/assignee）。
  基线 89 → **95 tests**（`mvn -B -ntp spotless:check test`）。
- 前端：`FormRenderer.spec.ts` 4 条（渲染/默认值/必填；范围/正则/跨字段同文案；联动显隐/必填/禁用/选项变化 + 隐藏丢弃；只读）；`FormDesigner.spec.ts` 3 条（拖拽+属性+保存/发布；规则/跨字段/联动/布局配置；JSON 预览/删除字段）。
  基线 13 files/63 tests → **15 files / 70 tests**；`pnpm lint` / `format:check` / `build` 通过。
- 真实环境：API E2E **76/76**（RID `1I9P5M`，`docs/evidence/stage9/e2e-summary.json`）；Playwright UI smoke **30/30**（RID `1IJGQT`，`ui-summary.json`，11 张截图）；验收报告见 [stage9-acceptance.md](./stage9-acceptance.md)。

## 9. 已知边界

- 无公式/计算字段、无动态默认值（仅静态 `defaultValue`）、无字段级自定义校验器（仅规则 + 跨字段表达式）；`pattern` 使用 Java/JS 正则，个别语法差异（lookbehind/Unicode 属性）需自行保证兼容。
- 联动 `options` 只支持平铺 `[{label,value}]`（CASCADER 树形覆盖不支持）；选项覆盖仅对 SELECT/RADIO/MULTI_SELECT 生效；联动按顺序应用、后命中覆盖。
- 表达式无短路；求值异常时联动不命中、跨字段校验视为通过（见 §3.7/3.8）；请在规则中显式处理 null。
- 筛选解析字段类型取 ACTIVE 或最新版本定义：旧版本字段类型变化后的按字段筛选以最新定义类型为准（索引列按写入时类型存储）；`like` 的 `%`/`_` 未转义；单次只支持一个 `fieldKey` 条件；`value_text` 连接型超过 1000 截断。
- 附件仅校验 `fileId` 形状（字符串/数字），不在表单模块内校验文件归属；下载使用文件中心签名 URL（`GET /files/{id}/download` 获取）；上传组件要求 `ops:file:upload` 权限。
- 单个 formKey 的发布由行锁 + 唯一索引串行化；同一实例的并发编辑由 `form_instance` 行锁 + `wf_instance` 锁串行化；没有跨实例批量编辑/迁移；不支持把已发布实例改回 DRAFT 或删除实例。
- 待办改表单仅当记录版本 `settings.taskEditable=true`；已结束/已处理任务不可改；历史未绑定 `formKey` 的流程实例没有表单 schema 渲染，仍显示 JSON（Stage 8 兼容）。
