# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-24（Asia/Shanghai）

## 当前目标

**Stage 6（后台管理页面与通用组件）已完成并通过验收**；下一步 Stage 7（审计 / 文件 / 消息），等待用户明确指令后从 `main` 开 `stage-7`。

## Stage 6 已完成

- 后端新增 `module-iam/.../iam/admin/{entity,mapper,dto,service,controller}`：字典类型 + 字典数据（含 `GET /system/dicts/options/{dictType}`）、
  参数配置、审计日志只读查询、登录日志只读查询；全部 `@PreAuthorize` + 显式 tenant 归属；字典/配置写操作带 `@AuditLog(module=system)`。
- Flyway `V6__admin_pages_rbac.sql` 已真实应用（version=6 success=1）：新增 4 个权限 `system:dictdata:list/create/update/delete`、
  3 个 F 菜单（1126/1127/1128，父 1030 字典管理）并授 SUPER_ADMIN；新增 `log_result`/`yes_no` 字典种子。
  当前 **122 权限点 / 128 菜单 / SUPER_ADMIN 122+128**；V1–V5 未改；`docs/permission-matrix.md` 已同步。
- `/system/users` 的 `list()` 接入 `@DataScope`（`DataScopeCriteria.apply(wrapper)`；DEPT/CHILD/CUSTOM 按 `sys_user.dept_id`，SELF 沿用 `created_by`，ALL 无条件）；
  真实 MySQL 五范围结果 **ALL 21 / DEPT 4 / DEPT_AND_CHILDREN 5 / SELF 1 / CUSTOM 2**；其他管理列表未加 @DataScope。
- 前端通用组件（`frontend/src/components`）：`ProTable`（分页/列头排序/列设置/密度/多选/骨架/错误重试/空态）、`SearchForm`、`EditDialog`、`DictSelect`、`DictTag`、
  `PermissionTreeSelect`（menu/permission/dept）、`ConfirmDelete`、`UploadPlaceholder`；`stores/dict.ts` 字典 options 缓存；`types/system.ts`、`api/system.ts`、`utils/{table,format,confirm}.ts`。
- 8 个真实页面 `frontend/src/views/system/*/index.vue`（user/dept/role/menu/dict/config/audit/loginlog），由 `/auth/me` componentPath 自动映射；
  用户页含部门（含子树）/角色/状态筛选、部门/角色绑定、重置密码、启禁用、勾选批量删除；角色分配弹窗为菜单/权限点/自定义部门三树；其余页面 CRUD/筛选/分页按任务。
  字典下拉与标签全部走 `/system/dicts/options/{dictType}`，不硬编码枚举；无权限按钮用 `v-auth`。
- 测试：后端 **57 tests**（52 基线 + `Stage6AdminApiIntegrationTests` 5：字典 CRUD、参数 CRUD/分页排序筛选、审计/登录日志过滤租户隔离、用户列表五范围、无权限 403）；
  前端 **8 files / 48 tests**（40 基线 + ProTable 6 + DictSelect 2）；`pnpm lint` / `format:check` / `build` 通过；`mvn -B -ntp spotless:check test` 通过。
- 真实 E2E：Playwright 五脚本共 **62/62** checks（A1 11/A2 16/A3 22/B 8/C 5）+ 初始化 12 项范围 API 断言；见 `docs/stage6-acceptance.md`、
  `docs/evidence/stage6/`（JSON + 12 张截图）。8 项验收全 PASS，最小修复清单无。
- 阶段内修复：`PermissionTreeSelect` 权限点分组 `disabled:true` 会经 Element Plus 传播禁用所有子节点 → 去掉 disabled、隐藏组 checkbox、emit 时过滤 `module:*`；
  菜单模式自动补祖先目录；ProTable 单测 mock 参数类型；`data-testid` 位置等。
- 残留（仅 data）：核心 `S6E2E_P0V8GQI_*` 角色 5、用户 9、部门 3，`s6page_p0v8gqi_00..11` 参数 12（审计 system 24、s6 登录日志约 26）；失败/调试残留与未用 batch 已清理；
  V1–V6 未手改 schema；`auth:*` Redis 清空；8080/5173 已停。成员角色最终授权为 工作台+参数管理（页面标题「参数配置」）/config:list，不再含 user:list。

## 未完成 / 已知边界

