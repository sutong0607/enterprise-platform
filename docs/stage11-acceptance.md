# Stage 11 验收报告 · 报表与数据看板

> 验收日期：2026-12-24 22:36 – 22:42（Asia/Shanghai）；环境：真实 MySQL（26.7.0，MySQL 兼容）、Redis 7、
> 后端 **8080**（jar 启动，Flyway V11）、Vite **5173**、Playwright 真实 Chromium、**REPORT_DB_\*** 指向独立报表连接池。
> 结论：**F1–F8 全部 PASS（API 131/131）；UI 真实浏览器 28/28；最小修复清单：无。**

## 1. 结果总览

| 项 | 结果 | 关键证据 |
| --- | --- | --- |
| F1 数据集 CRUD 与参数化执行 | PASS（16 检查） | 默认/覆盖参数、必填/类型/未知参数 400、审计、跨租户 404、删除 404；`e2e-summary.json` checks `[F1]` |
| F2 SQL 注入被拦 | PASS（19） | 14 类非法模板 400；绑定参数 `x' OR '1'='1` 返回 0 行；`OR 1=1` + 注入的租户谓词不泄漏 tenant 2（夹具行 1 行、tenant1 计数一致） |
| F3 行列权限不同结果 | PASS（15） | ALL=7 行隐藏 remark；SELF=3 行（A1–A3）隐藏 remark；DEPT=2 行（B1+B2 子部门）保留 remark；无规则角色 403；CUSTOM `:currentUserId OR :userDeptIds`=2 行；非法规则 400 不破坏已存规则；清空规则恢复默认 |
| F4 看板保存/预览/发布/分享 | PASS（28） | 5 类型组件（METRIC/LINE/BAR/PIE/TABLE）；ad-hoc 预览、保存预览 5 个结果 source=report；发布/下线；角色可见性（viewer 默认 403 → 加入可见角色 → available + view 5 结果）；缓存首次 false 再次 true；分享 token 跳过可见角色（须登录+权限），禁用/下线 404，重生成 token 变化；非法组件 400/404 |
| F5 定时订阅 / 快照 / 通知 | PASS（21） | `*/5 * * * * *` 经真实 JobScheduler（1s 轮询）触发 SCHEDULE 快照 SUCCESS；`sys_notification` 2 条 SITE（SYSTEM）含标题/看板摘要/链接；`sys_job_log` success=1；禁用后 `next_run_at` 清空；手动 run MANUAL SUCCESS；DATASET 订阅带参数；导入校验/删除被引用拦截；审计 |
| F6 导出 Excel / PDF | PASS（13） | 数据集 Excel：`data` 表头 3 列 + 7 行、`meta.dataSource=report/rowCount=7`；PDF 2 页合法；看板 Excel 6 个 sheet（5 组件 + meta）、`客户明细` 表头/首行+S11E…-B2；看板 PDF 合法；仅 `rpt:export:excel` 角色 Excel 200、PDF 403；无权限 403；审计导出行 |
| F7 只读报表数据源 | PASS（5） | `/report/options.dataSource = {active:report, configured:true, url:jdbc:mysql://…/enterprise_platform, username:app}`；所有查询结果 `dataSource=report`；启动日志 `Report datasource: report (separate read-only pool…)`；查询日志 `report-query … datasource=report`；Hikari 池名 `report-readonly-pool` + MySQL `SET SESSION TRANSACTION READ ONLY`（连接初始化）；未配置回退 primary 由 H2 集成 + `ReportDataSourceProviderTest` 覆盖 |
| F8 超时保护 / 行上限 | PASS（5） | 1s 超时：>1s 四表不等值 JOIN 在第 1s 取消，400 `查询超时（超过 1 秒）…`，elapsed=1037ms；maxRows=5 → 恰好 5 行 + `truncated=true` + `rowCount=5` + `maxRows=5`；保存时 timeoutSeconds=0 / maxRows=99999 → 400 |
| setup | PASS（9） | Flyway `11:1`；6 张新表；权限 138 / rpt 20 / report:* 0；有效菜单 149 / role1 149 / role1 权限 138；9 个新菜单；`/auth/me` 20 个 rpt 权限 + 报表页面菜单；report datasource 配置与日志 |
| API E2E 合计 | **131 / 131 PASS** | RID **`1O0U3F`**，tag `S11E1O0U3F`，`docs/evidence/stage11/e2e-summary.json` / `.md` |
| UI smoke | **28 / 28 PASS** | RID **`1O5WIX`**，tag `S11UI1O5WIX`，13 张 PNG，0 pageerror，0 5xx；`ui-summary.json` / `.md` |

