# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-25（Asia/Shanghai）

## 当前目标

**Stage 11（报表与数据看板）已完成并通过验收**；下一步 Stage 12（搜索 / 开放平台 / 计费），等用户明确指令后再从干净 `main` 开 `stage-12`。

## Stage 11 已完成

- **V11 数据模型**（`V11__report_dashboard.sql`；真实 MySQL version=11 success=1；V1–V10 未改）：新表 `report_dataset`、`report_access_rule`、`report_dashboard`、`report_widget`、`report_subscription`、`report_snapshot`（全带 tenant/审计/逻辑删/乐观锁，单表索引 ≤2）；无物理外键。
- **权限/菜单**：V4 的 14 个 `report:*` 在 V11 重命名为 **`rpt:*`**；新增 6 个（5133–5138）：`rpt:dataset:rule`、`rpt:dashboard:view`、`rpt:dashboard:publish`、`rpt:subscription:run`、`rpt:export:excel`、`rpt:export:pdf`（role1 role_permission 133–138）；新增 9 个菜单（1141–1149，role1 role_menu 141–149）：看板设计器 C hidden、看板浏览 C hidden、发布 F、导出 Excel/PDF F（看板+数据集）、行列权限 F、立即运行 F。**真实库：权限 132→138（rpt 20，report:* 0）、有效菜单 140→149、role1 138/149；sys_menu 表内 158 行（9 历史软删）。**
- **后端 `module-report` 全新实现**（`admin-api` 依赖；40 个 Java 源文件；依赖 IAM `UserDirectoryService` 与 message `NotificationService/JobService/JobHandler`）：
  - 数据集 CRUD + 参数/字段定义 + test-run；`ReportSqlValidator`：仅单条平铺 SELECT（**禁止 `;`、注释、`${}`、`@` 变量、DDL/DML/UNION/WITH/FOR/危险函数**），JSqlParser 5.2 AST（FROM/JOIN 仅物理表，JOIN 只 INNER/LEFT，禁止跨库/子查询），表白名单 `allowed-table-prefixes`（默认 `crm_,sys_`）+ `denied-tables`（sys_user/sys_notification*/sys_audit_log/sys_tenant 等）+ 必须存在 `tenant_id` 列；执行前为每张表注入 `<alias>.tenant_id = :tenantId`（JOIN 注入 ON）；`:name` 参数只走 `NamedParameterJdbcTemplate` 绑定（不可声明 tenantId/currentUserId/userDeptIds）；`setQueryTimeout` 1–60s + `setMaxRows(maxRows+1)` 截断（1–5000）；列名小写、数字归一；`dataSource` 在结果里。
  - 行列权限（`report_access_rule`，**未用 `@DataScope`**）：ALL/SELF(`<col>=:currentUserId`)/DEPT(`<col> IN (:userDeptIds)` 含启用子部门子树)/CUSTOM（布尔表达式，可引用 currentUserId/userDeptIds/tenantId/数据集参数）；无规则默认放开、有规则未命中 403、多角色 OR、隐藏列并集；规则整体替换；非法规则 400 回滚不破坏已存规则。
  - 只读报表数据源：`REPORT_DB_*`（`REPORT_DB_URL` 或 `REPORT_DB_HOST/PORT/NAME/USER/PASSWORD/DRIVER/POOL_SIZE`）配置即建独立 Hikari `report-readonly-pool`（setReadOnly + MySQL `SET SESSION TRANSACTION READ ONLY`）；未配置回退 primary；启动日志 / 查询结果 `dataSource=report|primary` 与查询日志 `report-query ... datasource=report`；`/report/options` 返回 dataSource info；Redis 结果缓存（`ReportCache`，key 含 tenant/user/roles/params/dataset updatedAt，TTL=dataset/看板 cacheSeconds≤3600；Redis 失败退化 miss；测试 profile = memory）。
  - 看板/组件：`report_dashboard`（grid_cols 1–24 默认 12、DRAFT/PUBLISHED、visible_roles_json、share_enabled/share_token unique、refresh_seconds、cache_seconds、published_at）+ `report_widget`（METRIC/LINE/BAR/PIE/TABLE；params_json/field_map_json/options_json/pos x y w h）；整体替换 widgets；预览（设计者 ad-hoc/已存，DRAFT 可）与 viewer（PUBLISHED + 角色可见）/share（登录+权限，跳过角色可见，要求发布+分享开启）；share 关/下线 404、重生成换 token；缓存命中 `cached=true`；看板 `available` 过滤 PUBLISHED+可见角色。
  - 订阅/快照/通知：每条订阅一条 `sys_job`（invoke_target `report.subscription`，job_group `REPORT_SUBSCRIPTION`，cron/status 同步，通过 `JobService`）；`ReportSubscriptionJobHandler` 由现有 `JobScheduler` 触发 → 以订阅创建者 CurrentUser 执行（行列权限按创建者）→ 裁剪快照（≤200 行/结果）→ `NotificationService.send`（SYSTEM，SITE/EMAIL，link）→ `report_snapshot`（SCHEDULE/MANUAL，SUCCESS/FAILED，recipient/notified/error）→ 回写订阅 last_*；recipients USER/ROLE/EMAIL（EMAIL 优先匹配启用用户，未匹配走 Mock 邮件日志）；手动 `/run` 同服务（MANUAL，不写 job_log）；运行记录分页；失败写 FAILED 快照并抛错。
  - 导出：Excel（SXSSF 流式；数据集 `data`+`meta`；看板每组件一个 sheet + meta；含 dataSource/rowCount 等 meta）；PDF（`ReportPdfSupport` Java2D A4 图像 → JPEG → 手写 PDF 1.4 DCTDecode，长表分页/重复表头，pdfMaxRows=300 提示，看板组件明细表）；`/report/export/excel|pdf` 权限 + 审计；`Content-Disposition` / no-store；导出同查询参数/租户/行权限路径。
  - 接口见 `docs/stage11-report.md` §9；全部 `@PreAuthorize` + tenant；写操作 `@AuditLog(module="report")`；IAM 新增 `findRoleIds/findActiveUserIdsByRoleId/findActiveUserIdsByEmail/listActiveRoles`；**`SysJobEntity.nextRunAt` 加 FieldStrategy.ALWAYS**（禁用订阅清 `next_run_at` 的真实缺陷修复）。
