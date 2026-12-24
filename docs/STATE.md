# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-24（Asia/Shanghai）

## 当前目标

**Stage 10（CRM 业务模块）已完成并通过验收**；下一步 Stage 11（报表与数据看板），等用户明确指令后再从干净 `main` 开 `stage-11`。

## Stage 10 已完成

- **V10 数据模型**（`V10__crm_business.sql`；真实 MySQL version=10 success=1；V1–V9 未改）：`crm_opportunity` 增列 `dept_id / discount_rate / contract_no / contract_amount / approval_status / approval_instance_id` + `idx_opportunity_dept`；新表 `crm_customer_transfer`、`crm_opportunity_stage_log`、`crm_opportunity_approval`、`crm_async_job`（导入导出统一任务，`file_data LONGBLOB`）、`crm_import_error`；新权限 4 个（5129–5132：`crm:customer:import`、`crm:customer:transfer`、`crm:opportunity:stage`、`crm:opportunity:approval`）；新菜单 6 个（1135 商机看板 `/crm/opportunity-board` → `crm/opportunity/board`、1136 任务中心 `/crm/job` → `crm/job/index`、1137 导入、1138 转移、1139 阶段流转、1140 发起审批）；新字典 6 个 crm_* 类型 + 21 data。**真实库：权限 128→132、有效菜单 134→140、role1 132/140、crm 权限 22、crm 菜单 25（6 C + 18 F + 1081 目录）。**
- **后端 `module-crm` 全新实现**（`admin-api` 新增依赖；`CrmModuleConfig @MapperScan`、`CrmAsyncConfig` 虚拟线程 executor）：
  - 客户/联系人/商机/跟进 CRUD（`@PreAuthorize` + 租户归属 + 写操作 `@AuditLog(module="crm")`）；高级筛选（多条件组合：keyword/owner/dept/level/type/source/status/industry/时间/金额区间）+ 排序白名单 + 分页；详情含联系人/最近跟进/商机/转移历史。
  - 客户分配/转移（`crm_customer_transfer` 历史 + 商机 owner/dept 同步）、`batch-assign`/`batch-transfer`/`batch-delete`（`{successCount, failures}`，单事务）；负责人/部门默认规则；`@DataScope` 在客户/商机列表（+ 联系人/跟进/审批的子表范围）实现差异（DEPT/SELF/ALL/跨租户 404）。
  - 商机阶段流转 `POST /crm/opportunities/{id}/stage`（终态保护、status 同步、winRate 阶段默认 10/30/50/70/100/0、阶段日志、version 乐观锁）+ 6 阶段看板 `GET /crm/opportunities/board`（count/amountSum/items、total）。
  - 跟进时间线 `GET /crm/followups/timeline?customerId`（倒序分页）+ 新增跟进同步 `customer.last_contact_at`、`opportunity.next_follow_at`。
  - 异步导入导出：模板下载（2 sheet xlsx 12 列表头）、multipart 上传（仅 .xlsx ≤5MB）→ `crm_async_job`（PENDING→RUNNING→SUCCESS|FAILED，逐行更新 `total/processed/success/failed/progress`）；逐行校验 + `crm_import_error`（row_no/field_name/message/raw_row）；导出筛选同列表→ SXSSF 写 17 列 → 下载 xlsx（仅 export + SUCCESS）；`GET /crm/jobs`、`/{id}`、`/{id}/errors`、`/{id}/download`。
  - 审批联动：`POST /crm/opportunities/{id}/approvals` 通过 `WorkflowEngineService.start(formKey+businessKey=CRM-OPP-{id}-{snowflake}, businessType=CRM_OPPORTUNITY)`；标准 formData + `request.formData` 覆盖；`crm:opportunity:approval`；`CrmApprovalEventListener` 监听 `WorkflowEvent`（INSTANCE_APPROVED/REJECTED/CANCELED）回写 `crm_opportunity_approval.status` 与 `crm_opportunity.approval_status`。
  - 选项接口 `/crm/options/{customers,users,depts,user-dept}`（`hasAnyAuthority` 任一 CRM list 权限）；IAM `UserDirectoryService` 新增 `displayNames/deptNames/existsDept/listActiveUsers/listActiveDepts`。