- Stage 7 未开始：审计导出（权限 `system:audit:export`、`system:loginlog:export` V4 已有但无端点）、文件（`module-file` 空壳；V1 已有 `sys_file`）、
  消息（`module-message` 空壳；`sys_notification`/`sys_notification_template`）、调度（`sys_job`/`sys_job_log`）、前端上传替换 `UploadPlaceholder`、消息铃铛/通知设置。
- `/system/users`、`/system/roles`、`/system/menus`、`/system/depts` 仍为 List（无后端分页；用户/角色页客户端筛选分页）；只有 configs/dicts types+data/audit/login logs 返回
  `PageResult{list,total,page,size}`。
- `@DataScope` 仍只接入 `crm_customer` demo 与 `/system/users` **list()**；其余管理列表只有 @PreAuthorize + tenant，不要顺手扩散。
- 含 `DictSelect`/`DictTag` 的页面/角色需要 `system:dictdata:list`（V6 权限）才能取字典 options；否则接口 403、下拉为空。
- 软删除表唯一键不释放（dict_type / config_key / username 等）；重建同名资源前须知。
- 仍保留：Access 仅 Pinia 内存、Refresh 仅 sessionStorage、登录请求体 `uuid/code`；`DictSelect` 不硬编码；`PageResult` 用 `list/total/page/size`，Long ID 保持字符串。
- 其他阶段边界/踩坑见 HANDOFF Stage 4/5/6 记录与 `docs/permission-matrix.md`。

## 下一步：Stage 7（准备项）

1. 从干净 `main` 建 `stage-7`；读 HANDOFF、STAGES Stage 7、本文件。
2. 审计导出：`/system/audit-logs`、`/system/login-logs` 查询已可用；导出端点与 `system:audit:export`/`system:loginlog:export` 尚未用；复用 `AuditLogAspect` 的脱敏规则，导出必须鉴权 + tenant。
3. 文件：`module-file` 空壳，V1 有 `sys_file`、`ops:file:*` 权限、`file_storage_type` 字典；MinIO 兼容服务（Silo）本地运行、`.env` 的 `MINIO_*`；前端 `components/UploadPlaceholder.vue` 待替换为真实上传（预签名/分片续传/秒传 sha256/下载签名/回收站/图片处理）。
4. 消息/任务：`module-message` 空壳，V1 已有 `sys_notification`、`sys_notification_template`、`sys_job`、`sys_job_log`；WS 鉴权复用 JWT 校验，不能绕过认证；前端消息铃铛/通知设置。
5. 新 DDL 只放 Flyway `V7+`，V1–V6 不可改；不要给其他管理列表加 @DataScope；不硬编码菜单/权限/字典。
6. 保持基线：后端 57 tests、前端 48 tests/8 files、lint/format/build；CI `.github/workflows/frontend.yml` 已含 `pnpm test`。PASS 后更新 HANDOFF/权限矩阵，commit → `--no-ff` main → tag `stage-7-done`。

## 踩过的坑（Stage 6 新增）

- Element Plus `el-tree` 的节点 `disabled` 会向下传播：权限点按 module 分组不能用 disabled 组节点（否则所有权限 checkbox 都不可点）；组 id 用 `module:*` 合成并在 emit 前过滤，展示层隐藏组 checkbox。
- `el-input` 的 `data-testid` 落在内部 `<input>` 上；`el-select` 的落在根元素；E2E 选择器分别用 `[data-testid=…]` / 先点击根再选 `.el-select-dropdown:visible .el-select-dropdown__item`。
- Element Plus 弹窗二次确认：`ConfirmDelete`/`confirmAction` 用 `ElMessageBox.confirm`；确认后重新拉列表的 GET 要在点确认前 `waitForResponse` 挂好。
- `@DataScope` 在自调用/非代理调用不生效（需通过 Spring bean 代理的 `UserAdminService.list()`）；测试/真实验收用真实登录 + `/system/users`。
- 前端新建部门/菜单时后端根 path 为 `/{id}/`、子为 `/{parentId}/{childId}/`（不是固定 `/1/...`）；移动后递归刷新 path。
- 新建菜单时前端发送空字符串的 routePath 等字段，后端可能返回 `""` 而不是 `null`（显示/逻辑用 falsy 判断即可）。
- 真实验收 E2E 临时创建数据用唯一 RID 后缀并清理；脚本失败可能留软删数据，但 `deleted=0` 的残留计数在 HANDOFF 中列出。
- Stage 6 的 `sys_audit_log` 新行通过 `@AuditLog` 异步写入；E2E 用 `module=system` 过滤查看新审计，旧 `module=test` 行不改。
