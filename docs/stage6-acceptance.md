# Stage 6 验收报告 · 后台管理页面与通用组件

> 验收日期：2026-12-24（Asia/Shanghai）
> 环境：macOS · Node 26.13.0 · pnpm 12.25.1 · Vue 3.5.48 · Vite 8.4.5 · Element Plus 2.14.10 ·
> Pinia 4.1.1 · Vue Router 4.6.5 · Vitest 5.1.2 · Playwright 1.65.0（headless Chromium） ·
> JDK 21 · Spring Boot 4.0.11 · MySQL 26.7.0（真实库）· Redis 7。
> 后端为 Stage 6 新打包的 `admin-api-0.1.0-SNAPSHOT.jar`，真实 MySQL 上 Flyway 已应用 **V6**（version=6 success=1）。

## 结论

**总体：PASS。** 验收 A–E 八项全部通过；真实后端 + 无头浏览器共 **62/62** 项检查通过
（`e2e-a1` 11 + `e2e-a2` 16 + `e2e-a3` 22 + `e2e-b` 8 + `e2e-c` 5），另有初始化阶段的 **12** 项五类数据范围 API 断言通过。
**FAIL 最小修复清单：无。**

原始证据：[summary.json](./evidence/stage6/summary.json) ·
[a1](./evidence/stage6/e2e-a1.json) · [a2](./evidence/stage6/e2e-a2.json) · [a3](./evidence/stage6/e2e-a3.json) ·
[b](./evidence/stage6/e2e-b.json) · [c](./evidence/stage6/e2e-c.json) ·
[最终五类范围](./evidence/stage6/scope-final.json)；截图 12 张见 `docs/evidence/stage6/01..12-*.png`。

## 逐项验收（任务 E 的 1–8）

| # | 验收项 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | 每个页面增改删查可用、提示准确 | ✅ 通过 | 用户：新增（toast「用户已创建」）→ API 回读字段一致 → 编辑昵称（「用户已更新」）→ 重置密码（「密码已重置」，新密码真实登录成功）→ 禁用（确认框，状态「停用」）→ 启用 → 删除单条（确认框 + API 不存在）+ 角色/部门选择绑定未改；部门：新增根 A/B、新增子部门（父级 path `/A/child/`）、移动（“移动部门”对话框；path 从 `/A/child/` → `/B/child/`）、编辑名称、F→C→M 删除；角色：新增（默认数据范围「仅本人」= SELF）、编辑、删除；菜单：M→C→F 三级新增（C 路由/组件/权限码，F 权限码）、F 空权限码前端校验“按钮类型菜单必须填写权限码”、编辑、子先父后删除；字典：类型 + 数据两级新增/编辑/删除（类型存在数据时后端拒绝）；参数：新增加（非法 key 前端校验“configKey 只能包含…”）、编辑、删除；审计/登录日志只读列表 + 筛选。见 A1/A2/A3 结果 JSON 与截图 01–08。 |
| 2 | 翻页/改每页数/点列头 → 请求参数与结果正确 | ✅ 通过 | 关键字 `s6page_p0v8gqi_` 筛选配置（total=12）：初始请求 `page=1&size=10` → 10 行；点下一页 → 请求 `page=2&size=10`，展示 `_01,_00` 两条；选「20条/页」→ 请求 `page=1&size=20`，12 行；点「参数键」列头 → `sortBy=configKey&sortOrder=asc` 首行 `_00`；再点 → `sortOrder=desc` 首行 `_11`。完整请求 URL 记录在 a3 的 `2a`–`2e`。 |
| 3 | 勾选多行批量操作 → 二次确认后生效 | ✅ 通过 | 用户页用 API 建 3 个 batch 用户，搜索后勾选 2 行 → 按钮显示「批量删除（2）」→ 确认框标题「确认删除」/正文「确定删除选中的 2 个用户吗？删除后不可恢复。」→ toast「已删除 2 个用户」→ API 回读 a/b 不存在、c 保留。记录于 a1 `#3`。 |
| 4 | 下拉项来自字典接口（抽查代码，非硬编码） | ✅ 通过 | 打开用户弹窗的状态 `DictSelect`：网络请求 `GET /api/system/dicts/options/user_status`；下拉选项为「启用」「停用」，来自接口 `DictDataView`。字典 store 按 dictType 缓存并在增改删后 invalidate；页面无硬编码状态/性别/数据范围/菜单类型枚举（在 `DictSelect` 内统一 `v-for options`），`DictTag` 同源。代码审计与 A1 `#4`、C `filter-status` 结果。 |
| 5 | 改角色菜单后重新登录 → 菜单即时变化 | ✅ 通过 | 成员角色初始：菜单 `[工作台, 用户管理]`（权限 dashboard:view / user:list / dictdata:list）。管理员在角色管理「分配」弹窗（菜单/权限点/自定义部门三个树页签）取消「用户管理」菜单（1007）并勾选「参数管理」（1034），权限点取消 `system:user:list`（5006）并勾选 `system:config:list`（5033），保存 → PUT `/system/roles/{id}/assign` 200、「分配已保存…」；重新登录成员用户后侧栏为 `[工作台, 参数管理]`（页面标题为「参数配置」），`/auth/me` permissions 为 `dashboard:overview:view, system:config:list, system:dictdata:list`；`/system/config` 页面可直接打开且有真实数据；旧 `用户管理` 不再出现。见 b `5-before/5-assign-ui/5-after/5-route`、截图 09–10。 |
| 6 | 无数据/断网 → 空状态 / 重试按钮 | ✅ 通过 | 审计日志以不存在的模块筛选 → `暂无数据`（el-empty）；对 `/api/system/audit-logs` 用 `route.abort()` 断网后 ProTable 显示「加载失败 / 网络异常，无法连接服务器 / 重试」；取消拦截后点「重试」→ 行数据恢复（10 行）；网络错误由请求层统一 toast 且页面错误态独立。见 a3 `6-empty/6-network-error/6-retry`。 |
| 7 | 无权限角色 → 看不到对应按钮 | ✅ 通过 | 成员角色只有 `system:user:list` + `system:dictdata:list` 等读权限（无 create/update/delete/reset/assign）；打开用户管理页 rows=10（数据范围 ALL），可见「刷新」=1，新增用户/批量删除/行内编辑/重置密码/禁用-启用/删除按钮可见数全部 = 0（`:visible` 计数），`v-auth` 在 DOM 中隐藏（style display:none，不是条件注释）。见 b `#7`、截图 09。 |
| 8 | `/system/users` 列表数据范围随 `@DataScope` 不同而不同 | ✅ 通过 | 初始 API 验收（五类角色）：`ALL=21 / DEPT=4 / DEPT_AND_CHILDREN=5 / SELF=1 / CUSTOM=2`（`scope-final.json`；`S6E2E_*_SCOPE_*` 角色）；DEPT 看不到 a1 与 B，CHILD 看到 a1 但看不到 B，SELF 只看到自己 `created_by` 的一条，CUSTOM 只看到 `sys_role_dept` 中 deptB 的部门。前端用户页：CHILD 登录后表格用户集合与实时 `/system/users` API 完全一致（含 a1、不含 B），DEPT 登录后集合更小（少 a1）且与实时 API 一致（e2e-b `8-child/8-dept`，截图 11–12；清理前含 3 个 batch 用户，故 UI 为 8/7 行，清理后 API 重测为 5/4 行）。其他管理列表未加 `@DataScope`（代码核对 `UserAdminService.list()` 是唯一管理列表标注）。 |