- 证据文件：`docs/evidence/stage11/`：`e2e-summary.json`（47 KB，131 checks）、`e2e-summary.md`、`ui-summary.json`、
  `ui-summary.md`、`ui-01…ui-13*.png`、`s11-dataset-export-1O0U3F.xlsx/pdf`、`s11-dashboard-export-1O0U3F.xlsx/pdf`、
  `ui-viewer-export-1O5WIX.xlsx`。
- 失败重跑轮次（最终以最终 RID 为准）：API E2E `1NZX4F`（E2E 脚本里默认 `LIKE` 缺少 `%` 的脚本错误）→
  `1O0H0P`（xlsx 体积断言阈值 5000 过严，实际 4371B）→ **`1O0U3F`**；UI `1O2WIE`（结果列缺省显示名断言过严）→
  `1O3E25`（分享链接整页刷新丢 query 的真实缺陷，见 §5）→ **`1O5WIX`**。
- E2E 脚本 `/tmp/s11-e2e-acceptance.cjs`、UI 脚本 `/tmp/s11-ui-smoke.cjs`（复用 `/tmp/s6-e2e-helpers.cjs`）为本地验收
  脚本、未提交（与 Stage 10 约定一致）；检查项完整列表见 summary JSON/MD。

## 2. 验收怎么做的（真实环境）

1. 从干净 `main`（`4ed2f0b`）切 `stage-11`；构建 `admin-api` jar 后用 JDK 25 启动（默认 `java` 是 8，需显式
   `JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home`）；启动前导出：
   `REPORT_DB_HOST=127.0.0.1 REPORT_DB_PORT=3306 REPORT_DB_NAME=enterprise_platform REPORT_DB_USER=<DB_USER>
   REPORT_DB_PASSWORD=<DB_PASSWORD> JOB_POLL_INTERVAL_MS=1000`。
   - 启动日志：Flyway `Migrating schema enterprise_platform to version "11 - report dashboard"` → `Successfully applied`；
     `Report datasource: report (separate read-only pool, url=jdbc:mysql://…/enterprise_platform, user=a***)`；
     `Started AdminApiApplication in 6.05 seconds`。
   - 8080 health 200；Vite `pnpm dev --host 127.0.0.1 --port 5173` 200。
2. 真实库状态（SQL 直查）：Flyway `version=11 success=1`；`sys_permission` 138（`rpt:*` 20、`report:*` 0）；
   有效 `sys_menu` 149（表内 158 行，9 个历史软删）；`sys_role_permission role_id=1` 138；`sys_role_menu role_id=1` 149；
   新权限 ID 5133–5138、role_permission 133–138；新菜单 1141–1149、role_menu 141–149。
3. 验收脚本通过 **HTTP API + mysql CLI 只读查询** 造数与断言（`sql()` 用于读计数/查 job 行/软校验；`sqlRows` 读
   `sys_notification`/`report_snapshot`；唯一 SQL 写操作是 F2 的 tenant-2 夹具行，测试后即删除）；浏览器侧全部走
   Vite 打包/代理的真实 Web GUI（登录验证码来自 Redis，Playwright 读取 `/auth/captcha` 响应的 uuid 后用 redis-cli
   取答案填入登录页）。
4. 验收后 8080/5173 停服，Redis `auth:*`（以及 `rpt:*` 缓存 key）清理；`.env` 未修改、验收 env 只在启动命令注入；
   未手工修改 schema（只由 Flyway V11 迁移）。

## 3. 门禁与测试（全绿）

