# 项目状态（STATE）

> 阶段进度以 `HANDOFF.md` 与 `docs/STAGES.md` 为准；本文件只保留当前会话摘要。
> 最后更新：2026-12-25（Asia/Shanghai）

## 当前目标

**Stage 15-3（演示库与演示数据种子）已完成：PASS**，已合并 `main` 并打 tag `stage-15c-done`。
**Stage 0–14 + 15-1 + 15-2 + 15-3 全部完成，无待办阶段，等用户下一条指令**。新 DDL 只可 V17+（V1–V16 冻结；本阶段未新增 DDL）。

## Stage 15-3 完成（演示库与演示数据种子）

- **新建库**：`enterprise_platform_demo`（utf8mb4 / utf8mb4_0900_ai_ci），`app` 已授权；原 `enterprise_platform` **未改**（67 表 `COUNT(*)` 与操作前逐表一致）。备份：`/tmp/stage15c-backup-20261225-214421/enterprise_platform.sql`（1.9MB，67 表；不入 git）；`docs/evidence/stage15c/backup.json`。
- **实现**：`backend/admin-api/src/main/java/com/enterprise/platform/admin/demo/{DemoDataSeeder,DemoSeedRunner}.java`；`DEMO_SEED_ENABLED=true` 开关（默认 false），`DEMO_SEED_REBUILD=true` 清理重建；种子不进 `db/migration`、无新 DDL。配置类数据用显式 tenant SQL；审批流/表单实例/报表/计费/支付回调/发票/通知/KB/开放平台全部走既有 Service/引擎。租户创建走 `TenantAdminService.create`；新租户 164 菜单 / 178 权限从 demo 默认租户 V16 catalog 逐行复制（id 偏移 +1,000,000 / +2,000,000）。
- **三套范围**：默认租户（id=1，仅业务展示数据 + 4 配置，admin/SUPER_ADMIN 保留）；星河科技 `xinghe`（STANDARD）与云帆制造 `yunfan`（ENTERPRISE）各 19 用户 / 18 部门 / 5 角色 / 164 菜单 / 178 权限 + 全套业务数据。演示密码 `Demo@123456`（admin 仍 `Admin@123456`）；`xinghe_admin`/`yunfan_admin` 登录需 tenantCode。
- **数据量（每 demo 租户）**：30 客户 / 40 联系人 / 18 商机（6 阶段各 3）/ 103 跟进（37–43 字，2–5 条/客户）/ 63 阶段日志；3 流程定义 / 16 实例（APPROVED 7、RUNNING 6、REJECTED 3）/ 24 任务 / 18 记录 / 47 节点；4 表单定义（请假/合同 v1+v2）/ 12 表单实例（含 v1 旧版本实例）；2 数据集 / 1 看板 / 6 组件（全 error=null、rows>0）；3 套餐 / 3 订阅（ACTIVE1、CANCELLED2）/ 14 用量 / 2 账单（PAID 719.00、ISSUED 699.00）/ 2 发票（ISSUED、APPLIED）/ 2 支付（SUCCESS、PENDING）/ 1 回调 / 31 事件；10 通知（已读3、未读7）/ 1 KB 空间 + 5 文档 + 4 版本 / 1 应用 + 1 Webhook；10 审计 / 12 种子登录日志 / 4 配置。
- **CRM 数据范围实测（xinghe）**：admin ALL 30、zhangsan DEPT_AND_CHILDREN（销售部）22、sunqi 3、wangwu SELF 8、zhaoliu 5、linhao 5、chenyi DEPT（财务部）2；商机 18/18/0/8/5/5/0。
- **幂等 / 重建**：首次 seed 后重启 → 三范围 `DEMO_SEED_SKIP ... alreadyComplete=true`，表计数逐行一致；`DEMO_SEED_REBUILD=true` 实际执行两轮（purge 归档→重建）→ 再重启 SKIP，计数一致。`sys_tenant_archive` 4 行 = 2 轮 × 2 租户。证据 `docs/evidence/stage15c/demo-counts-after-rebuild.tsv` == `demo-counts-after-second-start.tsv`。
- **验收**：10/10 PASS（`docs/evidence/stage15c/gates.json`）；报告 `docs/demo-data.md`；`api-verification.json` / `browser-page-tour.json` / `dashboard-browser-verification.json` / 5 张截图。admin `/auth/me` 保持 39 C / 10 M / 106 F / 178 权限；xinghe_admin 38 C / 100 F / 171 权限（无平台租户管理）；跨租户访问 404 / 平台租户管理 403；Playwright 39/39 C 页面可进、placeholder 0、pageerror 0；4.3MB dump 的 E2E/S1x 前缀扫描 0 命中。
- **门禁（基线不变）**：后端 `mvn -B -ntp -f backend/pom.xml spotless:check verify` → **142 tests / 0 fail**；前端 `pnpm test` → **37 files / 157 tests**，lint/format:check/build 通过。demo 库 Flyway `Successfully applied 16 migrations ... v16`（16 行 success=1）。未新增测试文件。
- **辅助脚本**：`scripts/demo/run-demo-backend.sh`（默认 demo DB + seed；`rebuild` 参数重建）、`scripts/demo/create-demo-database.sql`、`scripts/demo/README.md`。
- **已更新文档**：`docs/demo-data.md`、`docs/evidence/stage15c/**`、`scripts/demo/**`、`HANDOFF.md`、`README.md`、`docs/STATE.md`。

## 已知边界

- 默认租户只保留 V4 的 1 用户/1 部门/SUPER_ADMIN + 展示业务数据，不复制完整组织；其菜单/权限 164/178 与 admin `/auth/me` 39 C 不变。
- `TENANT_ADMIN` 无 `system:tenant:*`（仅平台 SUPER_ADMIN），无 `system:permission:create/update/delete`（Service 另需 SUPER_ADMIN）；xinghe_admin 的 38 C 是预期。
- `max_user_count=300` 仅展示不拦截；`package_code` 不联动 billing_plan；`form_instance_field=0`（schema 未设 indexed 字段）。
- 未灌 `sys_file`、`report_subscription`、`crm_async_job`、`crm_opportunity_approval`、`open_webhook_delivery`、`open_oauth_*` 等非 C 要求表；对应页面为空态。
- `sys_job` 3 个从默认租户复制，运行时会生成 `sys_job_log`（计数会增长）；未调用 `/billing/jobs/ensure`（避免补生成计划外账单）。
- 重建后租户 id 会变（雪花 id），日期相对 now；切库后旧 JWT/权限缓存需重新登录。
- 备份用 `--skip-lock-tables`（app 无 RELOAD/FLUSH_TABLES）；备份目录 `/tmp` 属本地临时且不入 git。
- 既有约定不变：统一 Result/PageResult、Long→String、Access 仅内存、Refresh 仅 sessionStorage、无 Spring Cloud/XXL-JOB、`@DataScope` 未扩散；**V1–V16 冻结，新 DDL 只写 V17+**。

## 速查

- 演示数据说明：`docs/demo-data.md`；证据：`docs/evidence/stage15c/gates.json`；脚本：`scripts/demo/README.md`。
- 演示账号：`admin / Admin@123456`（默认租户）；`xinghe_admin` / `yunfan_admin` + `Demo@123456`（tenantCode=xinghe / yunfan）。
- 当前 worker/后端：本地 8080 后端以 `DB_NAME=enterprise_platform_demo DEMO_SEED_ENABLED=true` 运行中（健康 UP）；Vite 5173 在 localhost。
