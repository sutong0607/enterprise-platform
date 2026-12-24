# Stage 11 · 报表与数据看板（module-report）

> 日期：2026-12-24（Asia/Shanghai）→ 2026-12-25 跨零点验收
> 结论：F1–F8 全量 PASS；见 [docs/stage11-acceptance.md](./stage11-acceptance.md) 与 `docs/evidence/stage11/`。

## 1. 范围与架构

新增模块 `backend/module-report`（`com.enterprise.platform.report.*`，40 个 Java 源文件），由 `admin-api` 依赖；
`module-report` 依赖 `common`、`module-iam`（`UserDirectoryService`：角色/用户/部门查找）与 `module-message`
（`NotificationService`、`JobService`、`JobHandler`、`JobScheduler`）。跨模块只走 service / 事件，不查对方表。
不引入 Spring Cloud / XXL-JOB；数据库只读查询用 JDBC，不注册 MyBatis Mapper。

- 新增后端依赖：`com.github.jsqlparser:jsqlparser:5.2`（用于 SELECT AST 校验与租户谓词注入；该版本已在
  MyBatis-Plus 3.5.17 的传递依赖中）；`org.apache.poi:poi-ooxml:5.4.1`（复用 Stage 10 的 SXSSF 导出经验）。
- 新增前端依赖：`echarts@6.1.0`（首次接入 AGENTS 技术栈里的 ECharts，按需注册
  Line/Bar/Pie + Grid/Legend/Tooltip + CanvasRenderer；无其他新依赖）。
- V11 是唯一新增迁移：`backend/admin-api/src/main/resources/db/migration/V11__report_dashboard.sql`；
  V1–V10 文件未改（`git diff main..stage-11 -- '*/db/migration/V[1-9]__*' '*/db/migration/V10__*'` 为空）。
- `@DataScope` **未**用于本模块（仍只在 CRM 与既有 `/system/users` 列表）。数据集的行/列权限是 report 自己的
  `report_access_rule` + `ReportAccessResolver` 语义。
- 所有读写接口 `@PreAuthorize` + 显式 `tenant_id` 归属（MyBatis-Plus 租户插件兜底）；写接口 `@AuditLog(module="report")`。

## 2. V11 数据模型（真实 MySQL version=11 success=1）

| 表 | 用途 | 关键列 |
| --- | --- | --- |
| `report_dataset` | 数据集定义 | `dataset_name`、`description`、`sql_template`、`params_json`、`fields_json`、`timeout_seconds`、`max_rows`、`cache_seconds`；审计/逻辑删/乐观锁 |
| `report_access_rule` | 按角色配置的行过滤 + 隐藏列 | `dataset_id`、`role_id`、`rule_type`(ALL/SELF/DEPT/CUSTOM)、`row_column`、`filter_expr`、`hidden_columns`；`uk_report_rule_role(tenant,dataset,role)` |
| `report_dashboard` | 看板 | `dashboard_name`、`description`、`grid_cols`(默认 12)、`status`(DRAFT/PUBLISHED)、`visible_roles_json`、`share_enabled`、`share_token`(唯一)、`refresh_seconds`、`cache_seconds`、`published_at` |
| `report_widget` | 看板组件 | `dashboard_id`、`title`、`widget_type`(METRIC/LINE/BAR/PIE/TABLE)、`dataset_id`、`params_json`、`field_map_json`、`options_json`、`pos_x/pos_y/width/height`、`sort_no` |
| `report_subscription` | 定时订阅 | `subscription_name`、`target_type`(DASHBOARD/DATASET)、`target_id`、`cron_expression`、`recipients_json`、`channels`、`params_json`、`enabled`、`job_id`、`last_run_at/last_status/last_message` |
| `report_snapshot` | 订阅运行快照 | `subscription_id`、`trigger_type`(SCHEDULE/MANUAL)、`status`、`title`、`summary`、`snapshot_json LONGTEXT`、`recipient_count`、`notified_count`、`error_message` |