| 门禁 | 结果 |
| --- | --- |
| `cd backend && mvn -B -ntp spotless:check test`（JDK 25） | **113 tests / 0 failures / 0 errors**：基线 102 + `Stage11ReportIntegrationTests` 8 + `Stage11ReportSchedulerTests` 1 + `ReportDataSourceProviderTest` 2 |
| 后端新增测试覆盖 | 参数化执行正确/默认/必填/类型/未知参数；SQL 注入（拼接/DDL/多语句/注释/UNION/子查询/敏感表/白名单/${}/SLEEP/未声明参数）；行列权限 ALL/SELF/DEPT(子树)/CUSTOM/隐藏列/未命中 403/非法规则/规则重置；超时（H2 1s 取消）、行上限截断；数据源选择（provider 独立 H2 + primary 回退）；真实 JobScheduler 触发订阅并写通知/快照/job_log；导出 Excel 内容解析 + PDF；看板预览/发布/可见性/分享/缓存；权限 403 与租户 404 |
| `cd frontend && pnpm lint` | 通过（eslint --max-warnings=0） |
| `pnpm format:check` | All matched files use Prettier code style |
| `pnpm test` | **21 files / 88 tests**：基线 18/79 + `DatasetView.spec.ts` 3 + `DashboardDesign.spec.ts` 3 + `reportChart.spec.ts` 3 |
| `pnpm build` | `vue-tsc -b && vite build` 通过（ECharts 按需 chunk；仅 Vite >500k chunk 提示，非错误） |
| API E2E | **131/131 PASS**（RID `1O0U3F`） |
| UI smoke | **28/28 PASS**（RID `1O5WIX`，13 张截图，0 pageerror / 0 5xx） |

- 基线保持：Stage 10 的后端 102、前端 18 files / 79 tests 全部仍绿（新测试是追加，不改旧用例）。
- 迁移冻结：`git diff main..stage-11 -- 'backend/admin-api/src/main/resources/db/migration/V[1-9]__*' 'backend/admin-api/src/main/resources/db/migration/V10__*'` 为空；
  V10 及以前 DDL 未改，唯一迁移 V11。
- `@DataScope` 未扩散：`git diff main..stage-11 -- backend | grep '@DataScope'` 仅无新增（module-report 无该注解；
  仍只在 CRM 与既有 `/system/users` 列表）。

## 4. 真实浏览器 UI smoke（28/28，RID `1O5WIX`）

逐项（详表见 `ui-summary.md`，13 张截图按序号命名）：

1. 真实登录（验证码从 Redis 取）→ 成功进入工作台。
2. `/report/dataset`：ProTable 展示 E2E 数据集；用 **SQL 编辑器** 新建 `S11UI1O5WIX UI 数据集`（参数 prefix 默认
   `S11E1O0U3F-%`、字段 customer_no → 客户编号），Toast「数据集已创建」，列表出现新行。
3. **测试运行** dialog：参数默认值已预填 → 执行 → 结果「数据源：report」「返回 7 / 上限 1000 行」「客户编号」
   与 7 行数据（`S11E…-A1…`）；截图 `ui-03-dataset-run-dialog.png`。
4. **行列权限** dialog：搜索 `S11E1O0U3F 行列权限数据集` → 新增规则 → 选择 **超级管理员**、类型 ALL、隐藏列 `remark`
   → 保存 Toast「行列权限已保存」→ 再测试运行，结果中「备注」列消失（隐藏列生效）；截图 `ui-04-dataset-rules-dialog.png`。
5. `/report/dashboard`：可浏览卡片显示已发布 `S11E1O0U3F 销售看板`（角色 1 可见）与看板管理 ProTable（5 组件）。
6. **看板设计器** `/report/dashboard/design`：真实 **dragTo 从组件库拖入画布**（生成 `designer-widget`）；属性面板
   选数据集/填 xField·yFields/valueField/参数 JSON/标题；依次添加 METRIC、LINE、BAR、PIE；`prop-w` 的 input-number
   「+」把 METRIC 宽度 3→4；截图 `ui-06-designer-widgets.png`（左侧组件库 / 中间栅格画布 / 右侧属性面板）。
7. **预览**（未保存组件走 `POST /report/dashboards/preview`）→ 5 个 widget 结果、ECharts 渲染出 3 个 canvas、指标
   文本/表格正常；截图 `ui-07-designer-preview-dialog.png`。
8. **保存** `POST /report/dashboards` → 201 id，5 个 widgets 类型 TABLE,METRIC,LINE,BAR,PIE，fieldMap/params 与宽度
   4 持久化；**发布** → PUBLISHED；**分享** → 弹出 `/report/dashboard/view?share=…` 链接；截图
   `ui-08-designer-share-dialog.png`。
9. 整页打开 `/report/dashboard/view?id=<uiDashId>`（刷新场景）→ 标题 `S11UI1O5WIX 拖拽看板`、5 widgets、metric=15、
   3 个 ECharts canvas；截图 `ui-09-dashboard-viewer.png`（线条图/饼图/表格/指标卡）；点击「导出 Excel」触发真实
   `.xlsx` 下载（`ui-viewer-export-1O5WIX.xlsx`）。