**总体 PASS；FAIL 最小修复清单：无。**

## 后端新增接口 / 权限点 / 迁移

- Flyway `V6__admin_pages_rbac.sql`（真实 MySQL 已应用，**V1–V5 未改**，没有手改 schema）：
  - `sys_permission` 新增 5119 `system:dictdata:list`、5120 `create`、5121 `update`、5122 `delete`；
  - `sys_menu` 新增 1126 字典项新增 / 1127 修改 / 1128 删除（F，父 1030 字典管理）；role 1 授权（`sys_role_permission` 119–122，`sys_role_menu` 126–128）；
  - 辅助字典 `log_result`（成功/失败）、`yes_no`（是/否）；应用后 **122 权限点 / 128 菜单 / SUPER_ADMIN 122+128**。
- 字典：`GET /system/dicts/types`（分页/关键字/状态/排序）、`GET/POST/PUT/DELETE types/{id}`；`GET /system/dicts/data`（dictType/keyword/status/分页排序）、`GET/POST/PUT/DELETE data/{id}`；`GET /system/dicts/options/{dictType}`（仅启用，按 sortNo，供 DictSelect）。
- 配置：`GET /system/configs`（分页/keyword/isSystem/排序）、`GET/POST/PUT/DELETE /system/configs/{id}`。
- 日志（只读）：`GET /system/audit-logs`（module/username/userId/success/startTime/endTime/分页排序）、`GET /system/login-logs`（username/userId/success/loginType/startTime/endTime/分页排序）；时间格式 `yyyy-MM-dd HH:mm:ss`；返回 `PageResult{list,total,page,size}`；Long 仍为字符串。
- 全部 `@PreAuthorize` + 显式 `tenant_id` 归属；字典/配置写操作加 `@AuditLog(module=system)`；错误为统一 `Result` 400/404/403。
- 实现包：`module-iam/src/main/java/com/enterprise/platform/iam/admin/{entity,mapper,dto,service,controller}`；`IamMapperConfig` 的 `@MapperScan` 新增 `iam.admin.mapper`。`docs/permission-matrix.md` 已同步（122 权限点、43 system 权限点、端点表、边界）。

## 用户列表 `@DataScope`