全部表带 `tenant_id / created_by / created_at / updated_by / updated_at / deleted / version`（`BaseReportEntity`）。
索引每表单表 ≤2；H2 测试镜像在 `admin-api/src/test/resources/test-schema.sql`（同样包含 DROP 以便多测试上下文重初始化）。

## 3. 数据集 SQL 安全护栏

`ReportSqlValidator`（`report.sql`）+ `ReportTablePolicy`（`report.service`）在 **保存与执行** 两处都校验：

1. **单条平铺只读 SELECT**：必须以 `SELECT` 开头且全句只有一个 `SELECT`；拒绝 `;`、`--`、`/* */`、`#` 注释、
   `${}` 字符串拼接、`@` 会话/用户变量、空字符。
2. **禁止关键字/函数**（不区分大小写，字符串字面量与反引号标识符除外）：INSERT/UPDATE/DELETE/DROP/ALTER/CREATE/
   TRUNCATE/MERGE/REPLACE/RENAME/GRANT/REVOKE/CALL/EXECUTE/PREPARE/DEALLOCATE/HANDLER/LOCK/UNLOCK/SHUTDOWN/KILL/
   LOAD/INTO/OUTFILE/DUMPFILE/INFILE/UNION/INTERSECT/EXCEPT/WITH/FOR/PROCEDURE/SLEEP/BENCHMARK/LOAD_FILE/GET_LOCK/
   RELEASE_LOCK/MASTER_POS_WAIT/PASSWORD 等。
3. **JSqlParser 5.2 结构校验**：语句必须是 `PlainSelect`；`withItems`、`forClause`(`FOR UPDATE`) 禁止；`FROM` 与每个
   `JOIN` 的右项必须是物理 `Table`（禁止子查询/表函数）；JOIN 只允许 INNER / LEFT（拒绝 RIGHT/FULL/CROSS/NATURAL/
   SEMI/APPLY/STRAIGHT）；不允许跨库/schema 表引用。`WHERE ... IN (SELECT ...)` 等子查询由“单 SELECT”规则拦截。
4. **表白名单**：`platform.report.allowed-table-prefixes` 默认 `crm_,sys_`；`denied-tables` 默认拒绝
   `sys_user,sys_user_role,sys_role_permission,sys_role_menu,sys_menu,sys_config,sys_file,sys_file_upload,sys_notification*,
   sys_job,sys_job_log,sys_audit_log,sys_login_log,sys_tenant` 等敏感/系统表（均可 env 覆盖）。表必须通过
   `DatabaseMetaData` 检查存在 **`tenant_id` 列**，否则拒绝（如 `sys_tenant`）。
5. **租户谓词注入**：执行前 `ReportSqlValidator.prepare()` 遍历 FROM 与 JOIN 基础表，为每张表生成
   `<alias>.tenant_id = :tenantId`（有 ON 的 JOIN 注入到 ON 表达式，其余进 WHERE），与原始 WHERE 用括号 AND 组合。
   模板里的 `OR 1=1` 无法绕过（真实 E2E F2 用 tenant 2 夹具行验证）。
6. **参数只绑定不拼接**：模板只接受 `:name` 命名占位符，`NamedParameterJdbcTemplate` 绑定；参数名须
   `[A-Za-z_][A-Za-z0-9_]*`；保留名 `tenantId/currentUserId/userDeptIds` 不可声明（`:tenantId` 可由模板额外使用）。
   SQL 中引用但未声明的参数在保存时 400。类型：STRING/NUMBER/DATE/DATETIME/BOOLEAN，按类型强转（`BigDecimal`、
   `java.sql.Date`、`Timestamp`）；缺省值生效，必填缺失 / 类型不匹配 / 未知参数均 400。
7. **执行限制**：`JdbcTemplate.setQueryTimeout(timeoutSeconds)`（数据集级 1–60s，默认 15）、
   `setMaxRows(maxRows+1)` 探测截断（1–5000，默认 1000）；超时转成 400 `查询超时（超过 N 秒）…`；超出返回
   `truncated=true, rowCount=maxRows`。SQL 执行失败返回 400（不泄漏堆栈，仅根因首行，≤300 字符）。