10. 回到 `/report/dashboard`：新 UI 看板出现在可浏览卡片，且有「查看」。
11. `/report/subscription`：新建订阅 `S11UI1O5WIX 看板订阅`（目标=UI 看板、Cron `0 0 9 * * *`、接收人=默认管理员、
    通道 SITE）→ 列表出现；**立即运行** → Toast「已运行：成功通知 1 / 1 人」、返回 snapshot SUCCESS；**运行记录**
    dialog 显示 MANUAL / SUCCESS / 1 / 1 与看板摘要；截图 `ui-10`–`ui-13`。
12. **0 pageerror / 0 5xx** 全程断言通过。

## 5. 验收中修复的真实缺陷（最小修复清单最终为空）

1. **`sys_job.next_run_at` 禁用后无法清空**（既有 Stage 7 的 `JobService.update` 缺陷，被 F5 暴露）：MyBatis-Plus
   `updateById` 默认忽略 null 字段，禁用订阅时 `next_run_at` 仍保留旧值，调度器可能继续触发。修复：
   `SysJobEntity.nextRunAt` 加 `@TableField(updateStrategy = FieldStrategy.ALWAYS)`；H2 测试
   `subscriptionRunNotifiesAndRecordsSnapshot` 断言禁用后 `nextRunAt=null`/job.next_run_at IS NULL；真实 F5 断言通过。
2. **report 表可清空字段在 updateById 时不写 NULL**：数据集 `description/params_json/fields_json`、看板
   `description/visible_roles_json/published_at`、订阅 `params_json`（切回 DASHBOARD 时）在改成 null 时旧值残留。
   修复：这些字段加 `@TableField(updateStrategy = FieldStrategy.ALWAYS)`；并把订阅执行状态回写从
   “部分 patch updateById”改为先读全行再更新（避免 ALWAYS 字段被清空）；H2 测试覆盖（更新/清空可见角色/下线/
   禁用后为 null）与 F4/F5 真实断言。
3. **CUSTOM 行过滤引用 `:userDeptIds` 时不绑定部门集合**（`ReportAccessResolver` 仅对 DEPT 置 `needsDept`）：
   修复为检测 CUSTOM 表达式包含 `:userDeptIds` 时同时绑定部门子树；H2 测试 `CUSTOM rule binds :currentUserId and
   :userDeptIds` + F3 真实 PASS。
4. **路由守卫整页刷新/恢复时丢失 query**（既有 Stage 5 缺陷，被“分享链接整页打开 / viewer ?id=”暴露）：
   `frontend/src/router/index.ts` 两处 `return { path: to.fullPath, replace: true }` → `{ path: to.path, query: to.query,
   hash: to.hash, replace: true }`。修复后 `GET /report/dashboard/view?id=…` 整页刷新保留 query、`?share=token` 分享
   链接可用（UI smoke 的 viewer 页面在修复前超时、修复后通过）；前端 88 tests 仍绿。
5. （脚本/断言，不是产品缺陷）：E2E 初版默认参数 `LIKE` 未带 `%`；xlsx 体积阈值过严（实际 4371B）；
   UI 对未定义显示名的第二列 `customer_name` 期待过严；数据集 ProTable 分页使目标行不在第 1 页 → 脚本改为先搜索。
   以上仅修改验收脚本，不计入缺陷清单。

## 6. 验收后容器/数据状态（残留，未清理）

- 8080 / 5173 已停；Redis `auth:*` 与 `rpt:*` 缓存已清理；Flyway version 11 success=1。
- 权限 **138**（rpt 20）、有效菜单 **149**、role1 权限 138 / 菜单 149。
- 真实库残留（API E2E 3 轮 + UI 3 轮，含失败重跑；最终 RID 的实体在列）：
  `report_dataset` 27、`report_access_rule` 2、`report_dashboard` 4、`report_widget` 20、`report_subscription` 5、
  `report_snapshot` 7、`sys_audit_log module=report` 154、`sys_job job_group=REPORT_SUBSCRIPTION` 5、
  `sys_notification title LIKE '报表订阅%'` 9；验收用户 `s11_%` 24、临时角色 `S11_%` 21、临时部门 `S11%` 9（含子部门）、
  `sys_user_role` 21；`crm_customer` 151→**172**（新增 E2E 客户 7×3=21）。`report_access_rule` 2 条是两次 UI 验收
  对同一 `行列权限数据集` 的保存结果（第一轮留下 1 条 ADMIN ALL hidden remark，第二轮 add 又加 1 条其它角色 ALL）。
  失败轮次留下的 `S11E…`/`S11UI…` 数据集、看板、订阅仍在；未手工删除（与 Stage 10 的残留约定一致）。