- `UserAdminService.list()` 加 `@DataScope` 后 `DataScopeCriteria.apply(wrapper)`；仍由 TenantLine 拦器叠加 tenant 条件。
  - ALL 无条件；DEPT `dept_id = 当前用户 dept_id`；DEPT_AND_CHILDREN 子树部门 `IN`；CUSTOM `sys_role_dept` 并集 `IN`；SELF 沿用既有 `created_by = 当前用户`；空范围 `1=0`。
  - **仅** `/system/users` 列表接入；`GET /system/users/{id}` 与写接口、其他管理列表不加 `@DataScope`。
- 真实 MySQL 数据（清理后重测）：`ALL 21 / DEPT 4 / DEPT_AND_CHILDREN 5 / SELF 1 / CUSTOM 2`（`scope-final.json`）；完整用户名集合在 `scope-final.json`。
- 前端用户管理页直接显示 `/system/users` 结果（不假定 demo），页面标题注明仅本列表受 `@DataScope` 约束。

## 通用组件与页面（`frontend/src`）

- 组件：`components/ProTable.vue`（分页/列头排序/列设置/密度/多选/骨架屏/loading 遮罩/空态/错误重试）、`SearchForm.vue`（可折叠高级条件/查询/重置）、`EditDialog.vue`（新增编辑弹窗/提交 loading/防重复关闭）、`DictSelect.vue`、`DictTag.vue`、`PermissionTreeSelect.vue`（menu/permission/dept 三模式树勾选，`v-model` 字符串 ID）、`ConfirmDelete.vue`、`UploadPlaceholder.vue`；`stores/dict.ts` 按 dictType 缓存字典并失效；`utils/{table,format,confirm}.ts`。
- 页面（位于 `frontend/src/views/system/*/index.vue`，菜单 componentPath 自动映射，无需改前端菜单表）：用户、部门、角色、菜单、字典、参数配置、审计日志、登录日志；每页按钮 `v-auth` / `<Auth>`，表单校验与后端 Bean Validation 的提示/长度一致，操作后刷新并提示。
- 权限树注意：权限点分组使用合成 `module:*` 节点，**不能设 `disabled: true`**（Element Plus 会把子节点一并禁用）；当前仅在展示层隐藏分组 checkbox、保存前过滤合成 id，菜单模式自动补祖先目录。

## 测试与门禁

```bash
cd frontend
pnpm test                 # 8 files / 48 tests passed（40 基线 + ProTable 6 + DictSelect 2）
pnpm lint                 # 0 warnings, 0 errors（--max-warnings=0）
pnpm format:check         # all matched files use Prettier code style
pnpm build                # vue-tsc -b && vite build 通过

cd ../backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
mvn -B -ntp spotless:check test   # 57 tests / 0 failures / 0 errors / BUILD SUCCESS（52 基线 + Stage6 5）
```

- 后端新增 **5** 条 `Stage6AdminApiIntegrationTests`：字典 CRUD/唯一/保护/options；参数 CRUD/分页/排序/筛选；审计+登录日志过滤与租户隔离；用户列表五类 dataScope；新接口无权限 403。
- 前端新增 **8** 条：`ProTable.spec.ts` 6（首载 query、下一页后的 page=2、sort-change→sortBy/sortOrder、列设置隐藏 Email、错误重试、空态），`DictSelect.spec.ts` 2（按 dictType 调接口并渲染 mock 标签、按类型缓存/类型切换再请求）。原 v-auth 显隐单测 3 条仍在。
- 真实浏览器验收共 **62** 项（A1 11 / A2 16 / A3 22 / B 8 / C 5），全部 pass；另有初始化五范围 API 断言 12 项（`/tmp/s6-setup.cjs` 输出 `scope checks: all true`）。
- 断网用例产生的 `net::ERR_FAILED` console 日志为预期，无 pageerror/其他未预期 console error；登录/操作提示由页面统一使用 ElMessage/ElMessageBox。

## 本地验收残留（仅 data；未手改 schema）

- 清理后保留核心验收数据：`S6E2E_P0V8GQI_{MEMBER,SCOPE_DEPT,SCOPE_CHILD,SCOPE_SELF,SCOPE_CUSTOM}` 角色 5 个；用户 9 个（成员 1 + 范围用户 4 + 目标 4）；`S6E2E-*` 部门 3 个；`s6page_p0v8gqi_00..11` 参数 12 条（含审计 `module=system` 24 条、`s6%` 登录日志约 26 条）。
- 已清理失败/调试残留：失败轮次的 `S6UI-*` 部门/菜单、`s6ui_debug_p0v8gqi` 参数、3 个未使用 `s6batch_*` 用户；成功脚本的临时用户/角色/菜单/字典/参数均通过 API 删除（逻辑删除行留在库，不在列表/接口出现）；`auth:*` Redis 键已清空。
- 无 DDL 手工变更；V6 仅通过 Flyway；`mvn install -DskipTests` 重新打包 jar 后启动。后端 8080 与 Vite 5173 在验收完成后停止。旧阶段 `S4RT-*` / `S5RT_*` 数据保留。