- **前端**：`types/report.ts`、`api/report.ts`、`utils/reportChart.ts`、`views/report/components/{ReportChart,ReportWidgetResult}.vue`（新增依赖 **echarts 6.1.0**，按需 Line/Bar/Pie + Grid/Legend/Tooltip + CanvasRenderer）；`views/report/dataset/index.vue`（ProTable + SQL/参数/字段编辑 + 测试运行 + 行列权限 + 导出/删除）；`dashboard/index.vue`（可浏览卡片+管理 ProTable+预览/发布/分享/删除）；`dashboard/design.vue`（左组件库 drag→画布、画布 drag 移动、resize handle、属性面板（数据集/字段映射/参数 JSON/布局/图例平滑）、保存/预览/发布/分享）；`dashboard/view.vue`（`?id=`/`?share=` + 自动刷新 + 导出 + ECharts）；`subscription/index.vue`（ProTable + 新建/编辑 dialog（目标/Cron/接收人 USER·ROLE·EMAIL/通道/参数/启用）+ 立即运行 + 运行记录）。
- **路由修复**：守卫恢复/安装动态路由分支从 `return {path: to.fullPath}` 改为 `{path: to.path, query: to.query, hash: to.hash, replace:true}`（修复整页刷新丢 query，分享 `?share=` / viewer `?id=` 可用）。
- **测试**：后端 **113**（102 基线 + `Stage11ReportIntegrationTests` 8 + `Stage11ReportSchedulerTests` 1 + `ReportDataSourceProviderTest` 2）；前端 **21 files / 88 tests**（18/79 基线 + DatasetView 3 + DashboardDesign 3 + reportChart 3）；`mvn -B -ntp spotless:check test`、`pnpm lint`/`format:check`/`test`/`build` 全绿。
- **真实 E2E**：API **131/131**（RID `1O0U3F`，`docs/evidence/stage11/e2e-summary.json`；setup 9 + F1 16 + F2 19 + F3 15 + F4 28 + F5 21 + F6 13 + F7 5 + F8 5）；UI smoke **28/28**（RID `1O5WIX`，13 张 PNG，0 pageerror/0 5xx，`ui-summary.json`；`ui-viewer-export-1O5WIX.xlsx`）；真实 MySQL V11 + Redis + 8080 + Vite 5173 + Playwright Chromium + `REPORT_DB_*` report 池。
- **验收修复真实缺陷**：① `sys_job.next_run_at` 禁用时 updateById 忽略 null（→ ALWAYS）；② report 可空字段清空不落库（dataset description/params/fields、dashboard description/visibleRoles/publishedAt、subscription paramsJson → ALWAYS；订阅状态回写改为读全行再更新）；③ CUSTOM `:userDeptIds` 未绑定部门（resolver 按表达式检测）；④ 路由守卫丢 query（→ path/query/hash）。
- **文档**：`docs/stage11-report.md`（设计/schema/SQL 护栏/数据源/看板/订阅/导出/接口/边界）、`docs/stage11-acceptance.md`、`docs/permission-matrix.md` §13（+ 138/149 计数、§6 report 20）、`HANDOFF.md`、本文件、`README.md`、`frontend/README.md`。