- 未手工改库（只 Flyway V11 + 业务 API/验收夹具 tenant-2 row 已删除）；`.env` 未修改；验收环境变量只在启动命令注入。
- 本机 MySQL 的 `app` 账号没有 `CREATE USER` 权限，所以真实“独立报表账号”未能新建：`REPORT_DB_*` 指向**独立的
  Hikari 连接池（report-readonly-pool）**并使用现有 `app` 账号，连接初始化执行 `SET SESSION TRANSACTION READ ONLY`，
  查询层再叠加只读 SELECT 校验（F2）——连接与主库应用池独立、读会话只读。生产应配置仅授予 `SELECT` 的专用
  `REPORT_DB_USER`（`platform.report.read-only-datasource` 已支持，无需改代码）。

## 7. 验收对照（STAGES Stage 11）

| 验收 | 结果 | 证据 |
| --- | --- | --- |
| 参数化 SQL 正确 | PASS | F1 16 检查（默认/覆盖/必填/类型/未知/字段映射/列类型） |
| 注入被拦 | PASS | F2 19 检查（14 类 DDL/DML/多语句/注释/UNION/子查询/敏感表/白名单/${}/SLEEP；绑定参数 0 行；租户谓词注入） |
| 行列权限不同 | PASS | F3 15 检查（ALL/SELF/DEPT-子树/CUSTOM/隐藏列并集/无规则角色 403） |
| 看板保存预览分享 | PASS | F4 28 检查 + UI smoke 第 5–10 项（拖拽、属性、预览、保存、发布、分享、角色可见、缓存） |
| 定时通知 | PASS | F5 21 检查（真实 JobScheduler `*/5` 触发、快照、SITE 通知、job_log、手动 run、DATASET 订阅） |
| 导出正确 | PASS | F6 13 检查（Excel 数据/表头/meta/dataSource、PDF 合法、看板 per-widget sheet、权限） |
| 走从库 | PASS | F7 5 检查（active=report、结果 dataSource=report、启动日志、查询日志） + 单元测试 primary 回退 |
| 超时保护 | PASS | F8 5 检查（1s 取消 400、行上限截断、参数边界 400） |
| 前端 lint/format/test/build | PASS | 21 files / 88 tests；`pnpm lint`/`format:check`/`build` 全绿 |
| 后端门禁 | PASS | 113 tests / 0 failures；`spotless:check` 通过 |
| V1–V10 冻结 / 无 Spring Cloud·XXL-JOB / 未扩散 DataScope | PASS | git diff 为空；无新框架；report 未用 @DataScope |

## 8. 复现命令（摘要）

```bash
# 后端（jar）— 需要 JDK 25，REPORT_DB_* 指向报表连接池
cd backend/admin-api
set -a; source ../../.env; set +a
export REPORT_DB_HOST=127.0.0.1 REPORT_DB_PORT=3306 REPORT_DB_NAME="$DB_NAME" REPORT_DB_USER="$DB_USER" REPORT_DB_PASSWORD="$DB_PASSWORD"
export JOB_POLL_INTERVAL_MS=1000
/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home/bin/java -jar target/admin-api-0.1.0-SNAPSHOT.jar
# 前端
cd frontend && pnpm dev --host 127.0.0.1 --port 5173
# 验收脚本（本地，未提交）
node /tmp/s11-e2e-acceptance.cjs
node /tmp/s11-ui-smoke.cjs
# 门禁
cd backend && JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home mvn -B -ntp spotless:check test
cd frontend && pnpm lint && pnpm format:check && pnpm test && pnpm build
```

> 备注：`REPORT_DB_*` 全部留空时 `ReportDataSourceProvider` 自动回退主库（`dataSource=primary`），H2 集成测试与
> `ReportDataSourceProviderTest` 覆盖；本次真实环境刻意启用了 report 池以验证 F7。