- **前端**：`types/crm.ts`、`api/crm.ts`、`views/crm/useCrmOptions.ts`；`views/crm/customer/index.vue`（高级筛选+ProTable+新增/编辑+分配/转移+批量+导入 dialog+导出+详情抽屉/联系人/商机/转移历史/时间线/快速跟进）、`contact/index.vue`、`followup/index.vue`、`opportunity/index.vue`（筛选/CRUD/阶段 dialog/审批 dialog/详情）、`opportunity/board.vue`（6 列看板 + 原生 HTML5 拖拽）、`job/index.vue`（当前任务进度卡 + 任务列表 + 错误明细 + 下载，PENDING/RUNNING 1.2s 轮询）；复用 ProTable/SearchForm/DictSelect/DictTag/ConfirmDelete/v-auth/notifySuccess/saveBlob/formatDateTime；无新前端依赖。
- **测试**：后端 **102**（95 + `Stage10CrmIntegrationTests` 7：CRUD/筛选/审计/跨租户、数据范围、分配转移批量、联系人/跟进时间线、看板/阶段/权限、异步导入导出+错误明细+权限、审批联动）；前端 **18 files / 79 tests**（15/70 + CustomerView 3 + OpportunityBoard 3 + JobCenter 3）；`mvn -B -ntp spotless:check test`、`pnpm lint/format:check/test/build` 全绿。
- **真实 E2E**：`docs/evidence/stage10/e2e-summary.json` **75/75 PASS**（RID `1LTH7O`；含 setup/F1–F6、63 个 RUNNING 进度快照、sawIntermediate=true、错误明细 5 行、审批 APPROVED+REJECTED、$form 条件两分支）；`ui-summary.json` **27/27 PASS**（RID `1LXANX`，18 张截图；原生 dragTo nativeDrag=true、导出下载 xlsx 验证、审批 UI 发起+通过回写；0 pageerror / 0 5xx）。
- **文档**：`docs/stage10-crm.md`（设计/schema/接口/异步/审批/边界）、`docs/stage10-acceptance.md`、`docs/permission-matrix.md` §12 + 权限 132/菜单 140、`HANDOFF.md`、本文件、`README.md`、`frontend/README.md`。
- **验收修复的真实缺陷**：① UI 分配 dialog 预填旧 dept → 分配后部门不跟随新负责人（改为 dept 默认留空，由后端按新负责人部门推导）；② H2 上 `crm_async_job.file_data` 的 `byte[]` MyBatis 映射报 BLOB→TINYINT → 用 JdbcTemplate 读 BLOB；③ `AuditLogAspect` 试图序列化 MultipartFile（`@AuditLog` 的导入接口）→ 忽略 MultipartFile。

## 未完成 / 已知边界

- Stage 11 未开始（报表与数据看板）；Stage 11 仅用户明确要求后再开。
- 边界详见 `docs/stage10-crm.md` §13：联系人/跟进范围跟随客户；导入只读第一 sheet、不可更新已有客户/导入联系人/商机；导出 ≤50000 行、结果存 LOB 不走文件中心；同一商机 RUNNING 审批只做普通检查；看板用原生 HTML5 DnD（无触摸/键盘）；异步任务为进程内 virtual-thread executor（单实例）；job 无清理/重试 API。
- 既有约定不变：PageResult{list,total,page,size}、Long→String、Access 仅 Pinia 内存、Refresh 仅 sessionStorage、字典走接口、不引 Spring Cloud/XXL-JOB。
- 残留 data（详见 stage10-acceptance.md §7）：`crm_customer` 151、`crm_contact` 10、`crm_opportunity` 16、`crm_follow_up` 12、`crm_customer_transfer` 17、`crm_opportunity_stage_log` 6、`crm_opportunity_approval` 4、`crm_async_job` 12（import 6 SUCCESS + 2 FAILED，export 4 SUCCESS）、`crm_import_error` 13；E2E 用户 29、`S10_*` 角色 21、`S10*` 部门 13；审计 module=crm 116 行（15 种 action）；权限 132/菜单 140；8080/5173 已停、Redis `auth:*` 已清；临时脚本 `/tmp/s10-e2e-acceptance.cjs`、`/tmp/s10-ui-smoke.cjs` 未提交。
- 失败重跑轮次（数据残留，最终 PASS 证据覆盖）：API E2E `1LSNLX`、`1LSTLH`、`1LT0GK` → **`1LTH7O`**；UI smoke `1LVL8K`、`1LVYB9`、`1LWAV4`、`1LWMXH` → **`1LXANX`**。

## 下一步：Stage 11 准备项

1. 从干净 `main`（已合并 Stage 10，tag `stage-10-done`）新建 `stage-11`；读 HANDOFF、`docs/STAGES.md` Stage 11、本文件、`docs/stage10-acceptance.md` 与 `docs/stage10-crm.md`。
2. 基线：后端 **102 tests**、前端 **18 files / 79 tests**；JDK 21+ 跑 `mvn -B -ntp spotless:check test`；`pnpm lint/format:check/test/build` 全绿。
3. 冻结 V1–V10，新 DDL 只写 `V11+`；`@DataScope` 只在 CRM/既有用户列表（数据集行列权限走自己的权限，不扩散 `@DataScope`）。
4. 复用：Stage 8/9 流程/表单、Stage 7 通知通道/文件导出、`sys_job` + JobHandler 白名单（不引 XXL-JOB / Spring Cloud）；ECharts 按 AGENTS 技术栈到 Stage 11 再接入。
5. 范围：数据集（参数化 SQL + 字段定义 + 行/列权限）、ECharts 拖拽/配置看板（指标卡/折线/柱状/饼图/表格）、定时报表（订阅 + 邮件/站内信）、导出 Excel/PDF、从库查询与超时保护。
6. PASS 后：`docs/stage11-acceptance.md` + `docs/evidence/stage11/` → HANDOFF 标 ✅ → 权限矩阵/STATE/README → commit → 合并 `main --no-ff` → tag `stage-11-done`。