8. **返回结构**：`dataSource`(`report`/`primary`) + `columns[{name,label,type}]` + `rows` + `rowCount` + `maxRows`
   + `truncated` + `durationMs` + `cached`。列名为结果列别名统一 **小写**（H2/MySQL 行为一致）；`fields` 定义可覆盖
   显示名/类型；重复列名加 `_2`；Long/BigInteger/BigDecimal 归一为 JSON 数字（Long→BigDecimal 避免全局 Long→String）。

## 4. 行列权限（`report_access_rule`）

- 语义：**无任何规则** → 拥有 `:execute` 权限者可查全部租户内结果（默认放开）；有规则但当前用户角色**未命中** →
  403 `当前角色未配置该数据集的行级权限，无法查询`；命中多角色规则用 **OR** 合并；命中 `ALL` 则放开行；隐藏列为
  命中规则 `hidden_columns` 的并集（即使 ALL 也隐藏）。
- `SELF`：`<row_column> = :currentUserId`；`DEPT`：`<row_column> IN (:userDeptIds)`，部门范围 = 本人部门 + 启用
  子部门子树（`UserDirectoryService.listActiveDepts()` 计算，无部门时绑定空集合 → `IN (NULL)` 无结果）。
- `CUSTOM`：自由布尔表达式，仅允许 `:currentUserId`、`:userDeptIds`、`:tenantId` 与已声明数据集参数；保存时经
  同一 token/注释/单语句校验 + `parseCondExpression`；含 `:userDeptIds` 时自动绑定部门集合。
- `row_column` 仅允许 `col` 或 `alias.col`；`hidden_columns` 仅允许简单标识符（逗号分隔，≤100）。
- 保存为**事务性整体替换**（`ReportAccessRuleMapper.deleteByDataset` 物理删除 + 新增；唯一键覆盖全部行）。
- 提供 `GET/PUT /report/datasets/{id}/rules`（`rpt:dataset:rule`），写操作 `@AuditLog(action="dataset-rules-save")`。
- 快照/订阅以**订阅创建者**的 TenantContext（`CurrentUser(createdBy, tenant)`）执行，因此继承创建者的行列权限。

## 5. 只读报表数据源（REPORT_DB_*）

- 配置前缀 `platform.report.read-only-datasource`，由 `application.yml` 读取环境变量：

| 环境变量 | 默认 | 说明 |
| --- | --- | --- |
| `REPORT_DB_URL` | 空 | 直接 JDBC URL（优先）；空则用 HOST/PORT/NAME 拼 MySQL URL |
| `REPORT_DB_HOST` / `REPORT_DB_PORT` / `REPORT_DB_NAME` | 空 / 3306 / 空 | 拼 `jdbc:mysql://host:port/db?...&serverTimezone=Asia/Shanghai` |
| `REPORT_DB_USER` / `REPORT_DB_PASSWORD` | 空 | 独立账号凭据（不落库、不写日志） |
| `REPORT_DB_DRIVER` | MySQL 默认驱动 | 可覆盖（测试用 H2） |
| `REPORT_DB_POOL_SIZE` | 5 | Hikari `report-readonly-pool` 最大连接数（上限 20） |

- URL 与 HOST 都为空 → **回退主库**（`dataSource=primary`）；配置后启动独立 Hikari 池（`setReadOnly(true)`，
  MySQL URL 还执行 `connectionInitSql = SET SESSION TRANSACTION READ ONLY`）。启动日志一行：
  `Report datasource: report (separate read-only pool, url=..., user=a***)`（只掩码用户名，不打印密码）。
- 查询结果 `dataSource` 字段与每次查询日志 `report-query datasetId=... datasource=report ...` 标明本次实际使用的数据源；
  `GET /report/options` 返回 `dataSource{active, configured, url, username}` 供页面提示与验收。
- 真实验收：以 `REPORT_DB_HOST/PORT/NAME=enterprise_platform` + 现有 app 账号启用 report 池；
  `/report/options` 与 131 条 E2E 检查确认所有结果 `dataSource=report`；未配置回退由 H2 集成测试/`ReportDataSourceProviderTest` 覆盖。