## 未完成 / 已知边界

- Stage 12 未开始（搜索/开放平台/计费）；等用户明确指令。
- Stage 11 边界详见 `docs/stage11-report.md` §12：SQL 是平铺 SELECT 子集（无子查询/UNION/WITH）；列名统一小写；CUSTOM 规则由管理员可信配置；订阅按创建者权限执行、快照每结果≤200 行；EMAIL 通道为 Mock（外部邮箱只记 Mock 日志）；Redis 缓存 TTL 失效（更新后 key 变化，旧 key 自然过期）；导出同步（PDF 图像化不可检索，300 行上限），未走异步任务/文件中心；看板无版本回滚；无触摸拖拽；**本机 app 无 CREATE USER 权限 → report 池复用 app 账号 + SESSION READ ONLY + SELECT-only 校验；生产应配仅 SELECT 的专用 REPORT_DB_USER**。
- 既有约定不变：PageResult{list,total,page,size}、Long→String、Access 仅 Pinia 内存、Refresh 仅 sessionStorage、不引 Spring Cloud/XXL-JOB；`@DataScope` 仍只在 CRM 与既有 `/system/users` 列表。
- 残留 data（详见 stage11-acceptance.md §6）：`report_dataset` 27、`report_access_rule` 2、`report_dashboard` 4、`report_widget` 20、`report_subscription` 5、`report_snapshot` 7、审计 module=report 154、`sys_job` job_group=REPORT_SUBSCRIPTION 5、`sys_notification` 报表订阅 9；用户 `s11_%` 24、角色 `S11_%` 21、部门 `S11%` 9、`sys_user_role` 21；`crm_customer` 172（151+21）；权限 138/菜单 149。8080/5173 已停，Redis `auth:*` 与 `rpt:*` 已清；验收脚本 `/tmp/s11-e2e-acceptance.cjs`、`/tmp/s11-ui-smoke.cjs` 未提交。
- 失败重跑 RID：API `1NZX4F`（脚本 LIKE 缺 %）→ `1O0H0P`（xlsx 体积阈值）→ **`1O0U3F`**；UI `1O2WIE` → `1O3E25`（query 丢失真实缺陷）→ **`1O5WIX`**。

## 下一步：Stage 12 准备项

1. 从干净 `main`（已合并 Stage 11，tag `stage-11-done`）新建 `stage-12`；先读 HANDOFF、`docs/STAGES.md` Stage 12、本文件。
2. 基线：后端 **113 tests**、前端 **21 files / 88 tests**；`mvn -B -ntp spotless:check test`（JDK 25）与 `pnpm lint/format:check/test/build` 全绿。
3. 冻结 V1–V11，新 DDL 只写 V12+；`@DataScope` 仍只在 CRM/既有 `/system/users`；不引 Spring Cloud/XXL-JOB。
4. Stage 12 任务（STAGES，High；计费 Max）：统一搜索（MySQL→ES 同步 + 全局搜索）、开放平台（AppKey/Secret/OAuth2/Webhook/限流/文档）、计费（套餐/订阅/用量/账单/发票/支付回调幂等，独立模块）、知识库（文档树/权限/全文搜索/版本）。验收：ES 有同步且搜索按权限过滤；AppKey 验签+限流；重复回调只记一次；伪造回调拒绝；金额 decimal 精确+审计；知识库越权不可见。是否拆子项分批由用户指令决定。
5. PASS 后：`docs/stage12-acceptance.md` + `docs/evidence/stage12/` → HANDOFF 标 ✅ → 权限矩阵/STATE/README → commit → 合并 `main --no-ff` → tag `stage-12-done`。