## 6. 看板 / 组件（ECharts）

- CRUD：`/report/dashboards`（分页/详情/新增/更新/删除）、`PUT /{id}/widgets`、`POST /{id}/publish|unpublish`、
  `POST /{id}/share`、`POST /{id}/preview`（设计预览，DRAFT 可用）、`POST /report/dashboards/preview`（未保存组件
  的临时预览）、`POST /{id}/view`（浏览：必须 PUBLISHED + 角色可见）、`GET /report/share/{token}`（分享：必须登录且有
  `rpt:dashboard:view|list`，跳过可见角色但要求已发布且分享开启）。
- 布局为 12 列（可 1–24）栅格；`report_widget.pos_x/pos_y/width/height` 以 0 起始格坐标保存（校验
  `x>=0, y>=0, 1<=w<=gridCols, x+w<=gridCols, 1<=h<=60`，≤60 组件/看板）。保存时整体替换组件（逻辑删旧+新增）。
- 组件类型：`METRIC` 指标卡、`LINE`/`BAR`/`PIE` ECharts 图（折线/柱状/饼）、`TABLE` 明细表。字段映射（`fieldMap`）：
  - LINE/BAR：`xField`、`yFields: string[]`（或逗号字符串）、可选 `seriesField`
  - PIE：`nameField`、`valueField`；METRIC：`valueField`（或 `metricField`）；TABLE 使用全部列
  - 前端 `utils/reportChart.ts` 的 `buildChartOption/metricValue` 负责映射（重复 x 求和；空值兜底）；`options` 支持
    `showLegend`、`smooth`、`stack`。`ReportChart.vue` 按需注册 ECharts 并响应式 resize/dispose。
- 可见性：`visible_roles_json` 为空 = 拥有浏览权限者都可看；非空 = 当前用户角色交集（未命中时 `viewForViewer` 返回 403）。
  管理列表 `/report/dashboards` 需 `rpt:dashboard:list`；浏览列表 `/report/dashboards/available` 只返回 PUBLISHED 且
  对当前角色可见的看板。**设计预览**（`rpt:dashboard:update|create`）允许草稿并忽略可见角色。
- 分享：`share_token` 随机 32 位 hex（`UNIQUE`），`share_enabled` 开关；关闭后 token 失效 404，重新生成换新 token；
  下线后分享 404、浏览 403；分享地址 `/report/dashboard/view?share=<token>`。
- 缓存：Redis 短期结果缓存（`StringRedisTemplate`），key = `rpt:ds:{tenant}:{datasetId}:u{userId}:r{roleHash}:{datasetUpdatedAt|paramsHash}`；
  TTL = 数据集/看板 `cacheSeconds`（≤3600，可由 `platform.report.cache-enabled=false` 关闭）；命中时返回原结果并置
  `cached=true`。测试 profile 用 `MemoryReportCache`（`platform.report.cache-provider=memory`）；Redis 不可用时
  `RedisReportCache` 只记 debug 并退化为缓存 miss，不影响查询。
- 自动刷新：`refresh_seconds` 仅前端行为（viewer 页按秒 `setInterval` 重新拉取，≤3600，0 关闭）。

## 7. 定时订阅、快照与通知

- 每条订阅在 `report_subscription.job_id` 绑定一条 `sys_job`（`job_group=REPORT_SUBSCRIPTION`，
  `invoke_target=report.subscription`，状态 = enabled ? 1 : 0，并发禁止，无自动重试）。创建/更新/删除订阅通过
  Stage 7 `JobService` 同步 `sys_job` 的 cron/status/next_run_at；**不修改 JobScheduler**；复用现有 `JobHandler` 白名单。
- `ReportSubscriptionJobHandler`（`name=report.subscription`）在调度器给的 TenantContext 中按 `tenant_id + job_id`
  找订阅 → `ReportSubscriptionExecutionService.execute(id,"SCHEDULE")`；执行瞬间切换到 **订阅创建者** 的
  `CurrentUser(createdBy, tenant)`（行列权限按创建者）。`JobScheduler` 的 `next_run_at` 先推进再执行防重跑。
- 手动 `POST /report/subscriptions/{id}/run` 走同一执行服务（`trigger_type=MANUAL`），同步返回快照结果；不走 sys_job_log
  （只有调度触发写 `sys_job_log`，success/attempt/trigger=SCHEDULE 由 JobService 记录）。
- 快照 `report_snapshot`：`trigger_type`、`status`、`title`、`summary`（≤2000）、`snapshot_json LONGTEXT`
  （DASHBOARD 为裁剪版 `DashboardPreviewView`，DATASET 为 `{targetType,datasetName,result}`；每个数据结果最多
  `max-snapshot-rows`=200 行，超过标记 `truncated`）、`recipient_count`、`notified_count`、`error_message`。
- 接收人（`recipients_json`，最多 50，`{type,value}`）：
  - `USER`：必须为当前租户启用用户；
  - `ROLE`：解析为该角色当前启用用户（`UserDirectoryService.findActiveUserIdsByRoleId`）；
  - `EMAIL`：格式校验；优先用 `findActiveUserIdsByEmail` 匹配启用用户并走通知中心，否则英文邮件 Mock 日志
    `[MOCK EMAIL][REPORT] ...`（Stage 7 `EmailNotifier` 为 Mock；外部地址不计入站内信行）。
  - 通道 `SITE`/`EMAIL`（多选，默认 SITE）；同一用户去重；每个用户调用
    `NotificationService.send(SendNotificationRequest(receiverId,"SYSTEM",title,content,channels,linkUrl))`；
    `/report/dashboard/view?id=...` 或 `/report/dataset?id=...` 作为站内链接。标题 `报表订阅：<名称>`（≤255），
    正文≤9000。
- 失败处理：生成失败/没有有效接收人 → 写 `status=FAILED` 快照 + `last_status/last_message` 并抛
  `BusinessException`（调度日志 success=0、手动返回 FAILED 结果）；`last_run_at` 每次都写。
- 验证：`*/5 * * * * *` cron 在真实环境 1s 轮询的 JobScheduler 下 30s 内触发成功；通知已写入 `sys_notification`
  （SITE，SYSTEM）且 job_log success=1；禁用后 `next_run_at` 清空、调度停止。

## 8. 导出

- `POST /report/export/excel`（`rpt:export:excel`）与 `/report/export/pdf`（`rpt:export:pdf`），请求
  `{targetType: DATASET|DASHBOARD, targetId, params?}`；`@AuditLog(action="export-excel"/"export-pdf")`；返回附件
  `dataset-<id>.xlsx|pdf` / `dashboard-<id>.xlsx|pdf`，`Cache-Control: no-store`。
- **Excel**：Apache POI `SXSSFWorkbook`（窗口 100、临时文件压缩）流式写。
  - 数据集：`data` 工作表第 0 行为字段显示名（客户编号/客户名称/负责人），之后为数据行；`meta` 工作表记录
    dataset/datasetId/dataSource/rowCount/maxRows/truncated/exportedAt/columns。
  - 看板：每个组件一个 sheet（标题均为组件标题，非法字符替换、重名加后缀，≤31 字符）；sheet 首行组件标题、第二行
    `类型 + 数据源 + 行数`，随后（空一行）为字段显示名 + 数据；`meta` 记录 dashboard/dashboardId/widgetCount/exportedAt。
  - 导出复用同一查询路径（参数绑定 + 租户/行过滤 + 隐藏列），因此导出结果与预览口径一致。
- **PDF 方案（简单实现，已写明）**：`ReportPdfSupport` 使用 Java2D 把 A4（1240×1754 px）表格/指标绘制成页面图像
  （优先中文字体 PingFang SC → … → Dialog），JPEG 编码后手工写入 **PDF 1.4**（`/XObject /Image /Filter /DCTDecode`，
  `/MediaBox [0 0 595 842]`，xref/trailer 完整）。每数据集/看板组件一个 section，长表跨页重复表头；PDF 最多
  `pdf-max-rows`=300 行（超出追加提示，完整数据导出 Excel）。无 PDF 第三方依赖；PDF 文本是图像不可检索（见边界）。
  - 看板 PDF 按组件标题分节；组件出错时以「错误」表呈现，不中断整份导出；PDF 生成时间戳在副标题。
- 权限：仅拥有对应导出码即可导出（数据集的导出不额外要求 `rpt:dataset:execute`；看板的导出要求已发布或当前用户
  带 `rpt:dashboard:update` 的设计者路径，否则走 `viewForViewer` 的发布 + 角色可见校验）。无权限 403，跨租户/不存在 404。

## 9. 接口与权限点（全部 `@PreAuthorize` + tenant）

| 接口 | 权限 |
| --- | --- |
| `GET /report/datasets`、`GET /{id}` | `rpt:dataset:list` |
| `POST /report/datasets` / `PUT /{id}` / `DELETE /{id}` | `rpt:dataset:create` / `update` / `delete` |
| `POST /report/datasets/{id}/test-run`、`POST /{id}/test-run`（参数化执行） | `rpt:dataset:execute` |
| `GET/PUT /report/datasets/{id}/rules` | `rpt:dataset:rule` |
| `GET /report/dashboards`、`GET /{id}` | `rpt:dashboard:list` |
| `POST /report/dashboards` / `PUT /{id}` / `PUT /{id}/widgets` / `DELETE /{id}` | `rpt:dashboard:create` / `update` / `delete` |
| `POST /{id}/publish` / `POST /{id}/unpublish` | `rpt:dashboard:publish` |
| `POST /{id}/share` | `rpt:dashboard:share` |
| `GET /report/dashboards/available`、`POST /{id}/view`、`GET /report/share/{token}` | `hasAnyAuthority(rpt:dashboard:view, rpt:dashboard:list)` |
| `POST /{id}/preview`、`POST /report/dashboards/preview` | `hasAnyAuthority(rpt:dashboard:update, rpt:dashboard:create)` |
| `GET /report/subscriptions`、`GET /{id}`、`GET /{id}/runs` | `rpt:subscription:list` |
| `POST` / `PUT /{id}` / `DELETE /{id}` | `rpt:subscription:create` / `update` / `delete` |
| `POST /report/subscriptions/{id}/run` | `rpt:subscription:run` |
| `POST /report/export/excel` / `POST /report/export/pdf` | `rpt:export:excel` / `rpt:export:pdf` |
| `GET /report/options` | `hasAnyAuthority(rpt:dataset:list, rpt:dashboard:list, rpt:subscription:list)` |

V11 权限/菜单：

- V4 占位的 14 个 `report:*` 权限码在 V11 统一重命名为 **`rpt:*`**（`sys_permission`、`sys_menu.permission_code`
  一并 UPDATE；权限 ID 与 role1 授权不变）。V11 新增 6 个权限（5133–5138）：`rpt:dataset:rule`、`rpt:dashboard:view`、
  `rpt:dashboard:publish`、`rpt:subscription:run`、`rpt:export:excel`、`rpt:export:pdf`；role1 授 133–138。
- 菜单：V11 新增 1141–1149：1141 看板设计器 C（hidden, `report/dashboard/design`）、1142 看板浏览 C（hidden,
  `report/dashboard/view`）、1143 发布 F、1144 导出Excel F、1145 导出PDF F、1146 行列权限 F、1147 立即运行 F、
  1148/1149 数据集页导出 Excel/PDF F；role1 授 141–149。
- 真实库计数：`sys_permission` **138**（`rpt:*` 20，其他 module 不变）、有效菜单 **149**、role1 权限 138 / 菜单 149。
  详见 [docs/permission-matrix.md](./permission-matrix.md) §13。

## 10. 前端（`frontend/src/views/report/*`）

- `api/report.ts`、`types/report.ts`（Long→string 约定）；`utils/reportChart.ts`（`buildChartOption/metricValue/formatCell`）。
- `views/report/dataset/index.vue`：ProTable 列表（名称/说明/超时·行上限·缓存/更新时间）；新增/编辑 dialog（SQL 文本域、
  参数表（name/label/type/default/required）、字段表（列名/显示名/类型）、超时/行数/缓存）；**测试运行** dialog
  （按参数定义动态表单，默认值预填 → 绑定执行 → 显示 dataSource/cached/行数/截断/duration + 结果表）；**行列权限**
  dialog（角色、ALL/SELF/DEPT/CUSTOM、rowColumn/filterExpr、隐藏列逗号串；新增/移除规则行）；导出 Excel/PDF/删除。
- `views/report/dashboard/index.vue`：可浏览看板卡片（`/available`、查看→viewer）+ 看板管理 ProTable（设计/预览弹窗/
  发布·下线/分享弹窗/删除）；预览弹窗按栅格位置渲染 `ReportWidgetResult`。
- `views/report/dashboard/design.vue`：**看板设计器**——左侧 5 类组件库（可拖拽到画布或点击添加；HTML5 DnD）、
  中间 12 列 CSS Grid 画布（组件可再次拖拽移动、右下角 handle 鼠标拖拽改大小）、右侧属性面板（标题/类型/数据集/
  字段映射（xField,yFields,seriesField,nameField,valueField）/参数 JSON/布局 x·y·w·h/图例·平滑/删除）、顶部名称/说明/
  栅格列/刷新/缓存/可见角色与 保存/预览/发布/分享；实时预览走 `POST /report/dashboards/preview`，保存走 create 或
  update（完整 widgets）。`v-auth` 控件。
- `views/report/dashboard/view.vue`：按 `?id=`（`view` 接口）或 `?share=<token>`（分享接口）浏览；标题/刷新/导出；
  ECharts `ReportChart.vue` + `ReportWidgetResult.vue`（METRIC 大字 / TABLE el-table / 图表 / 错误 el-alert）；按
  `refreshSeconds` 自动刷新；空组件/错误态。
- `views/report/subscription/index.vue`：ProTable 列表 + 新建/编辑 dialog（目标类型、看板/数据集选择、Cron 预设、
  接收人类型 USER/ROLE/EMAIL 动态行、通道 SITE/EMAIL、数据集参数 JSON、启用开关）+ 立即运行 + 运行记录 dialog
  （MANUAL/SCHEDULE、status、recipients/notified、摘要/错误）。
- Router：动态菜单已包含 `/report/dataset`、`/report/dashboard`、`/report/subscription` 与新动态菜单 1141/1142
  （hidden 路由；`rpt:dashboard:list` / `rpt:dashboard:view`）；修复了守卫在刷新/登录恢复路径中 `return {path: to.fullPath}`
  丢弃 query 的既有缺陷（改为 `{path, query, hash}`），保证 `?id=` 与分享 `?share=` 链接在整页刷新后可用。

## 11. 测试

- 后端新增：`Stage11ReportIntegrationTests`（8 项：参数化执行/注入/行列规则/超时限制/看板发布分享缓存/订阅通知导出权限）、
  `Stage11ReportSchedulerTests`（1：真实 JobScheduler 500ms 轮询触发订阅 → 通知）、`ReportDataSourceProviderTest`（2：
  REPORT_DB 配置选择与 primary 回退）→ **113 tests**（基线 102 + 11），0 failures。
- 前端新增：`DatasetView.spec.ts`（3：测试运行/行列权限保存/数据集创建）、`DashboardDesign.spec.ts`（3：新建保存/
  已有看板更新/临时预览）、`reportChart.spec.ts`（3：LINE 聚合、BAR/PIE 映射、METRIC 兜底）→ **21 files / 88 tests**
  （基线 18/79 + 3 files/9 tests）。
- 真实验收：API E2E **131/131**（RID `1O0U3F`）；Playwright UI smoke **28/28**（RID `1O5WIX`，13 张 PNG，0 pageerror、0 5xx）。

## 12. 边界与已知限制（诚实声明）

- 数据集 SQL 是“平铺 SELECT”子集（无子查询/UNION/WITH/窗口等复杂语法）；如需复杂查询请拆多个数据集或用 JOIN。
  列别名统一小写；不支持 `SELECT 1`（必须有 FROM）。
- 行/列规则由拥有 `rpt:dataset:rule` 的管理员配置；CUSTOM 表达式是管理员可信输入（仍做 token/注释/子查询校验），
  `ALL` 不限制行但隐藏列仍生效。
- 订阅执行以创建者身份/权限运行（无“运行身份”切换）；快照每结果最多 200 行（`max-snapshot-rows`）；`EMAIL` 通道是
  Mock（日志），不代表真实 SMTP；外部邮箱（不匹配系统用户）只写 Mock 日志，不发站内信。
- Redis 缓存是**结果级**短期缓存（数据集/看板 `cacheSeconds`）；失效依赖 TTL（数据集 `updated_at` 进 key，更新后
  立即换 key；没有主动删除旧 key）。
- 导出为同步（≤5000 行数据集上限；PDF 300 行上限），尚未接入 Stage 10 的异步任务/文件中心保存；PDF 文本不可检索；
  看板 PDF 是组件明细表而不是图表图片。
- 数据集删除在被看板组件/订阅引用时被阻止；看板删除在订阅引用时被阻止；已发布看板仍可被设计者直接编辑（重新
  `update/publish` 生效），无发布版本快照/回滚。
- 无拖拽触摸/键盘替代（设计器仍支持点击添加 + 属性面板数值输入）；组件重叠不强制校验（栅格由用户排版）；
  定时订阅无独立重试策略/并发保护（复用 `sys_job` 的 concurrent_flag=0 + 调度器单线程）。
- 未改 `@DataScope` 使用范围；未改 V1–V10；未引新框架/任务引擎。

## 13. 关键文件

- 迁移：`backend/admin-api/src/main/resources/db/migration/V11__report_dashboard.sql`；测试镜像
  `admin-api/src/test/resources/test-schema.sql`。
- 后端：`backend/module-report/src/main/java/com/enterprise/platform/report/{config,dto,entity,mapper,sql,service,job,controller}/*`：
  `ReportSqlValidator`、`ReportTablePolicy`、`ReportQueryExecutor`、`ReportAccessResolver`、`ReportParamSupport`、
  `ReportDataSourceProvider`、`ReportDatasetService`、`ReportDashboardService`、`ReportSubscriptionService`、
  `ReportSubscriptionExecutionService`、`ReportExportService`、`ReportPdfSupport`、`ReportOptionsService`、
  `ReportCache`/`RedisReportCache`/`MemoryReportCache`、`ReportSubscriptionJobHandler`、6 个 controller、`ReportDtos`。
- IAM 增量：`UserDirectoryService`（`findRoleIds/findActiveUserIdsByRoleId/findActiveUserIdsByEmail/listActiveRoles`）。
- 消息增量：`SysJobEntity.nextRunAt` 加 `@TableField(updateStrategy=ALWAYS)`（禁用时清 `next_run_at`，真实缺陷修复）。
- 测试：`admin-api/src/test/java/com/enterprise/platform/admin/{Stage11ReportIntegrationTests,Stage11ReportSchedulerTests,ReportDataSourceProviderTest}.java`。
- 前端：`frontend/src/types/report.ts`、`api/report.ts`、`utils/reportChart.ts`、
  `views/report/components/{ReportChart,ReportWidgetResult}.vue`、`views/report/{dataset,dashboard,subscription}/index.vue`、
  `views/report/dashboard/{design,view}.vue`、`views/report/__tests__/*.spec.ts`；`router/index.ts` query 保留修复。
- 证据：`docs/evidence/stage11/`（e2e-summary.json/md 131 checks、ui-summary.json/md 28 checks、13 张 ui-*.png、
  `s11-dataset-export-1O0U3F.xlsx/pdf`、`s11-dashboard-export-1O0U3F.xlsx/pdf`、`ui-viewer-export-1O5WIX.xlsx`）。
