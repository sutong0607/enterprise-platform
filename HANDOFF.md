# HANDOFF · Enterprise Platform

> 项目一句话：Enterprise Platform 是一个多租户运营管理平台，用模块化单体承载 IAM、租户、组织、权限、审计、文件、消息、工作流、表单与 CRM 等企业运营能力。
>
> 最后更新：2026-12-25（Asia/Shanghai）
> 当前阶段：Stage 15-3 ✅（演示库与演示数据种子）；**Stage 0–14 + 15-1 + 15-2 + 15-3 全部完成**；等用户下一条指令

## 阶段进度表（唯一事实来源：[docs/STAGES.md](./docs/STAGES.md)）

| 阶段 | 主题 | 进度 |
| --- | --- | --- |
| Stage 0 | 约束初始化 + 仓库骨架 | ✅ |
| Stage 1 | 数据库与 Flyway | ✅ |
| Stage 2 | 公共基础设施 | ✅ |
| Stage 3 | 认证授权 | ✅ |
| Stage 4 | RBAC/组织/菜单/数据权限 | ✅ |
| Stage 5 | 前端骨架与权限接入 | ✅ |
| Stage 6 | 后台管理页面与通用组件 | ✅ |
| Stage 7 | 审计/文件/消息 | ✅ |
| Stage 8 | 审批流引擎 | ✅ |
| Stage 9 | 表单引擎 | ✅ |
| Stage 10 | CRM 业务模块 | ✅ |
| Stage 11 | 报表与数据看板 | ✅ |
| Stage 12 | 搜索/开放平台/计费 | 搜索/开放平台/知识库 ✅（12-1）· 计费 ✅（12-2） |
| Stage 13 | 测试/CI/CD/可观测/部署 | ✅ |
| Stage 14 | 性能与安全加固 | ✅ |
| Stage 15-1 | 清理旧占位菜单（RoutePlaceholder） | ✅ |
| Stage 15-2 | 补租户管理 + 权限点管理 | ✅ |
| Stage 15-3 | 演示库与演示数据种子 | ✅ |

## Stage 15-3 交付记录：演示库与演示数据种子 ✅

### 结论

- **验收：PASS（10/10）**；报告 [`docs/demo-data.md`](./docs/demo-data.md)，证据 [`docs/evidence/stage15c/gates.json`](./docs/evidence/stage15c/gates.json)、[`demo-counts-by-tenant.json`](./docs/evidence/stage15c/demo-counts-by-tenant.json)、[`api-verification.json`](./docs/evidence/stage15c/api-verification.json)、[`browser-page-tour.json`](./docs/evidence/stage15c/browser-page-tour.json) 与 5 张截图；操作手册 [`scripts/demo/README.md`](./scripts/demo/README.md)。
- **备份 / 建库**：`mysqldump` 备份 `enterprise_platform` 到 `/tmp/stage15c-backup-20261225-214421/enterprise_platform.sql`（1.9MB，67 张表，sha256 在 `backup.json`，不入 git）；新建 `enterprise_platform_demo`（utf8mb4_0900_ai_ci）并 GRANT 给 `app@localhost`。原库 67 表精确 `COUNT(*)` 操作前后逐表一致（0 行差异）；**未改 `enterprise_platform` 任何行**。
- **实现（方案 1）**：admin-api 新增 `admin/demo/DemoDataSeeder` + `DemoSeedRunner`。`DEMO_SEED_ENABLED=true` 才执行（默认 false）；`DEMO_SEED_REBUILD=true` 清理重建。不新增 DDL / 不改 V1–V16 / 种子不进 `db/migration`。配置类（部门/用户/角色/菜单/权限/字典/配置/CRM 基础行/审计与登录日志）用显式 tenant_id SQL；**审批流实例/任务/节点/记录、表单实例、报表、计费账单/支付/回调/发票、通知、KB、开放平台全部走既有 Service/引擎**。租户创建走 `TenantAdminService.create`（bootstrap admin/TENANT_ADMIN/工作台）；新租户菜单/权限由 demo 默认租户的 V16 catalog 逐行复制（id 偏移 +1,000,000 / +2,000,000）。
- **三套范围**：默认租户（id=1）只灌业务展示数据 + 4 条配置（保留 V4 admin/SUPER_ADMIN/164 菜单/178 权限）；**星河科技 `xinghe`（STANDARD）**与**云帆制造 `yunfan`（ENTERPRISE）**各 19 用户（含 `*_admin`）、18 部门、5 角色、164 菜单、178 权限（`sys_role_menu` 358 / `sys_role_permission` 353）与全套业务数据。账号密码：`admin`→`Admin@123456`；其余→`Demo@123456`；`xinghe_admin`/`yunfan_admin` 登录传 tenantCode。
- **数据量（每 demo 租户，exact）**：30 客户（编号 XH-/YF-）、40 联系人、18 商机（6 阶段各 3）、103 跟进（37–43 字、2–5 条/客户时间线）、63 商机阶段日志；3 流程定义（请假/合同/折扣）、16 实例（APPROVED 7 / RUNNING 6 / REJECTED 3）、24 任务、18 任务记录、47 节点；4 表单定义（请假/合同各 v1+v2）、12 表单实例（旧版本 v1 请假 3/合同 2 仍按旧 schema 渲染）；2 数据集、1 看板（6 组件：2 METRIC+BAR/PIE/LINE/TABLE，全 error=null rows>0，浏览器 3 canvas）；3 套餐（199/699/2999，月付 OVERAGE）、3 订阅（ACTIVE 1/CANCELLED 2）、14 用量、2 账单（PAID 719.00 / ISSUED 699.00）、2 发票（ISSUED/APPLIED）、2 支付（SUCCESS/PENDING）、1 有效回调；10 通知（已读 3/未读 7）、1 KB 空间 + 5 文档（2 目录 + 3 已发布，其中 1 篇 2 版）、1 应用 + 1 Webhook；10 审计 / 12 种子登录日志 / 4 配置 / 3 任务 / 22 字典类型 70 项。
- **CRM 数据范围实测**（`GET /crm/customers` total，xinghe）：admin(TENANT_ADMIN/ALL) 30、zhangsan(DEPT_AND_CHILDREN/销售部) 22、sunqi(市场部) 3、wangwu(SELF) 8、zhaoliu 5、linhao 5、chenyi(DEPT/财务部) 2；商机 18/18/0/8/5/5/0。
- **幂等 / 重建**：首次 seed 后重启 → 三范围 `DEMO_SEED_SKIP ... alreadyComplete=true`，所有表精确计数一致；`DEMO_SEED_REBUILD=true` 已执行两轮（purge 归档 → 重建）→ 再重启仍 SKIP 且计数一致（证据 `demo-counts-after-rebuild.tsv` == `demo-counts-after-second-start.tsv`）。`sys_tenant_archive` 4 行 = 2 轮 × 2 租户。
- **验证**：admin `/auth/me` 仍 39 C / 10 M / 106 F / 178 权限；`xinghe_admin` 38 C / 10 M / 100 F / 171 权限（无平台租户管理；`/system/tenants` 403 符合预期）；租户隔离：xinghe XH-、yunfan YF- 各 30，跨租户访问 xinghe 客户 id → 404；Playwright 真实 UI 登录 39/39 C 页面可进（placeholder 0、pageerror 0）；xinghe_admin CRM 列表有数据；看板 viewer 6 widgets / 3 canvas / 0 error；4.3MB dump 用 `(?i)(?<![A-Za-z0-9])(e2e|s1[0-9])` 扫描 **0 命中**。
- **门禁**：后端 `mvn -B -ntp -f backend/pom.xml spotless:check verify` → **142 tests / 0 fail / 0 error / 0 skipped**（基线不变，未新增测试）；前端 `pnpm test` **37 files / 157 tests**、lint / format:check / build 全 exit 0（基线不变）。Flyway demo 库 `Successfully applied 16 migrations ... v16`，`flyway_schema_history` 16 行 success=1；无 V17。
- **已知边界**：默认租户没有做完整 org（仍 1 用户/1 部门/SUPER_ADMIN），只是为了 admin 登录有展示数据；xinghe/yunfan 的 TENANT_ADMIN 无 `system:tenant:*`、无 SUPER_ADMIN 专属的 permission 写权限；`max_user_count=300` 仅展示不拦截；`package_code` 不联动 billing_plan；`form_instance_field=0`（表单 schema 未设 indexed 字段）；未灌 `sys_file`、`report_subscription`、`crm_async_job`、`crm_opportunity_approval`、`open_webhook_delivery`、`open_oauth_*` 等非 C 要求表（页面空态可用）；`sys_job` 从默认租户复制 3 个，运行时会产生 `sys_job_log`（计数会增长）；未调用 `/billing/jobs/ensure` 避免自动补账单；重建后租户 id 会变、日期相对 now；切换库需重新登录。备份使用 `--skip-lock-tables`（app 无 RELOAD）。
- **关键文件**：`backend/admin-api/src/main/java/com/enterprise/platform/admin/demo/{DemoDataSeeder,DemoSeedRunner}.java`；`scripts/demo/{README.md,run-demo-backend.sh,create-demo-database.sql}`；`docs/demo-data.md`；`docs/evidence/stage15c/**`；`docs/STATE.md`、`README.md`、`HANDOFF.md`。**无 V17 SQL**；无生产库写入；无新增测试文件。

## Stage 15-2 交付记录：补租户管理 + 权限点管理 ✅

### 结论

- **验收：PASS**；报告 [`docs/stage15b-tenant-permission.md`](./docs/stage15b-tenant-permission.md)，证据 [`docs/evidence/stage15b/gates.json`](./docs/evidence/stage15b/gates.json)（13 项全部 passed）+ 前后对比 + 6 张截图。
- **V16**（V1–V15 冻结）：`V16__tenant_permission_management.sql` —— `sys_menu` 1003/1026 恢复 `visible=1`；`sys_role_menu` 恢复 8 行 SUPER_ADMIN 授权（3–6 / 26–29）；`sys_tenant` 加 `package_code`（DEFAULT `STANDARD`）；新 `tenant_package` 字典（22 / 3 项 BASIC·STANDARD·ENTERPRISE）。**不新增权限行**（8 个 `system:tenant:*` / `system:permission:*` 码 V4 已有）；不删菜单/权限行；1116/1117/1122 仍隐藏。
- **租户 `/system/tenants`**：新增分页（keyword/status/packageCode，带 userCount）、详情、创建（租户+BCrypt 初始 admin+租户默认 `TENANT_ADMIN` 角色+`dashboard:overview:view`+工作台菜单/关系，新租户可登录进工作台）、编辑、启停、配额（maxUserCount）与到期（expireAt）；默认租户不可停用/不可 purge；销毁沿用 V14 `POST /{id}/purge`。**全部 service 方法要求 `tenantId==1 && SUPER_ADMIN`**（在 `@PreAuthorize` 之外；非 SUPER_ADMIN 即使有权限码也 403）。
- **权限点 `/system/permissions`**：GET list/detail（`system:permission:list`）、POST（create，三段式权限码→module/resource/action 自动拆分）、PUT（名称/描述/status；权限码不可改）、DELETE（硬删 role_permission + 逻辑删权限；被菜单引用的权限 400 保护）。CRUD 变更同样 service guard SUPER_ADMIN；更新/删除经 `RbacRelationMapper.selectUserIdsByPermission` + `PermissionService.evictUserPermissionsAfterCommit` 即时清 L1+Redis（create 无持有者无需 evict；assign 既有 evict）。
- **前端**：`views/system/tenant/index.vue`（ProTable + EditDialog + DictSelect `tenant_status`/`tenant_package` + 新建初始 admin 字段 + 启停 + 停用/销毁确认）；`views/system/permission/index.vue`（按 module 分组列表 + 新增/编辑/删除 + 状态/关键字/模块筛选）；`api/system.ts`、`types/system.ts` 补 client 与类型；`legacyRedirects` 移除了 `/system/tenant`、`/system/permission` 两条 dashboard 兜底，保留 3 条 extend 跳转；单测 `TenantView.spec.ts` 4 + `PermissionView.spec.ts` 3，E2E `stage15b-tenant-permission.spec.ts` 3 条（旧 stage15a spec 由本文件替代）。
- **真实 MySQL**：Flyway V15→V16 success=1；admin 重新登录 `/auth/me` 节点 **147→155**（C **37→39**、M 10、F **100→106**），权限仍 178；`sys_role_menu` active 173→181（role1 147→155）；`sys_menu` active 164（总行 173 不变）、visible=1（含已删 9 行）54→56；`sys_permission` 178 不变、role1 grants 178 不变。
- **验证**：admin `/auth/me` C=39 且 1003/1026 在、1116/1117/1122 不在；39/39 C 都有对应 `.vue`；Playwright 39 页全部打开（placeholder 0、pageerror 0）、3 条 extend old bookmark redirect OK；真实 API 新建租户可登录（/auth/me 工作台）且权限点 create→角色 assign→user 拿到→status 0 立即消失→reenable→delete 后消失；`Stage15bTenantPermissionIntegrationTests` 4/4（CRUD/越权/缓存/默认租户/归档）。
- **门禁**：后端 `mvn -B -ntp -f backend/pom.xml spotless:check verify` → BUILD SUCCESS，**142 tests / 0 fail / 0 error / 0 skipped**（Stage 14 基线 138 + 4）；前端 lint / format:check / build exit 0，`pnpm test` **37 files / 157 tests**（Stage15-1 35/150 + 2 files/7）；E2E 全量（带 E2E_MYSQL_*）**10 passed / 50.7s**（既有 7 + Stage15b 3）。H2 test-schema 补齐 `sys_tenant` 6 列 + package_code、`tenant_package` 字典、6 个缺失 permission seed。
- **边界**：新租户只 bootstrap 工作台（不复制 178 权限/164 菜单的全租户级目录；需要更多权限后续另做租户初始化）；`max_user_count` 仅管理/显示、不做用户创建配额拦截（status/expire 仍由既有登录查询强制）；`package_code` 只是展示元数据、不联动 billing_plan；`permissionCode` 不可改（@PreAuthorize/sys_menu 引用），删除被菜单引用的权限 400；`1115 平台扩展` 仍是空 M；权限列表 178 条全量加载后前端分组筛选（无分页）；E2E 残留 3 条 archive + 逻辑删除的 `s15b_*` 测试行（deleted=1），active 计数不受影响。
- **关键文件**：`V16__tenant_permission_management.sql`、`iam/tenant/TenantAdmin{Controller,Dtos,Service}.java`、`rbac/{controller/PermissionAdminController,service/PermissionAdminService,dto/PermissionDtos,mapper/SysPermissionMapper,mapper/RbacRelationMapper}.java`、`frontend/src/views/system/{tenant,permission}/index.vue`、`frontend/src/api/system.ts`、`types/system.ts`、`router/legacyRedirects.ts`、tests above、`docs/stage15b-tenant-permission.md`、`docs/evidence/stage15b/**`、`HANDOFF.md`、`docs/STATE.md`、`docs/permission-matrix.md`、README。

## Stage 15-1 交付记录：清理旧占位菜单 ✅

### 结论

- **验收：PASS**；报告 [`docs/stage15a-placeholder-cleanup.md`](./docs/stage15a-placeholder-cleanup.md)，证据 [`docs/evidence/stage15a/gates.json`](./docs/evidence/stage15a/gates.json)（12 项全部 passed）+ 6 张截图 + 前后菜单树。
- **处理对象（盘点确认的 5 个 C 占位菜单）**：1003 租户管理、1026 权限点管理、1116 统一搜索、1117 开放平台、1122 知识库。
- **V15**（V1–V14 冻结）：新增 [`V15__cleanup_placeholder_menus.sql`](./backend/admin-api/src/main/resources/db/migration/V15__cleanup_placeholder_menus.sql) —— 5 个 `sys_menu.visible` 1→0；删除 `sys_role_menu` 17 行（5 个 C + 它们 12 个 F 子按钮的授权，避免 /auth/me 出现孤儿 F 根节点）；9 条旧权限（`search:global:query` / `openplatform:*`×4 / `knowledge:document:*`×4）的 `sys_permission.description` 标 `DEPRECATED (Stage 15-1)`。**不删任何菜单行/权限行**，`sys_role_permission` 未动。
- **真实 MySQL**：重启 admin-api 后 Flyway `validated 15` → V14 迁移到 **V15 success=1**；`flyway_schema_history` version=15 success=1。
- **菜单/权限前后**：`/auth/me`（admin 重新登录）节点 **164→147**（C **42→37**，M 10，F **112→100**），根 11 不变，**权限 178→178 不变**；`sys_menu` 总行 173 不变、visible=1 59→54；`sys_role_menu` active 190→173（role1 164→147）；`sys_permission` 178 不变、role1 grants 178 不变；dashboard“可见菜单”52→47。
- **前端路由兼容**（[`frontend/src/router/legacyRedirects.ts`](./frontend/src/router/legacyRedirects.ts)，静态路由注册在 catch-all 之前，`resetDynamicRoutes()` 不会移除）：`/extend/openplatform`→`/open/app`；`/extend/knowledge`→`/kb/doc`；`/extend/search`→`/dashboard`（搜索现在是顶栏 `GlobalSearch` 对话框，无独立 view）；另对无实现的两条旧书签 `/system/tenant`、`/system/permission` 兜底 →`/dashboard`，避免 404。单测 [`legacyRedirects.spec.ts`](./frontend/src/router/__tests__/legacyRedirects.spec.ts)。
- **验证**：Flyway 成功；admin `/auth/me` 5 个旧 id 全部不在树中，37 个 C 全有对应 `.vue`；Playwright（真实栈 + UI 验证码登录）逐个打开 **37/37** 页面（`.placeholder-page` 0 个、0 pageerror），5 条旧路径均跳转到目标且无占位/404；截图 + `browser-verification.json`。
- **门禁**：后端 `mvn -B -ntp -f backend/pom.xml spotless:check verify` → BUILD SUCCESS，**138 tests / 0 fail / 0 error**；前端 `pnpm lint` + `format:check` + `build` 全 exit 0，`pnpm test` **35 files / 150 tests**（Stage 14 基线 34/149 + 新 legacyRedirects 1）；新增 E2E [`stage15a-placeholder-cleanup.spec.ts`](./e2e/specs/stage15a-placeholder-cleanup.spec.ts) → **2 passed / 34.0s**。
- **未改业务代码**：只动 V15 配置迁移、前端 router/单测/E2E、文档与证据。`@DataScope` / BCrypt / 鉴权未变；无 Spring Cloud / XXL-JOB。
- **边界**：1003/1026 确实仍无实现（本次仅隐藏+旧书签兜底，不伪造页面）；旧权限仅标 DEPRECATED 且仍授权；菜单 20s Caffeine 缓存通过重启清掉（部署需发布窗口或等 TTL）；`1115 平台扩展` M 节点仍在 /auth/me 但无可见子项，侧边栏 `visibleChildren.length===0` 自动跳过。
- **改动文件**：`V15__cleanup_placeholder_menus.sql`、`frontend/src/router/{legacyRedirects.ts,index.ts,__tests__/legacyRedirects.spec.ts}`、`e2e/specs/stage15a-placeholder-cleanup.spec.ts`、`docs/stage15a-placeholder-cleanup.md`、`docs/evidence/stage15a/**`、`HANDOFF.md`、`docs/STATE.md`。

## Stage 14 交付记录：性能与安全加固 ✅

### 结论

- **验收：PASS（A–D 全部完成，关键项无 FAIL）**；证据汇总 `docs/evidence/stage14/gates.json`（14 项 `allPassed=true`）；报告 [`docs/stage14-acceptance.md`](./docs/stage14-acceptance.md)、性能 [`docs/stage14-performance.md`](./docs/stage14-performance.md)、安全/数据保护 [`docs/stage14-security.md`](./docs/stage14-security.md)。
- **约束**：V1–V13 冻结、仅新增 **`V14__perf_indexes.sql`**（3 个索引 + `sys_tenant_archive` 表 + `sys_user.mobile` 扩为 VARCHAR(255)）；未引 Spring Cloud / XXL-JOB；`@DataScope` 未扩散；BCrypt cost 未降；密钥不入库；本地真实 MySQL Flyway **V14 success=1**；新库 Testcontainers MySQL 8.4 迁移 V1..V14 通过（14 applied）。
- **门禁（最终重跑）**：后端 `mvn -B -ntp spotless:check verify` → **138 tests / 0 failures / 0 errors / 0 skipped**（Stage 13 基线 127 + 11 新测试）；核心行覆盖 common 88.3% / iam 89.0% / workflow 90.8% / form 80.8% / crm 88.5% / billing 85.0%（permission N/A）→ `scripts/check-backend-coverage.mjs` PASS；前端 `pnpm test:coverage` → **34 files / 149 tests**（基线 33/145 + `markdown.spec` 4），核心 lines **79.87%** / statements 77.22% / branches 66.8% / functions 80.46%；`pnpm lint` / `format:check` / `build` 全 exit 0；集成 `-Pit` **6/6**（V14）；E2E **7/7**（RID `E14E2E`，新前端+新后端，14s）。
- **A. 性能**：k6（`perf/k6/core-flow.js`，6 场景：login/auth_me/crm_customers/workflow_todo/report_query/billing_bills，真实栈 20s 并行）→ 目标读接口 P95<300ms/错误<0.5%/login<800ms 全部 PASS；before 总 P95 28.6ms/0% → after warm 41.6ms/0%；login 127.9→153.4、me 18.6→**15.0**、customers 21.3→32.2、todo 31.1→43.2、report 19.1→28.9、bills 36.2→56.5（**after 测量时宿主 load 9–20，无关系统进程占 CPU，墙钟偏高已如实记录，不据此宣称全面提速**；确定性收益见 SQL/缓存/bundle）。慢日志（`long_query_time=0.05`，`my.cnf` 重启）48 条 → TOP SQL；EXPLAIN：`billing_bill` 列表与 `wf_task todo` **filesort 消除**（V14 索引），`/auth/me` 菜单树为 TOP1（12 次 1345ms）→ 菜单缓存。缓存：权限 Caffeine L1+Redis L2、菜单 L1 20s（key 含权限 hash）、字典选项 L1 60s+Redis 300–360s jitter（负缓存）、报表 L1≤15s+Redis；写路径先 DB 后 evict；Redis 故障回源。线程/连接：虚拟线程开启（可 env 关）、Tomcat 200/8192/20s、Hikari 20/5/3s/leak 20s、Redis 2s、优雅停机 20s。前端：Element Plus 改按需自动引入（`unplugin-vue-components` devDep）+ Sentry 懒加载（DSN 空不下载）+ target es2022；**入口 JS 1303→678KB（-48.0%）、入口 CSS 376→135KB（-64.0%）**；Lighthouse desktop **Performance 100 / LCP 511ms / CLS 0 / TBT 0ms**；Playwright event timing **INP 32ms**（LCP 168ms/CLS 0）全 good。
- **B. 缓存治理**：击穿 = `Caffeine.get(key, loader)` 单飞（8 线程并发→loader 1 次单测）；穿透 = 空结果负缓存；雪崩 = Redis TTL 300–360s 抖动 + L1 有界 + Redis 失败回源（fail-open）；一致性 = 写后 evict（dict L1+L2；权限 after-commit L1+Redis；菜单权限 hash+T20s；报表 TTL+L1≤15s）；`Stage14CacheUnitTests` 3/3。
- **C. 安全**：`Stage14SecurityIntegrationTests` 5/5——① 响应头（nosniff/DENY/no-referrer/Permissions-Policy/CSP `default-src 'none'`）+ **HSTS 仅 HTTPS/X-Forwarded-Proto**；② `sys_user.mobile` **AES-256-GCM `enc:v1:`**（随机 IV，key `FIELD_ENCRYPTION_KEY` 空回退 JWT secret；V14 列宽）DB 密文/API 解密/审计 phone `***`（全表无原号）；③ SQLi：report dataset UNION/堆叠 →400、sortBy 堆叠 DDL 不生效、CRM keyword/搜索 `' OR 1=1 --` →0 行无泄漏；④ CSRF：Cookie-only →401、登录无 Set-Cookie；⑤ 无权限角色跨 **report/file/billing/KB/CRM/workflow 8 端点 403**、管理员 200。既有 Stage4 五数据范围/越权/跨租户测试全部保留通过。限流：`AbuseRateLimitFilter`（captcha 120/min、login 60/min、payment-callback 120/min per IP；Redis INCR 60s+内存回退；429+Retry-After+X-RateLimit-Limit+Result+traceId；dev/prod 启用、H2 默认关）→ `Stage14RateLimitIntegrationTests` 低配额第 3 次均 429；既有失败锁定/开放平台限流/回调 nonce 保持。XSS：`markdown.spec.ts` 4（script/onerror 转义、javascript:/data: 不生成链接、代码块转义）。依赖：**Trivy 0.62.1 fs（vuln,secret,HIGH/CRITICAL）→ 19 依赖文件，0 高危、0 secret**；新增 `.github/dependabot.yml`（maven/npm/actions/docker）。上传：既有扩展名+Content-Type 白名单+大小/分片/sha256+短时签名 URL（下载 60s/上传 900s）；**魔数嗅探未实现（残留）**。
- **D. 数据保护**：新增 `POST /system/tenants/{id}/purge`（`system:tenant:delete`，`@AuditLog tenant-purge`）→ `TenantLifecycleService` 单事务：全租户行 JSON 归档到 **`sys_tenant_archive`**（V14；table_counts_json/archive_json/status/reason/created_by/created_at）→ 软删 sys_tenant → **物理 DELETE 所有 tenant_id 行**；默认租户 1 → 400、未知 → 404、缺 reason → 400；archive 表排除在清理循环；`Stage14DataProtectionTests` 2/2。日志留存：新增 `LogRetentionService`（`@Scheduled 0 30 3 * * *`；audit 180d / login 90d；5000/批；幂等；dev/prod 启用 H2 关；失败 WARN）；`logRetention…` 测试覆盖。导出脱敏既有（`SensitiveDataMasker` 用于审计/登录日志导出）。
- **修复的真实问题**：① mobile 列 32 放不下 59 字符密文 → V14 扩 255；② H2 test-schema 缺 `system:tenant:delete` → 仅测试 seed 补 ID 998（真实库 5005 已在 V4）；③ H2 `information_schema` 大小写/`DATABASE()` → 用 `SCHEMA()`+`LOWER(...)`，归档计数 key 统一小写；④ 菜单树无缓存（TOP1 慢 SQL）→ 20s keyed-by-permission-hash 缓存；字典缓存初版非单飞 → `Caffeine.get(key,loader)`；⑤ 前端 Element Plus 按需自动引入后首次 Vite dev 依赖优化 reload 导致 UI smoke 一次失败（预热后通过；CI `retries=1`）；⑥ k6 `exec` 需 `k6/execution` import、setup 不能复用第 0 个一次性验证码（修后 baseline 0 失败）；⑦ 压测时 `mvn verify` 重打包正在使用的 jar → `ClassNotFoundException`（重启；运维注意）；⑧ after 轮宿主 load 9–20 噪声（记录，不当作提速依据）。
- **已知残留（如实）**：`crm_contact.mobile`/`crm_customer.phone` 仍明文（审计/导出已脱敏）；`sys_user.mobile` 历史存量未回填加密（新写加密、读兼容）；无身份证字段；回调原始日志未加密；`FieldCipher` 密钥轮换未做；导出动作未单独审计；大租户归档为 DB LONGTEXT JSON；上传无魔数嗅探；无全局统一 API 限流（仅 captcha/login/callback + 开放平台）；before/after 墙钟受宿主噪声；CI/Trivy 镜像扫描/Dependabot 仍需 GitHub 远端确认；L1 跨实例失效以短 TTL 兜底。
- **关键文件**：`docs/stage14-{acceptance,performance,security}.md`、`docs/evidence/stage14/**`（gates/coverage/perf-summary/perf-before/after/slow-sql-before/after/bundle-*/lighthouse-*/web-vitals-lab/trivy-*/security-summary/integration-summary）；`backend/admin-api/src/main/resources/db/migration/V14__perf_indexes.sql`；`common/.../crypto/FieldCipher.java`、`common/.../web/SecurityHeadersFilter.java`、`module-iam/.../service/{PermissionService,MenuService}.java`、`module-iam/.../admin/service/{DictAdminService,DictOptionCache,LogRetentionService}.java`、`module-iam/.../security/{AbuseRateLimitFilter,RateLimitCounter}.java`、`module-iam/.../tenant/{TenantLifecycleService,TenantLifecycleController,TenantPurgeResult}.java`、`module-iam/.../config/FieldCipherConfig.java`、`module-report/.../service/RedisReportCache.java`、`module-iam/src/main/resources`?（admin-api application*.yml）；前端 `vite.config.ts`、`main.ts`、`utils/monitoring.ts`、`utils/__tests__/markdown.spec.ts`；`perf/**`、`e2e/tools/measure-web-vitals.mjs`、`.github/dependabot.yml`；staging tests `Stage14{SecurityIntegrationTests,DataProtectionTests,RateLimitIntegrationTests,CacheUnitTests}.java`；`Stage13TestcontainersIT.java`（V14 断言）。
- **验收残留（数据/环境）**：V14 已应用本地 MySQL（14/1；索引 3 个；`sys_tenant_archive` 表）；本地 DB 有 E2E `E14E2E` 数据（E14* 套餐/订阅/账单/发票/支付/客户/数据集/看板、E14* 角色/用户）；测试 `s14_*` 行已清理；Redis 新增 `cache:dict:options:*` 与 `rl:*`（短 TTL 自然过期）；`perf/results`、`perf/captchas.json`（gitignore）本地保留；`/tmp` 脚本与 lighthouse json 不提交；后端 8080、Vite 5173、preview 4173 验收结束已停；备份 dump/`/tmp` 文件未入库。

## Stage 13 交付记录：工程化与上线 ✅

### 结论

- **验收：PASS（A–G 全达标）**；证据汇总 `docs/evidence/stage13/gates.json`（16 项门禁 `allPassed=true`）；报告 [`docs/stage13-acceptance.md`](./docs/stage13-acceptance.md)、设计与操作 [`docs/stage13-cicd-observability.md`](./docs/stage13-cicd-observability.md)、上线/回滚清单 [`docs/stage13-release-checklist.md`](./docs/stage13-release-checklist.md)。
- **约束**：V1–V13 冻结、**本阶段无新 DDL**（无 V14）；未引 Spring Cloud / XXL-JOB；`@DataScope` 未扩散；生产必须注入 `BILLING_CALLBACK_SECRET`（compose `${VAR:?}` 强制）；`POST /billing/jobs/ensure` 写入部署/上线清单。
- **门禁最终**：后端 `mvn -B -ntp spotless:check verify` → **127 tests / 0 failures / 0 errors / 0 skipped**（基线 124 + `Stage13ObservabilityUnitTests` 3）；JaCoCo 核心模块行覆盖 **common 89.0% / iam 90.0% / workflow 90.8% / form 80.8% / crm 88.4% / billing 85.0%**（`permission` 空壳 N/A；全后端 84.5%，门禁 ≥70% 通过，`scripts/check-backend-coverage.mjs`）；前端 `pnpm test:coverage` → **33 files / 145 tests**（基线 28/109 保留；+5 files/+36），核心口径 lines **79.76%**、statements 77.08%、branches 66.87%、functions 80.28%；`pnpm lint`/`format:check`/`build` 全 exit 0。
- **集成（Testcontainers）**：`Stage13TestcontainersIT`（MySQL 8.4 + Redis 7，`@ActiveProfiles("it")`，`-Pit` failsafe）→ **6/6 PASS**：Flyway V1..V13(`applied=13`、权限 178、MySQL 8.4、Redis)、认证（Redis 验证码/登录/me/refresh）、多租户+数据权限、工作流+表单、计费幂等（用量/账单/发票 PDF/支付/回调重放/伪造签名 403/ledger 单条）、traceId→audit DB。无 Docker 时 `@EnabledIf` 整类跳过；`IT_MYSQL_URL`/`IT_MYSQL_USER`/`IT_MYSQL_PASSWORD`/`IT_REDIS_HOST`/`IT_REDIS_PORT`/`IT_REDIS_PASSWORD` 可指外部门服务；**CI 用 service containers（mysql:8.4 + redis:7）**；默认 `mvn test` 不变（仍 H2 127 单测，不碰 Docker）。
- **E2E（Playwright，`e2e/`）**：7 条主流程 spec，真实栈 **7/7 PASS**（RID `E13FN2`，15.5s）——`auth`（UI 验证码登录 + 无权限 403/管理员 200）、`ui-smoke`（9 个关键页面 0 pageerror/0 5xx + 截图）、`workflow-form`、`crm-report`、`tenant-isolation`（MySQL 第二租户 fixture）、`billing`（**套餐→订阅→用量→账单→发票→支付回调→退款** + 幂等 + 伪造签名 403）；`billing.spec.ts` 开头取消租户遗留 ACTIVE/PENDING 订阅以可重复；root `pnpm e2e` / `pnpm e2e:ui`；环境变量 `E2E_*`（见 `e2e/README.md`）。证据 `e2e-summary.json`/`e2e-results.json`/`ui-main-pages.png`。
- **CI/CD**：`ci.yml` 统一流水线（删旧 backend.yml/frontend.yml）：`backend`（Spotless + 127 单测 + JaCoCo aggregate + 覆盖率门禁）→ `frontend`（lint/format/test:coverage/build）→ `integration`（service containers）→ `docker`（`backend/Dockerfile` 多阶段 maven→JRE21 非 root；`frontend/Dockerfile` node→nginx 1.27；Trivy CRITICAL 门禁 + HIGH 报告；main 推 GHCR sha/latest）→ `e2e`（仅 workflow_dispatch + run_e2e=true；service mysql/redis + `FILE_STORAGE=memory`）。**本地验证**：两镜像 `docker build` 成功（backend 613MB / frontend 80.4MB）；`docker compose -f docker-compose.prod.yml config -q`（base/+tls/--profile monitoring）exit 0（必填密钥缺失会失败）；`docker-compose.prod.yml`（mysql/redis/minio+init/backend/nginx，卷+健康检查，可选 monitoring profile prometheus v3.1.0+grafana 11.4.0）、`docker-compose.tls.yml`；**`ci.yml` 未在真实 GitHub 远端起跑（YAML 已校验）**；Trivy 仅配置在 CI（本地未装）。
- **Nginx**：`deploy/nginx/nginx.conf` + `snippets/` + `conf.d/enterprise-http.conf` + `https.conf.template` + `certs/README.md`；实测（构建镜像+本机后端）：安全头 5 项、SPA 回退 200、`/api/auth/captcha` 反代 200、`/assets/*` immutable+gzip、边缘 `/actuator/**` 404、JSON access log `trace_id`；TLS 自签实测 443 200 + 80→443 301 + HTTPS SPA 200（`nginx-tls-check.json` 4/4）。
- **可观测**：Actuator+Micrometer+Prometheus（`micrometer-registry-prometheus`，`/actuator/prometheus` 实测 615+ 行，`http_server_requests_seconds_*`/`hikaricp_*`/`jvm_*`/`logback_events_total`）+ 自定义 `platform_jobs_enabled`/`platform_jobs_backlog`/`platform_jobs_failures_recent`/`platform_billing_callback_failures`/`platform_db_slow_queries_total`（MyBatis `Executor` 插件，`SLOW_SQL_THRESHOLD_MS` 默认 500ms）；traceId 贯穿（Nginx map → `TraceIdFilter` 接受 `X-Trace-Id` 或 W3C `traceparent` → MDC → response header + `Result.traceId` + `sys_audit_log.trace_id` → ECS JSON 顶层 `traceId`；同线程 JDBC/Redis 日志继承）；实测 `observability.json` **11/11** + `slow-sql-probe.json`（控锁 5s → `updateById` 4.2s → counter=1 + WARN 带 `S13TRACE0005`）；`application-prod.yml` ECS 结构化 JSON（`LOG_FORMAT=ecs`，`TraceIdFilter: DEBUG` 访问行）+ datasource/redis/flyway 环境变量配置（原 prod 缺 datasource 不能启动 → 已修）；prod profile 实测 `prod-profile.json` 5/5（readiness/liveness 200、prometheus 200、api-docs 404、ECS 日志含 traceId）；Grafana 看板 15 panel + provisioning（未在真实 Grafana 渲染）；告警 10 条（`alerts.yml`）+ promtool 单测（`alert-tests.yml`，6 条核心 firing）**SUCCESS**；Sentry `@sentry/vue@11.29.0`（DSN 为空完全禁用，`monitoring.ts` + 单测）、自研 Web Vitals（LCP/CLS/INP/TTFB，beacon + Sentry `captureMessage`，4 单测）、Source Map（仅 DSN 设置时 hidden；`sentry-cli sourcemaps upload` 文档 + CI secrets）。
- **回滚/备份演练**：**7/7 PASS**（`rollback-drill.json`/`.md`）：真实 MySQL 全库 mysqldump（1.5MB/66 表）→ API 写模拟坏发布（+1 套餐/审计）→ 恢复 → 行数回基线、演练数据消失、Flyway 13/13/无失败、health 200 + `/auth/captcha` 200，恢复 0.98s；app 账号无 `RELOAD/FLUSH_TABLES/SUPER` → dump 用 `--skip-lock-tables --no-tablespaces --set-gtid-purged=OFF`，restore 过滤 binlog/GTID 行 + `--binary-mode`（生产用 DBA `--single-transaction`，写入清单）。
- **发现并修复的真实问题**：① `application-prod.yml` 缺 datasource/redis/flyway → prod 无法启动（补）；② 健康探针全局开启破坏 `AdminApiApplicationTests.healthEndpointIsUp`（断言无 `groups`）→ 探针移到 prod profile；③ Nginx map 正则 `{8,64}` 未加引号 → emerg（加引号）；`/assets/` 重复 Cache-Control（去掉 `expires 1y`）；④ 前端新测试 `vue-tsc` 类型错误（`AuditLogQuery.keyword`/`FormOption.children`/Sentry v11 无 `sendDefaultPii`）→ 修正，build 通过；⑤ prod 下 trace 访问行原为 DEBUG 不输出 → prod 该 logger 设 DEBUG；⑥ 回滚演练权限边界 → 调整命令并写入清单。
- **已知边界（如实）**：GitHub Actions 未在真实远端跑（首推后确认首轮）；Trivy 本地未执行（CI）；Grafana 未真实渲染；K8s 模板未真实集群 apply、Helm 未提供（可选）；未引 OTel SDK/Collector（按“至少 traceId 贯穿”）；E2E `auth` UI 在并发 `mvn verify` 高负载时曾 1 次超时（空载重跑 7/7）；覆盖率不含页面视图（E2E 覆盖）；本地 E2E/探针只写测试数据（`E13*`/`S13*`），对 Stage 12 数据取消了遗留 ACTIVE 订阅并新增 E2E 数据（仅数据，未改 schema）；验收结束已停 8080/5173/8081、删除 `s13-nginx` 容器、清理 Redis 验证码键、未提交 `.env`/证书/备份 dump（`/tmp`）。

### 关键文件（Stage 13）

- 构建/CI：`.github/workflows/ci.yml`；`scripts/check-backend-coverage.mjs`；`backend/pom.xml`（JaCoCo 0.8.13）；`backend/admin-api/pom.xml`（micrometer-registry-prometheus、testcontainers 2.0.5、jacoco report-aggregate、`it` profile failsafe）；`frontend/vitest.config.ts`（coverage 核心口径+阈值）、`frontend/package.json`、`frontend/vite.config.ts`。
- 后端：`admin-api/.../observability/{PlatformMetrics,SlowSqlMetricsInterceptor}.java`、`admin-api/.../config/ObservabilityConfig.java`；`common/.../web/TraceIdFilter.java`（traceparent）；`module-iam/.../config/SecurityConfig.java`（actuator health/info/prometheus 放行）；`application.yml` / `application-prod.yml`（prometheus、metrics、probes（prod）、ECS JSON、prod datasource/redis/flyway）；测试 `Stage13TestcontainersIT.java`、`Stage13ObservabilityUnitTests.java`、`src/test/resources/application-it.yml`。
- 前端：`src/utils/{monitoring,webVitals}.ts`、`src/main.ts`；单测 `src/api/__tests__/apiModules.spec.ts`、`src/utils/__tests__/{formSchema,utils,webVitals}.spec.ts`、`src/stores/__tests__/uiStores.spec.ts`。
- E2E：`e2e/package.json`、`e2e/playwright.config.ts`、`e2e/playwright.config.ts`、`e2e/support/api.ts`、`e2e/specs/{auth,ui-smoke,workflow-form,crm-report,tenant-isolation,billing}.spec.ts`、`e2e/README.md`。
- 部署/监控：`backend/Dockerfile`+`.dockerignore`、`frontend/Dockerfile`、根 `.dockerignore`；`docker-compose.prod.yml`、`docker-compose.tls.yml`；`deploy/nginx/**`；`deploy/k8s/**`；`deploy/monitoring/{prometheus.yml,alerts.yml,alert-tests.yml}`、`deploy/monitoring/grafana/{dashboards/enterprise-platform.json,provisioning/**}`。
- 文档/证据：`docs/stage13-acceptance.md`、`docs/stage13-cicd-observability.md`、`docs/stage13-release-checklist.md`；`docs/evidence/stage13/{gates.json,backend-coverage.json,frontend-coverage-summary.json,integration-summary.json,e2e-summary.json,e2e-results.json,e2e-final.log,ui-main-pages.png,observability.json,slow-sql-probe.json,prod-profile.json,nginx-tls-check.json,alerts-promtool.log,rollback-drill.json,rollback-drill.md}`；`.env.example`、`README.md`、`e2e/README.md`、`deploy/k8s/README.md`、`deploy/nginx/certs/README.md`。

## 技术栈（唯一口径见 AGENTS.md）

- 前端：Vue 3.5 + TS + Vite + Pinia + Vue Router 4 + Element Plus + TanStack Query(Vue) + VueUse + axios + ECharts
- 后端：JDK 21 + Spring Boot 4.0.11 + Spring Security 7.0.10 + MyBatis-Plus 3.5.17 + MySQL 8.4 LTS（本机验收为 26.7.0）+ Redis 7 + Flyway + springdoc-openapi 3.0.3 + JJWT 0.13.0
- 已接入：Web MVC、Actuator、springdoc、MyBatis-Plus、Flyway、Validation、AspectJ、Jackson 3、Spring Security 7、Spring Data Redis（Lettuce 6.8.2）、JJWT 0.13.0；MapStruct、Lombok 仍未接入，技术栈不替换。
- Stage 4 的 RBAC/组织/菜单/数据范围实现放在 `module-iam` 的 `iam.rbac.*`、`iam.datascope.*` 包（复用认证域与显式租户查询）；没有改其余业务模块（`module-org/permission` 等仍为空壳）。
- Stage 5 前端接入：Vue 3.5 + Pinia + Vue Router 4 + Element Plus 2.14；新增依赖 `@element-plus/icons-vue`（菜单图标）与 devDeps `vitest` / `@vue/test-utils` / `jsdom` / `axios-mock-adapter`。TanStack Query / VueUse / ECharts 仍留后续阶段。
- Stage 6 后端新增 `module-iam` 的 `iam.admin.*`（entity/mapper/dto/service/controller，字典/参数/审计/登录日志）与 `V6__admin_pages_rbac.sql`；前端新增 8 个真实 `views/system/*` 页面与 8 个通用组件；未引入新依赖（Vitest 等沿用 Stage 5）。
- Stage 9 前端新增 `FormRenderer`/`FormFieldControl`/`FormDesigner` 与 `views/form/{definition,instance}`；无新依赖；`module-form` 后端依赖 `module-workflow`（端口反转）与 `module-iam`。
- Stage 11 新增 `module-report`（数据集 SQL 护栏/参数绑定、行列权限、只读报表数据源、看板/组件、订阅/快照/通知、Excel/PDF 导出）；`admin-api` 依赖它；`module-report` 依赖 `module-iam`（角色/用户/部门查找）与 `module-message`（`NotificationService`/`JobService`/`JobHandler`/`JobScheduler`）；新增后端依赖 `jsqlparser 5.2`（已在本地 m2 的 MyBatis-Plus 传递依赖中）与 POI（复用 Stage 10）；前端首次接入 **ECharts 6.1.0**（唯一新依赖），`views/report/*`；无 Spring Cloud/XXL-JOB，`@DataScope` 未扩散。
- Stage 10 新增 `module-crm` 实现（客户/联系人/商机/跟进 + 分配/批量 + 看板/阶段 + 异步导入导出 + 审批联动），`admin-api` 依赖它；`module-crm` 依赖 `module-iam`（`@DataScope`、`UserDirectoryService`）与 `module-workflow`（`WorkflowEngineService`、`WorkflowEvent`）；前端 `views/crm/{customer,contact,opportunity,opportunity/board,followup,job}`；无新前端依赖、无 Spring Cloud/XXL-JOB。
- Stage 12-1 新增 `module-search`、`module-open`、`module-kb`（`admin-api` 依赖）；`module-crm` 增依赖 `module-search`（事件同步搜索 + rebuild contributor）；`module-search`/`module-open` 依赖 `module-iam`，`module-kb` 依赖 `module-iam`+`module-search`；**无新增后端/前端依赖**；`V12` 9 表/20 权限/5 菜单；无 Spring Cloud/XXL-JOB，`@DataScope` 未扩散。

## Stage 12-1 交付记录：搜索 / 开放平台 / 知识库 ✅

### 结论

- 功能：新增 `module-search`、`module-open`、`module-kb` 并由 `admin-api` 装配；`module-crm` 增量接入搜索/Webhook 事件：**统一搜索**（`SearchEngine` 抽象、MySQL FULLTEXT ngram + `LIKE` 短词回退、可选 ES 镜像/故障回退、after-commit 索引同步、`POST /search/rebuild`、按权限码 + CRM 数据范围 + KB 空间/文档 ACL 过滤的 ⌘K 分组全局搜索）；**开放平台**（AppKey/AppSecret 生命周期、AES-256-GCM 加密存储/一次性展示/轮换、HMAC-SHA256+timestamp+nonce 防重放、Redis 固定窗口限流、简化 OAuth2 授权码 + 摘要存 token、Webhook 签名/投递/重试/日志、公开 `/open/docs` + OpenAPI JSON）；**知识库**（空间 PUBLIC/ROLES/PRIVATE、目录/Markdown 文档、草稿/发布只追加版本、回滚、角色/文档可见性、复用统一搜索、`views/kb` 树/查看/编辑/搜索）。
- **验收：PASS（F1–F5 全部通过；最终 FAIL=0）。** 真实环境 API E2E **68/68 PASS**（RID `1PFLM7`，`docs/evidence/stage12a/e2e-summary.json`：setup 9 + F1 6 + F2 7 + F3 15 + F4 14 + F5 17）；Playwright UI smoke **21/21 PASS**（RID `1PL9XE`，14 张 PNG，0 pageerror / 0 5xx，`ui-summary.json`）；报告 [`docs/stage12a-acceptance.md`](./docs/stage12a-acceptance.md) + 设计/安全 [`docs/stage12a-search-open-kb.md`](./docs/stage12a-search-open-kb.md)。
- **验收修复 2 个真实缺陷**：① `GlobalSearch` 的 dialog 在带 `backdrop-filter` 的 header 内被建立 fixed 包含块 → 加 `append-to-body` teleport 到 body（截图确认）；② `KbSpaceService.update` 应用“不含自己的 ROLES 可见性”后又做 `requireVisible` → 404/事务回滚 → 改为更新后直接返回投影（更新前仍校验可见性）。非产品修正见验收报告 §2。
- 门禁：后端 `JAVA_HOME=<jdk-25> mvn -B -ntp spotless:check test` → **118 tests / 0 failures / 0 errors**（113 基线 + `Stage12SearchOpenKbIntegrationTests` 5）；前端 `pnpm test` → **24 files / 94 tests**（21/88 基线 + `GlobalSearch.spec` 2 + `OpenAppView.spec` 2 + `KbView.spec` 2）；`pnpm lint`、`format:check`、`build` 全通过。证据 `docs/evidence/stage12a/gates.json`。

### Flyway V12（真实 MySQL version=12 success=1；V1–V11 未改）

`backend/admin-api/src/main/resources/db/migration/V12__search_open_kb.sql`：
- 新表 9 张（全套 tenant/audit/deleted/version，无物理外键）：`search_document`（`uk_search_doc` + **`FULLTEXT KEY ft_search_content(title,content) WITH PARSER ngram`**；含 CRM owner/dept/resource_created_by 与 KB space/doc ACL 冗余列）、`open_app`（唯一 app_key、secret_cipher/secret_prefix、redirect_uris、scopes、rate_limit_per_minute、status）、`open_oauth_code`（code_hash 唯一、used、expires_at）、`open_oauth_token`（token_hash 唯一、revoked、expires_at）、`open_webhook`、`open_webhook_delivery`（attempts/max_attempts/next_retry_at/last_http_status/last_error/response_body/delivered_at + 重试索引）、`kb_space`、`kb_doc`、`kb_doc_version`（`uk_kb_version_doc(tenant,doc,version_no)`）。
- **权限 20 个（5139–5158）**：`search:global:use`、`search:index:rebuild`；`open:app:list/create/update/delete`、`open:webhook:list/create/update/delete`；`kb:space:list/create/update/delete`、`kb:doc:list/read/edit/publish/rollback/delete`。全部授 SUPER_ADMIN（role_permission 139–158）。V4 既有 `search:global:query` 占位与 `1116 /extend/search` 旧菜单保留未用。
- **新菜单 5 个**：1150 开放平台目录（M，`/open`）、1151 应用管理（C `/open/app`→`open/app/index`，`open:app:list`）、1152 Webhook（C `/open/webhook`→`open/webhook/index`，`open:webhook:list`）、1160 知识库目录（M `/kb`）、1161 知识库（C `/kb/doc`→`kb/index`，`kb:doc:list`）；role_menu 150–154。真实库：`sys_permission` **158**、有效菜单 **154**、role1 权限/菜单 **158/154**。
- H2 `admin-api/src/test/resources/test-schema.sql`：追加 9 表 + 20 权限（ID 201–220，role1 授权 201–220，仅测试）。

### 后端接口与权限（全部 `@PreAuthorize` + tenant；写操作 `@AuditLog`；`@DataScope` 未扩散）

| 资源 | 接口（权限） |
| --- | --- |
| 搜索 `/search` | `GET`（`search:global:use`；keyword/types/limit；分组 `{type,label,total,items[{type,id,title,snippet,url,permissionCode}]}` + engine/tookMs）；`POST /search/rebuild`（`search:index:rebuild`，audit `search:index-rebuild`；清 tenant 索引→CRM+KB contributors） |
| 开放平台应用 `/open/apps` | `GET`、`GET /{id}`（`open:app:list`）；`POST`（`open:app:create`）；`PUT /{id}`、`POST /{id}/enable|disable`、`POST /{id}/rotate-secret`（`open:app:update`）；`DELETE /{id}`（`open:app:delete`）。创建/轮换 **仅一次** 返回 `data.appSecret`；列表/详情仅 `secretPrefix`；DB `secret_cipher` 为 AES-GCM `v1:` |
| 签名 API `/open/api/v1/**` | 独立 `OpenApiSignatureFilter`：`X-App-Key`、`X-Timestamp`（epoch 秒，±300s）、`X-Nonce`（8–128，600s SETNX Redis；失败退内存）、`X-Signature = hex(HMAC-SHA256(AppSecret, appKey\ntimestamp\nnonce\nMETHOD\npath?query\nsha256hex(rawBody)))`；限流 `open:rl:{tenant}:{subject}:{minute}` Redis INCR/EXPIRE，超限 429 + `Retry-After` + `X-RateLimit-*`。样例：`GET /open/api/v1/ping`（app 身份）、`/whoami` |
| OAuth2 `/open/oauth` | `POST /authorize`（需 JWT 登录；appKey/redirectUri/scopes/state → 一次性 `ac_` code，回调白名单 & scope 校验）；`POST /token`（grantType=`authorization_code`, appKey, appSecret, code, redirectUri → `ot_` bearer；code 原子一次性、token 仅存 SHA-256、3600s）；`GET /userinfo`（Bearer；按 AppKey+user 限流；返回 userId/displayName/tenantId/scopes/expiresAt） |
| Webhook `/open/webhooks` | `GET`、`GET /{id}`、`GET /{id}/deliveries`（`open:webhook:list`）；`POST`（create，返回一次性 `whsec_` secret）、`PUT /{id}`、`POST /{id}/enable|disable`、`POST /{id}/deliveries/{did}/retry`（`open:webhook:update`）；`DELETE /{id}`（`open:webhook:delete`） |
| 公开文档 | `GET /open/docs`（HTML 接入指南：签名原文/示例/限流/防重放/OAuth2/Webhook/权限表）、`GET /open/docs/openapi.json`（OpenAPI 3.0.3）；无需登录；HTML 需 `Accept: text/html`（浏览器正常） |
| 知识库空间 `/kb/spaces` | `GET`、`GET /{id}`（`kb:space:list`）；`POST`（`kb:space:create`）；`PUT /{id}`（`kb:space:update`；改可见性/角色后重索引该空间已发布文档）；`DELETE /{id}`（`kb:space:delete`；非空拒绝） |
| 知识库文档 `/kb/docs` | `GET?spaceId=&keyword=&status=`（`kb:doc:list`；返回仅可见节点的扁平树列表）；`GET /{id}`、`GET /{id}/versions`（`kb:doc:read`）；`POST`、`PUT /{id}`（`kb:doc:edit`）；`POST /{id}/publish`（`kb:doc:publish`）；`POST /{id}/rollback/{versionNo}`（`kb:doc:rollback`）；`DELETE /{id}`（`kb:doc:delete`） |
| 知识库选项 `/kb/options` | `GET`（`kb:space:list` / `kb:doc:list` / `kb:doc:edit` 任一）→ 当前租户 active roles |

- **搜索过滤**：`SearchService` 先验 `doc.permissionCode`（CUSTOMER→`crm:customer:list`，OPPORTUNITY→`crm:opportunity:list`，KB_DOC→`kb:doc:read`），再 `SearchVisibility.crmVisible`（ALL；SELF=resource_created_by；DEPT=dept_id；DEPT_AND_CHILDREN/CUSTOM=deptIds，与 `DataScopeCriteria` 一致）或 `kbVisible`（空间 PUBLIC/ROLES/PRIVATE → 文档 INHERIT/RESTRICTED/PRIVATE；PRIVATE 仅创建人/owner；RESTRICTED 创建人/角色交集）；`KbAccess` 与 API/树直读共用同一 helper，搜索与 API 不分叉。**搜索索引不含 DRAFT**。
- **同步**：`SearchDocumentChangedEvent.acl` 事件 → `SearchIndexEventListener` `@TransactionalEventListener(AFTER_COMMIT, fallbackExecution=true)` → `SearchIndexService`（MySQL canonical → 可选 ES best-effort 镜像，失败 WARN；`SearchService` 的 ES 查询失败回退 MySQL）。CRM 写（create/update/delete/transfer/batchDelete；transfer 同步重索引商机）与 KB（publish/rollback/update 下线/delete/space 可见性变更）都会发事件；`SearchIndexContributor` SPI：`crm`、`knowledge-base` 负责 rebuild。
- **ES 降级**：`SEARCH_ES_ENABLED=false`（默认）/空 URL → 永远 MySQL FULLTEXT；若开启且 ES 成败：索引镜像失败不阻断业务写，查询异常回退 MySQL FULLTEXT，响应 `engine=mysql`。无需新服务、无新依赖（JDK HttpClient）。
- **KB**：Markdown 方案；DRAFT→PUBLISHED；publish 追加 `kb_doc_version`（current/published 同增）；更新已发布文档回到 DRAFT 并从索引移除；rollback 复制旧快照追加新版本（不回改历史），可带 remark；草稿仅创建人/有 kb:doc:edit 或 publish 的编辑者；`DRAFT && 非编辑者 → 404`；越权统一 404 不泄露存在性；写权限不足 403；父目录必须同空间可见 DIR、防环、目录有子拒绝删除。
- **Webhook 状态机**：首投同步（JDK HttpClient 超时 5s）→ 失败写 `PENDING attempts=1 lastHttpStatus lastError nextRetryAt`（退避 `retryDelaySeconds*attempts`）→ `@Scheduled` `retryDue()`（`platform.open.webhook-retry-interval-ms` 默认 30000）→ 达到 max_attempts(3) 标 FAILED；2xx 标 SUCCESS + deliveredAt；管理端可手工重试 PENDING/FAILED（SUCCESS 返回 400）；禁用/删除不产生新投递；投递日志字段完整；请求签名 `X-Webhook-Signature: sha256=hex(HMAC(secret, timestamp+"."+rawBody))`，事件=CRM customer/opportunity 写 + KB publish/rollback/deleted。
- **安全**：`OpenCryptoService` AES-256-GCM（`SHA-256(OPEN_MASTER_KEY)`→key；`v1:`+base64(iv12+ct+tag16)）；secret 仅 create/rotate 返回；constant-time compare；OAuth code/token 仅存摘要；nonce/limit Redis 失败退单机内存（生产须 Redis）；`open_app.key` 全局唯一；签名失败不消耗 nonce（先验签后 SETNX）；限流在 nonce 之后（重放优先 401）；文档越权 404。
- **跨模块**：不发跨模块查表；`UserDirectoryService`（roles/displayName/dept 等）、`module-search` SPI、`common.event.BusinessEvent`；无 Spring Cloud / XXL-JOB；`@DataScope` 仍仅 CRM + `/system/users`。

### 前端

- `types/search.ts`、`api/search.ts`；`components/GlobalSearch.vue`（顶栏按钮 + `⌘K`/`Ctrl+K`；弹窗 **append-to-body**；分组显示 `title/snippet`、total/engine/tookMs；点击 `router.push(hit.url)`；空关键词不发请求；空态）；`AppHeader.vue` 接入。
- `types/open.ts`、`api/open.ts`；`views/open/app/index.vue`（ProTable：应用/状态/限流/密钥前缀；创建/编辑 dialog 含回调地址逐行、scopes、限流；启用/禁用、轮换密钥、删除；创建/轮换后一次性 secret 弹窗 + 复制；`v-auth` open:app:*）；`views/open/webhook/index.vue`（ProTable；创建/编辑含事件多选/自建、一次性 `whsec_` 展示、启停/删除、投递日志 dialog 含尝试/HTTP/错误/重试）。
- `types/kb.ts`、`api/kb.ts`；`utils/kbTree.ts`（有序树，孤儿为根）；`utils/markdown.ts`（安全 Markdown 渲染：先 escape，仅生成白名单标签；无第三方依赖）；`views/kb/index.vue`（空间下拉 + 树标签、全文搜索（`/search?types=KB_DOC`）、文档 Markdown 查看、编辑 dialog（目录/Markdown/可见性/角色/父目录/排序）、发布、版本历史 dialog+展开+回滚、删除、新建空间；支持 `?docId=`）。无新前端依赖。

### 测试与验收证据

- 后端新增 5（总 **118**）：`Stage12SearchOpenKbIntegrationTests` —— 搜索同步/权限过滤/rebuild/audit；AppSecret 加密+一次性+禁用/轮换+HMAC+重放+时间戳+权限；限流契约+OAuth2 授权码/单次兑换/哈希存储/userinfo；Webhook 签名/500→PENDING→人工重试到 SUCCESS/日志/禁用无投递；KB ROLES/RESTRICTED/draft 越权、版本 v1→v2→回滚 v3、空间可见性变更重索引、contributor rebuild。
- 前端新增 3 文件 / 6 tests（总 **24 files / 94 tests**）：`GlobalSearch.spec.ts` 2；`views/open/__tests__/OpenAppView.spec.ts` 2；`views/kb/__tests__/KbView.spec.ts` 2；`pnpm lint/format:check/build` 通过。
- 真实 API E2E **68/68**（RID `1PFLM7`；evidence meta 含 keyword/appId/appKey/webhookId/docId，**不含 secret**；E2E 使用真实 MySQL FULLTEXT MATCH、真实 Redis 限流键值=4、真实本地 HTTP receiver 验签/重试）：`docs/evidence/stage12a/e2e-summary.json|md`。UI smoke **21/21**（RID `1PL9XE`，14 张 PNG，0 pageerror/5xx）：`ui-summary.json|md` + `ui-01-global-search-results.png` … `ui-14-kb-after-rollback.png`。
- 失败重跑：API `1PEWEW` → `1PF3T6` → `1PENRH` → **`1PFLM7`**；UI 最终 `1PL9XE`。最终证据目录只保留 PASS 轮内容（覆盖）。
- 验收修复真实缺陷 2 个：见上“结论”；验收脚本修正（非产品）见验收报告 §2。

### 本地验收残留（仅数据；未手改 schema）

- 权限 158（role1 158）、有效菜单 154（role1 154）、V12 Flyway 12 success=1；`search_document` 有效 CUSTOMER 180 / OPPORTUNITY 20 / KB_DOC 7；`open_app` 有效 3（最终 2 + 最终 UI 1；6 行失败轮/UI 重复已软删）；`open_oauth_code` 2、`open_oauth_token` 2；`open_webhook` 有效 1（最终禁用）+ 1 失败轮软删；`open_webhook_delivery` 2 行 SUCCESS/attempts=3（最终+旧轮）；`kb_space` 有效 4（PUBLIC 1/ROLES 3）、`kb_doc` 有效 9（PUBLISHED 7/DRAFT 2）、`kb_doc_version` 17；`sys_audit_log` search 4 / open 26 / kb 36；用户 `s12e%` 16、角色 `S12E%` 16、S12 客户 16。残留含失败重跑轮 `1PEWEW/1PF3T6/1PENRH`（用户/角色/部分 KB 空间/客户等）；最终 RID `1PFLM7` 为核心证据。
- UI 验收创建的 `S12E1PFLM7 UI新建应用` 的一次性 AppSecret 在截图后已 rotate-secret 轮换（`ui-04` 截图中的旧值不可用；截图展示密钥为一次性演示值，报告/JSON 未保存任何 secret）；证据仅包含 AppKey/appId 等非秘密。
- 验收结束：8080/5173 已停；Redis `open:*`/`auth:*` 测试键清理；`OPEN_MASTER_KEY`、`OPEN_WEBHOOK_RETRY_INTERVAL_MS` 仅启动命令注入，`.env` 未改；验收脚本 `/tmp/s12a-e2e-acceptance.cjs`、`/tmp/s12a-ui-smoke.cjs` 未提交。

### 关键文件（Stage 12-1）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V12__search_open_kb.sql`；测试 schema `backend/admin-api/src/test/resources/test-schema.sql`。
- 后端：`module-search/.../search/{service/SearchEngine,MysqlFullTextSearchEngine,ElasticsearchSearchEngine,SearchService,SearchIndexService,SearchIndexEventListener,SearchIndexContributor,SearchVisibility,controller/SearchController,collections}`；`module-open/.../open/{service/OpenAppService,OpenCryptoService,OpenAuthLookup,OpenRateLimiter,OpenReplayStore,OpenOAuthService,OpenWebhookService,WebhookDispatchService,OpenWebhookEventListener,filter/OpenApiSignatureFilter,controllers,entity,mapper}`；`module-kb/.../kb/{service/KbSpaceService,KbDocService,KbAccess,KbSearchSync,KbSearchIndexContributor,controller,entity,mapper}`；`module-crm/.../CrmSearchSync,CrmSearchIndexContributor` + `CrmCustomerService/CrmOpportunityService` 写路径；`common/.../event/BusinessEvent.java`；`SecurityConfig` 公开路径；`ErrorCode +429`；`application.yml` `platform.search.*`/`platform.open.*`。
- 前端：`components/GlobalSearch.vue`、`components/__tests__/GlobalSearch.spec.ts`、`AppHeader.vue`；`views/open/{app,webhook}/index.vue`、`views/open/__tests__/OpenAppView.spec.ts`；`views/kb/index.vue`、`views/kb/__tests__/KbView.spec.ts`、`utils/kbTree.ts`、`utils/markdown.ts`；`types/{search,open,kb}.ts`、`api/{search,open,kb}.ts`。
- 证据：`docs/evidence/stage12a/`（`e2e-summary.json|md` 68 checks、`ui-summary.json|md` 21 checks、`ui-01…14*.png`、`gates.json`）；文档 `docs/stage12a-acceptance.md`、`docs/stage12a-search-open-kb.md`。

## Stage 12-2 交付记录：计费（module-billing）✅

### 结论

- 功能：新增独立 **`module-billing`**（`admin-api` 装配，独立 Maven 模块，预留拆微服务边界；无新第三方依赖）——
  **套餐** CRUD（配额项/包含配额/超额单价/周期 MONTH·YEAR/币种/超配额策略 REJECT·OVERAGE/`plan_version`，改价版本 +1、订阅保留旧快照）；
  **订阅** 状态机 PENDING→ACTIVE→CANCELLED/EXPIRED（开通/激活/续费/变更套餐/取消/到期 tick；租户唯一 `active_flag`）；
  **用量** API/EVENT 上报（dedupeKey 幂等、按周期汇总、REJECT 拒绝 / OVERAGE 计费、配额 `@Version` 乐观锁）；
  **账单**（配套餐基础费 + Σ超额×单价；金额 DECIMAL(18,4)/BigDecimal HALF_UP 4 位；账期唯一；周期任务复用 `JobScheduler`）；
  **发票** APPLIED→ISSUED/REJECTED/CANCELLED（Mock PDF 入 FileStorage + `FileUrlSigner` 短时效签名 URL 下载）；
  **支付**（idempotencyKey 唯一创建；公开回调 HMAC-SHA256 + timestamp ±300s + nonce Redis 防重放 + `paymentNo:callbackId` 唯一幂等 +
  原始回调日志/duplicate_count → 回写账单/订阅 + `billing_event` 流水 + `@AuditLog`；全额退款）；
  **资金流水/事件** `billing_event` 只追加、bizKey 唯一；跨租户 404；**@DataScope 未扩散**。
- **验收：PASS（E1–E6 全部通过）；FAIL 最小修复清单：无。** 真实 API E2E **58/58**（RID `1R8EMU`，`docs/evidence/stage12b/e2e-summary.json|md`：
  setup 6 + E1 10 + E2 9 + E3 19 + E4 6 + E5 5 + E6 3）；Playwright UI smoke **22/22**（RID `1R8NDL`，16 PNG，0 pageerror / 0 5xx，
  `ui-summary.json|md`）；`gates.json`。真实缺陷 2 个修复：① V13 与 V4 占位权限 `billing:bill:list`(5114)/旧菜单 1121 冲突 →
  V13 改为复用/改名 5114 与 1121（20 个新权限 + 10 个新菜单），失败迁移现场清理后 V13 一次成功；② `BillingBillService.validatePeriod`
  对齐校验不严（start+1day 被放行）→ 精确 `startAt.plusMonths(months).equals(periodStart)` + 毫秒截断；另将用量数量 >4 位小数的
  IllegalArgumentException 包装为 PARAM_ERROR（加固）。详见 [docs/stage12b-acceptance.md](./docs/stage12b-acceptance.md)。
- 门禁（最终代码重跑）：后端 `mvn -B -ntp spotless:check test` → **124 tests / 0 failures / 0 errors / 0 skipped**（基线 118 +
  `Stage12BillingIntegrationTests` 5 + `Stage12BillingSchedulerTests` 1）；前端 `pnpm test` → **28 files / 109 tests**（基线 24/94 +
  `BillingPlanView.spec` 4 + `BillingSubscriptionView.spec` 4 + `BillingBillView.spec` 4 + `BillingPaymentView.spec` 3 = +4 files/+15 tests）；
  `pnpm lint`、`pnpm format:check`、`pnpm build` 全 exit 0（同时修复 README.md 末尾空行格式）。

### Flyway V13（真实 MySQL version=13 success=1；V1–V12 未改）

`backend/admin-api/src/main/resources/db/migration/V13__billing.sql`：**11 张表** `billing_plan`、`billing_plan_quota`、
`billing_subscription`、`billing_subscription_quota`、`billing_usage`、`billing_bill`、`billing_bill_item`、`billing_invoice`、
`billing_payment`、`billing_payment_callback_log`、`billing_event`；全部 tenant/审计/逻辑删/乐观锁、金额 DECIMAL(18,4)、时间 DATETIME(3)、
无物理外键、单表索引 ≤4。唯一索引：`billing_plan(tenant,plan_code)`、`billing_subscription(tenant,subscription_no)`、
**`billing_subscription(tenant,active_flag)`（租户有效订阅唯一）**、**`billing_usage(tenant,dedupe_key)`**、
`billing_bill(tenant,bill_no)`、**`billing_bill(tenant,subscription_id,period_start,period_end)`（账期唯一）**、
`billing_invoice(tenant,invoice_no)`、`billing_payment(tenant,payment_no)`、**`billing_payment(tenant,idempotency_key)`**、
`billing_payment(tenant,channel,provider_txn_id)`、**`billing_payment_callback_log(idempotency_key)`（paymentNo:callbackId）**、
**`billing_event(tenant,biz_key)`**。
- **权限**：`billing:*` **21** 个（`billing:bill:list` 复用 V4 的 5114；新增 20 个 5159–5167、5169–5179），全部授 SUPER_ADMIN role1
  （role_permission 159–179，168 空；5114 由既有 114 授权）。真实 `sys_permission` **178**（role1 178）。
- **菜单**：复用/改名 1121 →「账单与发票」（parent 1162、`/billing/bill`）；新增 10 行：1162 计费中心 M、1163 套餐管理 C、1164 订阅管理 C、
  1166 支付与流水 C、按钮 1167 生成账单/1168 开具发票/1169 创建支付单/1170 订阅操作/1171 用量上报/1172 支付退款；
  role1 role_menu 155–165（158 空；1121 由既有 121）。真实有效菜单 **164**（role1 164）。
- `backend/admin-api/src/test/resources/test-schema.sql`：追加 11 张 billing 表 + 21 个 `billing:*` 权限（ID 300–320，role1 授权）。
- 配置 `platform.billing.*`（`application.yml`）：`callback-secret`（`BILLING_CALLBACK_SECRET`，默认仅本地）、`timestamp-tolerance-seconds` 300、
  `nonce-ttl-seconds` 600、`invoice-url-seconds`/`bill-url-seconds` 300、`bill-due-days` 7、`invoice-bucket`/`bill-bucket` 空=复用文件桶；
  `SecurityConfig` 放行 `/billing/public/**`（公开回调/签名下载）；`module-billing` 依赖 common/module-message/module-file。

### 关键文件（Stage 12-2）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V13__billing.sql`；H2 `backend/admin-api/src/test/resources/test-schema.sql`。
- 后端：`backend/module-billing/.../billing/{config/BillingProperties,BillingModuleConfig, entity/*（BaseBillingEntity+11）, mapper/*,
  dto/BillingDtos, service/{BillingPlanService,BillingSubscriptionService,BillingUsageService,BillingBillService,BillingInvoiceService,
  BillingPaymentService,BillingCallbackService,BillingEventService,BillingJobService}, job/{BillingSubscriptionJobHandler,BillingBillJobHandler},
  controller/{BillingPlanController,BillingSubscriptionController,BillingUsageController,BillingBillController,BillingInvoiceController,
  BillingPaymentController,BillingEventController,BillingJobController,BillingPublicController}, support/{BillingMoney,BillingCrypto,
  BillingReplayStore,BillingPdfSupport}}`；改 `backend/pom.xml`、`backend/admin-api/pom.xml`、`application.yml`、`SecurityConfig`。
- 前端：`frontend/src/api/billing.ts`、`types/billing.ts`、`utils/money.ts`、`views/billing/{plan,subscription,bill,payment}/index.vue`、
  `views/billing/__tests__/Billing{Plan,Subscription,Bill,Payment}View.spec.ts`；无新依赖。
- 证据：`docs/evidence/stage12b/{e2e-summary.json,md, ui-summary.json,md, ui-01…16*.png, gates.json}`；文档
  [docs/stage12b-acceptance.md](./docs/stage12b-acceptance.md)、[docs/stage12b-billing.md](./docs/stage12b-billing.md)、
  [docs/permission-matrix.md](./docs/permission-matrix.md) §15。
- 验收残留（数据）：真实 MySQL 权限 178（billing 21）/有效菜单 164（role1 均同）；billing_plan 8（6 E2E + 1 UI + tenant2 fixture 99101）、
  quota 7、subscription 7、usage 7、bill 5、bill_item 6、invoice 4、payment 2（tenant1 REFUNDED + tenant2 fixture）、callback_log 5、event 46、
  audit 60、notification 6、`sys_job` billing 2（status=0 disabled，验收后停）。tenant2 fixture 3 行（99101/99102/99103，跨租户 404 验证）。
  Redis `billing:cb:nonce:*` 已清；8080/5173 已停；验收脚本 `/tmp/s12b-*.cjs` 未提交；证据不含回调密钥。详见 acceptance §5。

## 下一步：全部阶段完成（Stage 0–14 ✅）

`docs/STAGES.md` 的 Stage 0–14 全部完成并 PASS；tag：`stage-13-done`、`stage-14-done`（历史 tag 保留）。**无待办阶段，等用户下一条指令**。若继续：
1. Stage 14 残留项（见上「已知残留」）：CRM 手机号加密/历史 mobile 回填、上传魔数嗅探、回调日志加密、`FieldCipher` 密钥轮换、导出动作审计、全局 API 限流、L1 跨实例失效广播、大租户归档对象存储化。
2. 远端确认：GitHub Actions 首推真实 run、Trivy 镜像扫描、Dependabot 生效、Grafana 真实渲染、K8s 可选模板 apply、OTel SDK/Collector（如需要）。
3. 新约束不变：V1–V14 冻结（新 DDL 仅 V15+）；不引 Spring Cloud / XXL-JOB；`@DataScope` 不扩散；生产必须 `BILLING_CALLBACK_SECRET`、`FIELD_ENCRYPTION_KEY`（新增），计费上线需 `POST /billing/jobs/ensure`。

## Stage 11 交付记录

### 结论

- 功能：`module-report` 完整报表与数据看板 —— 数据集（只读 SELECT 安全护栏、`:name` 命名参数绑定、参数/字段定义、1–60s statement timeout、1–5000 行上限、可配置结果缓存）；按角色行/列权限（`report_access_rule`：ALL/SELF/DEPT 子树/CUSTOM，隐藏列并集，无规则默认放开、有规则未命中 403）；可选只读报表数据源（`REPORT_DB_*` → 独立 Hikari `report-readonly-pool`，MySQL `SET SESSION TRANSACTION READ ONLY`，未配置回退 primary，结果/日志 `dataSource=report|primary`）；看板/组件（METRIC/LINE/BAR/PIE/TABLE，12 列栅格、拖拽设计器、属性面板、预览/保存/发布/分享 token/角色可见性/Redis 结果缓存/自动刷新）；定时订阅（每条订阅一条 `sys_job` + `report.subscription` JobHandler，真实 JobScheduler 触发 → 快照 → Stage 7 通知中心 SITE/EMAIL），手动运行与运行记录快照；Excel（SXSSF 流式）/PDF（Java2D 表格图像 → PDF 1.4 DCTDecode 图像页）；`/report/options`。

- **验收：PASS（F1–F8 全部通过）；FAIL 最小修复清单：无。** 真实环境 API E2E **131/131**（RID `1O0U3F`，`docs/evidence/stage11/e2e-summary.json`）；Playwright UI smoke **28/28**（RID `1O5WIX`，13 张 PNG，0 pageerror / 0 5xx，`ui-summary.json`）；报告 [`docs/stage11-acceptance.md`](./docs/stage11-acceptance.md) + 设计 [`docs/stage11-report.md`](./docs/stage11-report.md)。

- 门禁：后端 `mvn -B -ntp spotless:check test` → **113 tests / 0 failures / 0 errors**（基线 102 + `Stage11ReportIntegrationTests` 8 + `Stage11ReportSchedulerTests` 1 + `ReportDataSourceProviderTest` 2）；前端 `pnpm test` → **21 files / 88 tests**（基线 18/79 + `DatasetView.spec` 3 + `DashboardDesign.spec` 3 + `reportChart.spec` 3）；`pnpm lint`、`format:check`、`build` 全通过。

### Flyway V11（真实 MySQL version=11 success=1；V1–V10 未改）

`backend/admin-api/src/main/resources/db/migration/V11__report_dashboard.sql`：
- 新表 6 张：`report_dataset`（名称/说明/SQL 模板/params_json/fields_json/timeout_seconds/max_rows/cache_seconds）、`report_access_rule`（dataset×role 唯一、rule_type ALL/SELF/DEPT/CUSTOM、row_column、filter_expr、hidden_columns）、`report_dashboard`（grid_cols、status DRAFT/PUBLISHED、visible_roles_json、share_enabled/share_token 唯一、refresh_seconds、cache_seconds、published_at）、`report_widget`（dashboard_id、widget_type、dataset_id、params_json、field_map_json、options_json、pos_x/pos_y/width/height、sort_no）、`report_subscription`（target_type/id、cron_expression、recipients_json、channels、params_json、enabled、job_id、last_*）、`report_snapshot`（trigger_type、status、title、summary、snapshot_json LONGTEXT、recipient_count/notified_count/error_message）；均带 tenant/审计/逻辑删/乐观锁；每表单表索引 ≤2；无物理外键。
- **权限**：V4 的 14 个 `report:*` 占位码统一重命名为 **`rpt:*`**（`UPDATE sys_permission` + `UPDATE sys_menu`；权限 ID/role1 授权不变，`report:*` 归零）；新增 6 个权限（5133–5138）：`rpt:dataset:rule`、`rpt:dashboard:view`、`rpt:dashboard:publish`、`rpt:subscription:run`、`rpt:export:excel`、`rpt:export:pdf`；role1 role_permission 133–138。
- **菜单**：新增 9 个（1141–1149，role1 role_menu 141–149）：1141 看板设计器 C hidden `/report/dashboard/design` → `report/dashboard/design`（`rpt:dashboard:list`，父 1100）、1142 看板浏览 C hidden `/report/dashboard/view` → `report/dashboard/view`（`rpt:dashboard:view`，父 1100）、1143 发布 F（1106，`rpt:dashboard:publish`）、1144/1145 导出 Excel/PDF F（1106）、1146 行列权限 F（1101，`rpt:dataset:rule`）、1147 立即运行 F（1111，`rpt:subscription:run`）、1148/1149 数据集导出 Excel/PDF F（1101）。**真实库：权限 132→138（`rpt` 20）、有效菜单 140→149、role1 138/149；`sys_menu` 表内 158 行（9 个历史软删）。**
- H2 `admin-api/src/test/resources/test-schema.sql`：追加 6 张 report 表（含顶部 DROP 以便多上下文重初始化）+ 20 个 `rpt:*` 权限（ID 101–120，role1 授权 101–120，仅测试）。

### 后端（`module-report`；全部 `@PreAuthorize` + tenant，写操作 `@AuditLog(module="report")`）

| 资源 | 接口（权限） |
| --- | --- |
| 数据集 `/report/datasets` | `GET`（list，`rpt:dataset:list`）、`GET /{id}`（详情含参数/字段/rules）、`POST`/`PUT /{id}`/`DELETE /{id}`（create/update/delete）、`POST /{id}/test-run`（`rpt:dataset:execute`）、`GET/PUT /{id}/rules`（`rpt:dataset:rule`） |
| 看板 `/report/dashboards` | `GET`、`GET /{id}`（list）、`GET /available`（list 或 view）、`POST`/`PUT /{id}`/`DELETE /{id}`（create/update/delete）、`PUT /{id}/widgets`（update）、`POST /{id}/publish|unpublish`（publish）、`POST /{id}/share`（share）、`POST /{id}/preview` 与 `POST /report/dashboards/preview`（update/create）、`POST /{id}/view`（view 或 list）；`GET /report/share/{token}`（view 或 list） |
| 订阅 `/report/subscriptions` | `GET`、`GET /{id}`、`GET /{id}/runs`（list）、`POST`/`PUT /{id}`/`DELETE /{id}`（create/update/delete）、`POST /{id}/run`（run） |
| 导出 `/report/export` | `POST /excel`（`rpt:export:excel`）、`POST /pdf`（`rpt:export:pdf`） |
| 选项 `/report/options` | `GET`（hasAnyAuthority rpt:dataset:list / rpt:dashboard:list / rpt:subscription:list）→ roles/users/datasets/dashboards + dataSource{active,configured,url,username} |

- **SQL 护栏（`ReportSqlValidator`）**：仅单条平铺 SELECT（1 个 SELECT）；拒绝 `;`、注释、`${}`、`@` 变量、DDL/DML/UNION/WITH/FOR/危险函数（SLEEP/BENCHMARK/LOAD_FILE/GET_LOCK…）；JSqlParser 5.2 AST：PlainSelect only、FROM/JOIN 仅物理表、JOIN 只允许 INNER/LEFT、禁止跨库；表必须通过 `allowed-table-prefixes`（默认 `crm_,sys_`）+ `denied-tables`（sys_user/sys_role_permission/sys_job/sys_notification*/sys_audit_log/sys_tenant…）+ `DatabaseMetaData` 检查存在 `tenant_id`；执行前为每张表注入 `<alias>.tenant_id = :tenantId`（JOIN 注入 ON，租户条件不可被 `OR 1=1` 绕过）；参数只能 `:name` 命名绑定（保留 tenantId/currentUserId/userDeptIds 不可声明），保存时校验未声明参数；`JdbcTemplate.setQueryTimeout` 1–60s + `setMaxRows(maxRows+1)` 截断（1–5000）；列名统一小写；Long/BigInteger 数字归一；超时/坏 SQL 转 400。
- **行列权限（`ReportAccessResolver`）**：`ALL`=不限制行但仍并集隐藏列；`SELF`=`<row_column>=:currentUserId`；`DEPT`=`<row_column> IN (:userDeptIds)`（本人+启用子部门子树）；`CUSTOM`=布尔表达式（仅 currentUserId/userDeptIds/tenantId + 已声明参数，保存时同一 token 校验 + parseCondExpression）；无规则允许、有规则未命中 403；多角色 OR；隐藏列并集；`row_column` 允许 `col|alias.col`、hidden 仅简单标识符；整体替换（物理删旧+新增，唯一 conflict 避免）；**`@DataScope` 未使用**。
- **只读数据源**：`application.yml` 读 `REPORT_DB_URL/HOST/PORT/NAME/USER/PASSWORD/DRIVER/POOL_SIZE`；`ReportDataSourceProvider` 配置即建独立 Hikari `report-readonly-pool`（setReadOnly + MySQL `SET SESSION TRANSACTION READ ONLY`，failure lazy），未配置回退 primary；`dataSource` 出现在每个结果与 `report-query ... datasource=report` 日志；启动日志 `Report datasource: report (separate read-only pool, url=…, user=a***)`；`/report/options` 暴露 info；`ReportCache`（Redis 生产 / memory 测试），key 含 tenant/user/roles/params/dataset updatedAt，TTL = dataset/看板 cacheSeconds（≤3600，`REPORT_CACHE_ENABLED=false` 可关），Redis 失败退化为 miss。
- **看板**：`ReportDashboardService` 栅格列 1–24 默认 12；widget 校验 type/dataset 归属/x+y+w/h 边界/≤60 组件；`visible_roles_json` 空=全部有浏览权限的人，非空=当前角色交集（`available` 只返 PUBLISHED + 可见，`viewForViewer` 强制 PUBLISHED+可见，`previewForDesigner` 可草稿，`share token` 跳过可见但要求已发布+分享开启）；share 关/下线后 404、重生成换 token；`ReportDashboardService.viewByShareToken`；ad-hoc 预览 & 保存预览；`ReportWidgetResult` 端渲染。预览/导出按 **当前用户** 行列权限执行。
- **订阅/快照（`ReportSubscriptionService` / `ExecutionService` / `ReportSubscriptionJobHandler`）**：recipients `USER/ROLE/EMAIL` 校验并解析（角色→启用用户；EMAIL 优先匹配启用用户走通知中心，未匹配走 Mock 邮件日志；去重；≤50）；channels SITE/EMAIL；cron Spring 6 段校验；每条订阅建/改/删 `sys_job`（invoke_target `report.subscription`，job_group `REPORT_SUBSCRIPTION`，并发禁止，状态同步，cron 同步）；调度以 `tenant + job_id` 找订阅 → 切到订阅创建者 CurrentUser 执行（行列权限按创建者）→ 裁剪快照（每结果 ≤200 行）→ `NotificationService.send`（SYSTEM，SITE/EMAIL，link `/report/dashboard/view?id=` 或 `/report/dataset?id=`）→ `report_snapshot`（SCHEDULE/MANUAL，SUCCESS/FAILED，recipient/notified，error）→ 回写订阅 last_*；失败写 FAILED 快照并抛错（JobService 记 success=0）；手动 `/run` 同服务（MANUAL，不走 sys_job_log）；运行记录分页。
- **导出**：`ReportExportService` + `ReportPdfSupport`；SXSSF（window 100）Excel：数据集 `data`+`meta`；看板每组件一个 sheet（safe 31 字符 / 重名后缀）+ `meta`；PDF 1.4（Java2D A4 1240×1754 图像 → JPEG → DCTDecode XObject，xref/trailer 手写完整，长表分页重复表头，`pdf-max-rows` 300 行提示，看板组件明细表），无 PDF 第三方依赖；目标/权限/参数/行列/租户同查询路径；响应 `Content-Disposition` × `Cache-Control: no-store`；写操作审计。
- **IAM 增量**：`UserDirectoryService` 新增 `findRoleIds`、`findActiveUserIdsByRoleId`、`findActiveUserIdsByEmail`、`listActiveRoles`（`RoleBrief`）；**message 增量**：`SysJobEntity.nextRunAt @TableField(updateStrategy=FieldStrategy.ALWAYS)`（禁用清空 next_run_at）。

### 前端

- 新增 `types/report.ts`、`api/report.ts`、`utils/reportChart.ts`（buildChartOption/metricValue/formatCell）；`views/report/components/{ReportChart.vue,ReportWidgetResult.vue}`（ECharts 6.1.0 按需：Line/Bar/Pie + Grid/Legend/Tooltip + CanvasRenderer；单实例 init/setOption/resize/dispose，ResizeObserver + window resize）。
- `views/report/dataset/index.vue`（ProTable + SQL/参数/字段编辑 dialog + 测试运行（参数表单/默认值/结果 dataSource、cached、truncate、duration、列/行）+ 行列权限 dialog（角色/类型/rowColumn/filterExpr/hidden 逗号串）+ 导出 Excel/PDF/删除）。
- `views/report/dashboard/index.vue`（available 卡片 + 管理 ProTable + 预览弹窗按栅格渲染 + 发布/下线/分享弹窗/删除）；`dashboard/design.vue`（左组件库 HTML5 drag → 画布、画布内 drag 移动、右下角 handle 鼠标 resize、属性面板：标题/类型/数据集/字段映射/x y w h/参数 JSON/图例·平滑、顶部看板元数据/可见角色/保存/预览/发布/分享）；`dashboard/view.vue`（`?id=` → `/view`、`?share=` → `/share/{token}`，自动刷新、刷新、导出 Excel/PDF、空态/错误态）；`views/report/subscription/index.vue`（ProTable + 新建/编辑 dialog：目标类型/目标/Cron 预设/接收人动态行 USER·ROLE·EMAIL/通道/数据集参数 JSON/启用 + 立即运行 + 运行记录 dialog）。
- Router 修复：守卫在刷新恢复 / dynamicRoutesReady 分支 `return { path: to.path, query: to.query, hash: to.hash, replace: true }`（原 `path: to.fullPath` 丢 query，分享 `?share=` 与 viewer `?id=` 整页刷新会失效）；动态隐藏菜单 1141/1142 已能解析 `report/dashboard/{design,view}.vue`。

### 测试与验收证据

- 后端新增 11（总 **113**）：`Stage11ReportIntegrationTests` 8（参数化执行/注入/行列权限/超时与行上限/看板设计预览发布可见性分享缓存/订阅通知快照/Excel·PDF 导出/权限与租户）；`Stage11ReportSchedulerTests` 1（真实 JobScheduler 500ms 轮询 + `*/2` cron 触发订阅 → 快照/通知/job_log/禁用清 next_run_at）；`ReportDataSourceProviderTest` 2（REPORT_DB 配置走独立 source、未配置回退 primary）。
- 前端新增 9（总 **21 files / 88 tests**）：`DatasetView.spec` 3（参数化测试运行 dataSource、行列权限保存、SQL 编辑器建数据集）、`DashboardDesign.spec` 3（新建保存 5 类字段/宽度持久化、已有看板更新、ad-hoc 预览）、`reportChart.spec` 3（LINE 聚合、BAR/PIE 映射、metric 兜底）。
- 真实 API E2E **131/131**（RID `1O0U3F`，checks 分布 setup 9 / F1 16 / F2 19 / F3 15 / F4 28 / F5 21 / F6 13 / F7 5 / F8 5）：含 `scripts` 真实 env（8080 + V11 + REPORT_DB_*），等待真实 JobScheduler `*/5`（30s 内）触发；导出的 xlsx 用 Python openpyxl 重读、PDF 检查头/尾/MediaBox/DCTDecode；F8 真实 1s 超时 elapsed 1037ms 第 1s 取消返回 400。
- UI smoke **28/28**（RID `1O5WIX`，13 PNG：`ui-01-dataset-list`…`ui-13-subscription-runs-dialog`；`ui-viewer-export-1O5WIX.xlsx`）：真实 Playwright Chromium + Vite 5173 + Redis 验证码；拖拽 palette→canvas 成功；属性面板 dataset/field/params/w 3→4；预览弹窗 3 个 ECharts canvas；保存→发布→分享→整页刷新 viewer（ECharts 3 canvas、metric=15）→真实下载；订阅对话框创建→立即运行→运行记录 MANUAL SUCCESS；0 pageerror / 0 5xx。
- 验收修复真实缺陷 4 个：① `sys_job.next_run_at` 禁用时 updateById 忽略 null → 加 FieldStrategy.ALWAYS（Stage 7 既有缺陷，F5 暴露）；② report 可空字段（dataset description/params/fields、dashboard description/visibleRoles/publishedAt、subscription paramsJson）清空不落库 → ALWAYS + 订阅状态回写读全行；③ CUSTOM `:userDeptIds` 未绑定部门 → resolver 按表达式检测；④ 路由守卫丢 query → `{path, query, hash}`（见 §5 报告）。
- 失败重跑 RID：API `1NZX4F`（脚本 LIKE 缺 %）→ `1O0H0P`（xlsx 体积阈值）→ **`1O0U3F`**；UI `1O2WIE` → `1O3E25`（query 丢失，真实缺陷）→ **`1O5WIX`**。

### 本地验收残留（仅 data / 未手改 schema；8080/5173 已停，Redis 已清）

- Flyway version=11 success=1；权限 **138**（rpt 20）、有效菜单 **149**、role1 138/149；`sys_menu` 158 行（9 软删）；`report:*` 0。
- 残留：`report_dataset` 27、`report_access_rule` 2、`report_dashboard` 4、`report_widget` 20、`report_subscription` 5、`report_snapshot` 7、审计 module=report 154、`sys_job` job_group=REPORT_SUBSCRIPTION 5、`sys_notification` 报表订阅 9；用户 `s11_%` 24、角色 `S11_%` 21、部门 `S11%` 9、`sys_user_role` 21；`crm_customer` 151→172。`report_access_rule` 2 条为两轮 UI 验收对同一数据集的规则保存结果（1 条 ADMIN ALL hidden remark + 1 条其它角色 ALL）。
- 未手工改库（仅 Flyway V11 + API/UI 数据；tenant-2 夹具 SQL 行已删除）；`.env` 未改；仅启动命令注入 `REPORT_DB_HOST/PORT/NAME/USER/PASSWORD` + `JOB_POLL_INTERVAL_MS=1000`；验收脚本 `/tmp/s11-e2e-acceptance.cjs`、`/tmp/s11-ui-smoke.cjs` 未提交。本机 app 账号无 CREATE USER 权限，未建独立只读 DB 用户：report 池使用现有 app 账号 + `SET SESSION TRANSACTION READ ONLY` + SELECT-only 校验；生产应换仅 SELECT 的专用 `REPORT_DB_USER`（代码已支持）。
- 证据目录只保留最终 RID 产物；失败轮次截图/旧导出件已删。

### 关键文件（Stage 11）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V11__report_dashboard.sql`；测试 schema `admin-api/src/test/resources/test-schema.sql`。
- 后端：`module-report/.../report/{config,dto,entity,mapper,sql,service,job,controller}`：`ReportSqlValidator`、`ReportTablePolicy`、`ReportQueryExecutor`、`ReportAccessResolver`、`ReportParamSupport`、`ReportDataSourceProvider`、`ReportDatasetService`、`ReportDashboardService`、`ReportSubscriptionService`、`ReportSubscriptionExecutionService`、`ReportExportService`、`ReportPdfSupport`、`ReportOptionsService`、`ReportCache`/`RedisReportCache`/`MemoryReportCache`、`ReportSubscriptionJobHandler`、`ReportDtos`、6 controller；IAM `UserDirectoryService`；`SysJobEntity`。
- 前端：`types/report.ts`、`api/report.ts`、`utils/reportChart.ts`、`views/report/components/{ReportChart,ReportWidgetResult}.vue`、`views/report/{dataset,dashboard,subscription}/index.vue`、`views/report/dashboard/{design,view}.vue`、`views/report/__tests__/{DatasetView,DashboardDesign,reportChart}.spec.ts`、`router/index.ts`。
- 证据：`docs/evidence/stage11/`（`e2e-summary.json/md` 131 checks、`ui-summary.json/md` 28 checks、`ui-01…13*.png`、`s11-dataset-export-1O0U3F.xlsx/pdf`、`s11-dashboard-export-1O0U3F.xlsx/pdf`、`ui-viewer-export-1O5WIX.xlsx`）。

## Stage 10 交付记录

### 结论

- 功能：`module-crm` 完整 CRM 业务模块 —— 客户/联系人/商机/跟进 CRUD（`@DataScope` + `@AuditLog`）；客户分配/转移（历史 + 商机负责人/部门同步）与批量；跟进时间线（倒序分页 + 客户 `last_contact_at`/商机 `next_follow_at` 副作用）；商机 6 阶段看板（count/amountSum/items）+ 阶段流转（终态保护、status/winRate 同步、阶段日志）；高级筛选/排序/分页；异步导入导出（模板、逐行校验、进度、错误明细、xlsx 下载）；与审批流/表单引擎联动（formKey+businessKey、`$form.*` 条件、FORM_FIELD、APPROVED/REJECTED/CANCELED 回写）；前端客户/联系人/商机/跟进/看板/任务中心页面并复用 ProTable/SearchForm/DictSelect/DictTag/ConfirmDelete/v-auth。
- **验收：PASS（F 1–7 全部通过）；FAIL 最小修复清单：无。** 真实环境 API E2E **75/75**（RID `1LTH7O`，`docs/evidence/stage10/e2e-summary.json`）；Playwright UI smoke **27/27**（RID `1LXANX`，18 张截图，0 pageerror / 0 5xx）；报告 [`docs/stage10-acceptance.md`](./docs/stage10-acceptance.md) + 设计/schema/接口 [`docs/stage10-crm.md`](./docs/stage10-crm.md)。
- 门禁：后端 `mvn -B -ntp spotless:check test` → **102 tests / 0 failures / 0 errors**（95 基线 + 7：`Stage10CrmIntegrationTests`）；前端 `pnpm test` → **18 files / 79 tests**（15/70 基线 + CustomerView 3 + OpportunityBoard 3 + JobCenter 3）；`pnpm lint`/`format:check`/`build` 通过。

### Flyway V10（真实 MySQL version=10 success=1；V1–V9 未改）

`backend/admin-api/src/main/resources/db/migration/V10__crm_business.sql`：
- `ALTER crm_opportunity`：`dept_id`、`discount_rate`（DECIMAL(5,2)）、`contract_no`、`contract_amount`、`approval_status`、`approval_instance_id`；`idx_opportunity_dept(tenant_id, dept_id, status)`（单表命名索引 ≤6）。
- 新表：`crm_customer_transfer`（type ASSIGN/TRANSFER、from/to owner+dept、reason；`idx_transfer_customer`/`idx_transfer_to_owner`）、`crm_opportunity_stage_log`、`crm_opportunity_approval`（`uk_opp_approval_instance(tenant,instance)`）、`crm_async_job`（`file_data LONGBLOB`、`params_json`、四类计数）；`crm_import_error`（job_id/row_no/field_name/message/raw_row）；全部带审计/版本/逻辑删。
- 新权限 4 个（5129–5132）：`crm:customer:import`、`crm:customer:transfer`、`crm:opportunity:stage`、`crm:opportunity:approval`；授 SUPER_ADMIN（role_permission 129–132）。确认 V4 的 18 个 crm 权限不变 → crm 权限 22。
- 新菜单 6 个（1135–1140）：1135 C 商机看板 `/crm/opportunity-board` → `crm/opportunity/board`、1136 C 任务中心 `/crm/job` → `crm/job/index`、1137F 导入（1082）、1138F 转移（1082）、1139F 阶段流转（1092）、1140F 发起审批（1092）；role_menu 135–140。真实库：权限 128→**132**、有效菜单 134→**140**、role1 132/140、crm 菜单 25（6 C + 18 F + 1081 目录）。
- 新字典 6 个 type（16–21）+ 21 data（47–67）：`crm_customer_type`、`crm_customer_source`、`crm_follow_type`、`crm_job_status`、`crm_customer_status`、`crm_opportunity_status`；V4 的 `crm_customer_level`/`crm_opportunity_stage` 复用。
- H2 `admin-api/src/test/resources/test-schema.sql` 同步完整 CRM 表（原 crm_customer 仅 demo 列）+ V10 表 + 22 crm 权限 + role1 授权（仅测试）。

### 后端（`module-crm`；全部 `@PreAuthorize` + tenant + 写操作 `@AuditLog(module="crm")`）

| 资源 | 接口（权限） |
| --- | --- |
| 客户 `/crm/customers` | `GET`（crm:customer:list；高级筛选/sort/paging）、`GET /{id}`（详情含 contacts/followUps/opportunities/transfers）、`POST`（create）、`PUT /{id}`（update；不允许改 owner/dept）、`DELETE`、`POST /{id}/assign`（assign）、`POST /{id}/transfer`（transfer）、`GET /{id}/transfers`、`POST /batch-assign|batch-transfer`（assign/transfer）、`POST /batch-delete`、`GET /import/template`（import，xlsx）、`POST /import`（import，multipart → JobView）、`POST /export`（export → JobView） |
| 联系人 `/crm/contacts` | `GET`/`GET /{id}`（contact:list）、`POST`/`PUT /{id}`/`DELETE /{id}`（create/update/delete） |
| 商机 `/crm/opportunities` | `GET`、`GET /board`、`GET /{id}`、`GET /{id}/approvals`（opportunity:list）、`POST`/`PUT /{id}`/`DELETE /{id}`（create/update/delete）、`POST /{id}/stage`（stage）、`POST /{id}/approvals`（approval） |
| 跟进 `/crm/followups` | `GET`、`GET /timeline?customerId`、`GET /{id}`（followup:list）、`POST`/`PUT /{id}`/`DELETE /{id}`（create/update/delete） |
| 任务 `/crm/jobs` | `GET`、`GET /{id}`、`GET /{id}/errors`（hasAnyAuthority import/export）、`GET /{id}/download`（customer:export；仅 export+SUCCESS → xlsx） |
| 选项 `/crm/options` | `GET /customers|users|depts|user-dept`（hasAnyAuthority 任一 CRM list 权限）；从 IAM `UserDirectoryService` 取启用用户/部门 |

- **数据范围**：`@DataScope` 标注 `CrmCustomerService` 的 list/get/exportViews/options/create/update/delete/assign/transfer/batch*/transfers 与 `CrmOpportunityService` 的 list/board/get/create/update/delete/moveStage（及联系人/跟进/审批相关方法）；`crm_opportunity.dept_id` 由负责人部门推导；`CrmScopeSupport.applyCustomerScope` 用 IN 子查询把客户范围应用到联系人/跟进。ALL/DEPT/SELF 差异 + 跨租户 404 + 无权限 403 均真实 E2E + H2 测试覆盖。**未扩散 @DataScope**（仍仅 CRM + 既有 /system/users 列表）。
- **分配/转移**：`resolveTarget` 校验目标用户启用/部门存在；dept 缺省=新负责人部门；写 `crm_customer_transfer`（from/to owner/dept/reason）；同步商机 owner/dept；同 owner+dept no-op；批量上限 500，返回 `{successCount, failures}` 不泄漏不可见 id。
- **阶段流转**：终态 WON/LOST 不可再变更（400）；`status` 同步 WON/LOST/OPEN；`winRate` 默认 10/30/50/70/100/0（可显式传）；写 `crm_opportunity_stage_log`；`version` 条件更新防并发；PUT 改阶段 400。
- **异步导入导出**：`crm_async_job` 统一任务（CUSTOMER_IMPORT/CUSTOMER_EXPORT；PENDING/RUNNING/SUCCESS/FAILED）；`CrmAsyncConfig.crmJobExecutor` 虚拟线程 + 提交线程捕获 `TenantContext.Snapshot`；`file_data` 读写：写用 `UpdateWrapper.set`，读用 `JdbcTemplate`（H2 BLOB 的 MyBatis 自动映射失败修复）；逐行进度更新；导入逐行校验（名称必填、编号唯一含已删、类型/级别/来源枚举、邮箱格式、负责人启用等）→ `crm_import_error`（row_no 为含表头行号）；导出同列表筛选、17 列、SXSSF、≤50000 行；`GET /crm/jobs/{id}/download` 返回 xlsx（仅 export+SUCCESS；Content-Disposition attachment/no-store）。
- **审批联动**：`CrmApprovalService.submit`：商机须可见+OPEN+无 RUNNING 审批；标准 formData（opportunityId/opportunityName/customerId/customerName/amount/discountRate/contractNo/contractAmount/remark）+ request.formData 覆盖；variables（opportunityId/customerId/ownerId/deptId/amount/discountRate）；`WorkflowEngineService.start(defKey, businessKey=CRM-OPP-{id}-{snowflake}, businessType=CRM_OPPORTUNITY, title, formData, variables, formKey, formVersion)`；写 `crm_opportunity_approval` 并回写商机 approvalStatus/instanceId/discount/contract 列；`CrmApprovalEventListener` `@EventListener(WorkflowEvent)`（INSTANCE_APPROVED/REJECTED/CANCELED）→ 回写审批行 & 商机 approvalStatus（仅在 instance 为最新时）。表单校验失败 400 原样返回且事务回滚。
- **跨模块**：IAM `UserDirectoryService` 新增 `displayNames/deptNames/existsDept/listActiveUsers/listActiveDepts`（+ `UserBrief`/`DeptBrief`）；CRM 通过 service 调用；审批通过 workflow service/event；不跨模块查表。`AuditLogAspect.isIgnoredArgument` 增加 `MultipartFile`（避免审计参数序列化报错）。

### 前端

- `types/crm.ts`、`api/crm.ts`、`views/crm/useCrmOptions.ts`；`views/crm/customer/index.vue`（SearchForm 高级筛选 + ProTable + 新增/编辑 dialog + 分配/转移 dialog（dept 默认留空/新负责人部门）+ 批量分配/转移/删除 + 导入 dialog（模板下载 + 文件选择）+ 导出 + 详情抽屉：基本信息/联系人/商机/转移历史/跟进时间线/快速新增跟进）；`views/crm/contact/index.vue`（CRUD + 性别/主联系人）；`views/crm/followup/index.vue`（CRUD + 客户关联联系人）；`views/crm/opportunity/index.vue`（筛选/CRUD/阶段 dialog/审批 dialog：defKey/formKey/版本/折扣/合同/附加 formData JSON/详情抽屉：阶段时间线+审批记录+跟进）；`views/crm/opportunity/board.vue`（6 列看板 + 原生 HTML5 拖拽 → `moveOpportunityStage`，无 stage 权限不可拖）；`views/crm/job/index.vue`（`?jobId` 当前任务进度卡 + 任务列表 + 错误明细 dialog 分页 + 下载，PENDING/RUNNING 1.2s 轮询）。
- 复用 ProTable/SearchForm/DictSelect/DictTag/ConfirmDelete/v-auth/notifySuccess/saveBlob/formatDateTime；字典 `crm_*` + `workflow_status` + `gender`；无新前端依赖；动态菜单 1135/1136 新页面自动路由。
- 前端测试：`views/crm/__tests__/CustomerView.spec.ts` (3)、`OpportunityBoard.spec.ts` (3，含 drag 调 API 与权限禁用)、`JobCenter.spec.ts` (3，错误明细/下载)；→ 18 files / 79 tests。

### 测试与验收证据

- 后端新增 7（总 **102**）：`Stage10CrmIntegrationTests` —— 客户 CRUD/高级筛选/排序/分页/审计/跨租户；DEPT/SELF/ALL 数据范围 + 子表范围；分配/转移历史/批量/权限；联系人+跟进时间线+lastContactAt/nextFollowAt；看板/阶段流转/终态/阶段日志/金额排序/无 stage 权限 403；异步导入（2 成功 5 失败+错误明细）/导出 xlsx 下载/任务权限/坏文件/缺表头/CSV 400；表单+审批联动（$form 条件两分支、FORM_FIELD、APPROVED/REJECTED、缺必填 400、RUNNING 忙碌 400）。
- 前端新增 9（总 **18 files / 79 tests**）。
- 真实 API E2E **75/75**（setup V10/权限 132/菜单 140/字典；F1 数据范围/权限/跨租户；F2 审计/分配/批量/联系人/跟进；F3 看板/阶段；F4/F5 导入导出/错误明细/63 个 RUNNING 进度快照；F6 审批联动）。UI smoke **27/27**（RID `1LXANX`，18 张 PNG：客户列表/新增/分配/详情时间线/导入 dialog/任务进度/错误明细/联系人/商机列表/新增/看板拖拽前后/审批 dialog/审批通过/商机详情/跟进/任务中心；`nativeDrag=true`；导出下载 xlsx 核对 3 行；0 pageerror/0 5xx）。
- 验收修复真实缺陷：① 分配 dialog 预填旧部门 → 分配后部门不跟新负责人（前端改为默认空，后端按新负责人部门推导）；② H2 BLOB `byte[]` MyBatis 映射 BLOB→TINYINT 失败 → `JdbcTemplate` 读 file_data；③ AuditLogAspect 序列化 MultipartFile 警告 → 忽略。其余为 E2E 脚本/测试断言修正（见报告 §5）。
- 文档：`docs/stage10-crm.md`（V10/schema/数据范围/接口/高级筛选/导入导出/审批联动/前端/边界）、`docs/stage10-acceptance.md`、`docs/permission-matrix.md` §12（+ 权限 132/菜单 140 计数、§6 crm 22 权限）、`docs/STATE.md`、`README.md`、`frontend/README.md`。

### 关键文件（Stage 10）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V10__crm_business.sql`
- 后端：`module-crm/src/main/java/com/enterprise/platform/crm/**`（`config`、`controller`×6、`service`×10（含 `CrmSupport`/`CrmScopeSupport`/`CrmViews`/`CrmExcelSupport`/`CrmApprovalEventListener`）、`entity`×10（`BaseCrmEntity`）/`mapper`×9/`dto/CrmDtos`）
- IAM/common 增量：`module-iam/.../rbac/service/UserDirectoryService.java`（displayNames/deptNames/existsDept/listActiveUsers/listActiveDepts）、`common/.../audit/AuditLogAspect.java`（忽略 MultipartFile）
- 测试：`backend/admin-api/src/test/java/com/enterprise/platform/admin/Stage10CrmIntegrationTests.java`；`test-schema.sql`（完整 CRM 表 + V10 + 22 crm 权限/role1）
- 前端：`frontend/src/types/crm.ts`、`api/crm.ts`、`views/crm/useCrmOptions.ts`、`views/crm/{customer,contact,followup,opportunity,opportunity/board,job}/index.vue`、`views/crm/__tests__/{CustomerView,OpportunityBoard,JobCenter}.spec.ts`
- 证据：`docs/evidence/stage10/`（`e2e-summary.json/md`、`ui-summary.json/md`、18 张 PNG、`crm-ui-export.xlsx`）

### 本地验收残留（仅 data / 未手改 schema；8080/5173 已停）

- Flyway version=10 success=1；权限 **132**（crm 22）、有效菜单 **140**；role1 权限 132/菜单 140；crm 菜单 25；6 个新 crm 字典类型（+21 data）。V1–V9 文件 `git diff` 为空。
- `crm_customer` 151（含已删/Stage4 demo 旧数据）、`crm_contact` 10、`crm_opportunity` 16、`crm_follow_up` 12、`crm_customer_transfer` 17、`crm_opportunity_stage_log` 6、`crm_opportunity_approval` 4、`crm_async_job` 12（import SUCCESS 6、FAILED 2；export SUCCESS 4）、`crm_import_error` 13；E2E 用户 29、`S10_*` 角色 21、`S10*` 部门 13；审计 module=crm 116 行（15 action）。
- 失败重跑 RID：API E2E `1LSNLX`/`1LSTLH`/`1LT0GK` → 最终 **`1LTH7O`**；UI `1LVL8K`/`1LVYB9`/`1LWAV4`/`1LWMXH` → 最终 **`1LXANX`**。最终证据以 `1LTH7O` / `1LXANX` 为准。
- 未手工改库：仅 Flyway V10 + API/UI 数据；另 §验收修复②的 H2 驱动读取方式改动；验收后 Redis `auth:*` 已清、8080/5173 已停；临时脚本 `/tmp/s10-e2e-acceptance.cjs`、`/tmp/s10-ui-smoke.cjs` 未提交。

## Stage 9 交付记录

### 结论

- 功能：表单引擎 `module-form` 全部落地 —— 版本化 JSON-Schema 表单定义（13 种字段类型、规则校验、跨字段表达式、联动显隐/禁用/必填/选项覆盖、栅格/分组/跨列布局；DRAFT 可改、发布不可变、同 key 单 ACTIVE）；
  表单实例 `form_instance` + 可索引字段冗余表 `form_instance_field`（数值/日期/文本三列）、按 formKey/关键字段/时间/`mine` 查询；
  `FormRenderer`（只读/编辑、字典 `DictSelect`/`DictTag`、上传 `FileUpload`、子表、签名 URL 下载、前后端同文案校验）、简化 `FormDesigner`（拖拽 + 属性 + 校验/联动/布局 + JSON 预览 + 保存/发布/新建版本）、表单定义/实例页面；
  与审批流绑定：`wf_instance.form_key/form_version/form_instance_id`、发起按记录版本校验、`$form.*` 条件与 `FORM_FIELD` 审批人沿用并对齐 Stage 8、审批详情返回记录版本 `formSchema/formLayout` 只读渲染、待办按 `settings.taskEditable` 编辑表单（`PUT /workflow/tasks/{id}/form-data`）。
- **验收：PASS（F 1–7 全部通过）；FAIL 最小修复清单：无。** 真实环境（MySQL 26.7+Redis+MinIO）API E2E **76/76 checks**（RID `1I9P5M`）；
  Playwright UI smoke **30/30**（RID `1IJGQT`，11 张截图 01–11）；报告 [`docs/stage9-acceptance.md`](./docs/stage9-acceptance.md) + 设计/schema 规范 [`docs/stage9-form-engine.md`](./docs/stage9-form-engine.md)；证据 `docs/evidence/stage9/`。
- 门禁：后端 `mvn -B -ntp spotless:check test` → **95 tests / 0 failures / 0 errors**（89 基线 + 6：`Stage9FormEngineIntegrationTests`）；
  前端 `pnpm test` → **15 files / 70 tests**（63 基线 + 7：FormRenderer 4 + FormDesigner 3）；`pnpm lint` / `format:check` / `build` 通过。

### Flyway V9（真实 MySQL version=9 success=1；V1–V8 未改）

`backend/admin-api/src/main/resources/db/migration/V9__form_engine.sql`：
- `wf_form_def.active_key` + `uk_wf_form_active(tenant_id, active_key)` → ACTIVE 版本占位、唯一索引 + 发布行锁锁同 key → 同 formKey 仅 1 ACTIVE。
- 新表 `form_instance`（form_key/form_name/form_version/business_key/data_json/status/wf_instance_id + 审计列；idx key/business/wf/creator）；新表 `form_instance_field`（instance_id/field_key/value_text VARCHAR(1000)/value_number DECIMAL(38,10)/value_date DATETIME(3) + 审计列；uk(tenant,instance,field_key)、text 前缀索引 `value_text(191)`、number/date 索引）。
- `wf_instance` 新增 `form_key`、`form_version`、`form_instance_id` + `idx_wf_instance_form(tenant, form_key, form_version)`。
- 新权限 3 个（5126–5128）：`form:instance:list`、`form:instance:detail`、`workflow:task:editform`；新菜单 3 个（1132 表单实例 C `/form/instance` → `form/instance/index`、1133 详情 F（父 1132）、1134 修改表单 F（父 1069））；授 `SUPER_ADMIN`（role_permission 126–128 / role_menu 132–134）。**真实库：权限 125→128、有效菜单 131→134；form 权限 7、workflow 权限 15；role1 128/134。**
- 新字典 `form_instance_status`（type 15、data 46 `SUBMITTED` 已提交）。
- 真实 MySQL 首次迁移因 utf8mb4 索引超 3072 字节失败（`value_text` 全列索引）→ 改为前缀 191，清理本地失败迁移部分对象并删除 success=0 history 行后重跑 V9 成功；V1–V8 未动。H2 `test-schema.sql` 同步 3 张表/V9 列/字典与 form+workflow 权限（仅测试）。

### Schema 规范摘要（详见 `docs/stage9-form-engine.md`）

- 顶层 `{fields[1..200], validators[≤100], linkage[≤100], settings:{taskEditable?}}`；字段 `{key,label,type,required?,disabled?,indexed?,defaultValue?,props?,rules?}`；字段 key `^[A-Za-z_][A-Za-z0-9_]{0,63}$` 且唯一。
- 13 类型：TEXT/TEXTAREA/NUMBER/DATE/DATE_RANGE/SELECT(字典或静态选项)/RADIO/MULTI_SELECT/SUBTABLE(明细)/ATTACHMENT/CASCADER/SWITCH/DESCRIPTION。
- 规则：`required`（或顶层 required）、`minLength/maxLength`、`pattern`（Java 正则 find 语义）、`min/max`、`minItems/maxItems`、`minDate/maxDate`、`maxFiles`，可带 `message`；另有 DATE_RANGE 起止内置校验、子表/附件/级联内置消息。
- 跨字段 `validators: [{expression, message?, fields?}]` 复用 Stage 8 安全 DSL（`$form.x`，无函数/反射；`&&||` 无短路）；求值异常：联动不命中 / 跨字段视为通过。
- 联动 `linkage: [{when, target, visible?, disabled?, required?, options?}]` 按序应用（后者覆盖）；隐藏字段丢弃值并跳过校验、禁用字段保留值但跳过校验、`options` 覆盖平铺选项。
- 布局 `{columns:1..4, groups:[{title, columns?, fields:[key]}], spans:{key:1..4}}`；未分组可见字段按 schema 顺序追加；未知/重复引用 400。
- 校验输出：`表单校验失败：{errors.join("；")}`，前端 `validateForm`/`FormRenderer.validate()` 与后端 `FormDataValidator` 同顺序/同文案（验收中 UI 摘要文本与 API message 逐字相等）；默认值回填、NUMBER 数字字符串归一、隐藏丢弃、禁用跳过均一致。
- 可索引字段：TEXT/TEXTAREA/NUMBER/DATE/DATE_RANGE/SELECT/RADIO/MULTI_SELECT/CASCADER/SWITCH；TEXT/TEXTAREA indexed 必须 maxLength ≤1000。存储：NUMBER→value_number；DATE→value_date（当日 00:00）；DATE_RANGE→value_date=起始日 + value_text `start~end`；SELECT/RADIO/SWITCH→value_text；MULTI_SELECT→逗号连接；CASCADER→`/` 连接。筛选：`fieldKey` + `fieldOp(eq|like|between|)` + `fieldValue(+fieldValue2)`，数字 eq/between、日期 eq/between（整天边界）、文本 eq/like；fieldKey 需要 formKey 且字段必须 indexed；非法组合 400。

### 接口与权限（全部 Result；@PreAuthorize + tenant；写定义 `@AuditLog(module="form")`；未用 @DataScope）

| 资源 | 接口（权限） |
| --- | --- |
| 表单定义 `/form/definitions` | `GET`（form:definition:list；page/size/formKey/keyword/status；行 schema/layout=null）、`GET /{id}`（含 schema/layout，任意状态）、`POST`（create；同 key 自动新版本 DRAFT）、`PUT /{id}`（update；仅 DRAFT、formKey 不可改）、`DELETE /{id}`（delete；仅 DRAFT）、`POST /{id}/publish`（publish；旧 ACTIVE 归档 + 本版 ACTIVE）、`POST /{id}/disable`（publish；ACTIVE→ARCHIVED） |
| 表单实例 `/form/instances` | `GET`（form:instance:list；page/size/formKey/businessKey/status/mine/keyword/startTime/endTime/fieldKey/fieldOp/fieldValue/fieldValue2；行 data=null）、`GET /{id}`（form:instance:detail；`{instance{data},schema,layout}`，schema 取实例记录 form_version 对应版本） |
| 工作流增量 | `POST /workflow/instances` 新增可选 `formKey`、`formVersion`（version 必须 ACTIVE；无 formKey 走旧路径）；`GET /workflow/instances/{id}` 增加 `formSchema/formLayout`；`InstanceView` 增加 `formKey/formVersion/formInstanceId`；`PUT /workflow/tasks/{id}/form-data`（**workflow:task:editform**；body `{formData}`；assignee+PENDING+RUNNING+taskEditable+校验；返回更新后 InstanceDetailView） |
| 错误 | 非法 schema/表单数据 400（`表单校验失败：...`）；跨租户/不存在 404；无权限 403；未认证 401；任务已处理/实例结束 400（BUSINESS_ERROR 1000，沿用 Stage 8） |

### 前端

- `types/form.ts`、`api/form.ts`、`utils/formSchema.ts`（validateForm/computeFieldStates/evaluateFormExpression 等，与后端同语义）；`components/FormRenderer.vue`（props schema/layout/readonly/disabled；v-model 可见字段数据；expose validate/resetValidation/getData；内部字段组/栅格/spans；只读选项 label、子表表格、附件签名下载链接）；`components/FormFieldControl.vue`（全字段控件；字典 SELECT 用 DictSelect；附件用 FileUpload；子表在 Renderer）。
- `views/form/definition/FormDesigner.vue`（调色板 13 类型拖拽/点击、画布重排、属性面板 key/label/必填/可索引/选项/字典/子表列 JSON/级联选项 JSON/校验规则/跨字段/联动规则/布局分组、JSON 预览 `designer-json-preview`、`save`/`publish` emit、expose addField/selectField/removeSelected/getPayload）；`views/form/definition/index.vue`（ProTable 筛选/编辑设计/发布/删除草稿/新建版本/停用 + 设计器弹窗）；`views/form/instance/index.vue`（筛选含关键字段筛选 + 只读渲染详情）。
- 工作流集成：发起弹窗新增「绑定表单」ACTIVE 表单下拉（选中后按 schema 渲染、默认值回填、校验失败不请求；未选保留原 JSON formData 兼容）；`WorkflowInstanceDetail` 有 formSchema 时用只读 FormRenderer（`hideForm` prop）；待办详情 `canEditForm = canAct && settings.taskEditable && formInstanceId` → 「编辑表单」→ 编辑块 → 保存调 `updateTaskFormData`；`types/workflow.ts` 增 form 字段与 formSchema/formLayout；`api/workflow.ts` 增 updateTaskFormData。**缺陷修复**：FormRenderer 内 el-form-item 不带 `prop`，避免被发起弹窗外层 el-form 误校验（曾报 `leaveType is required`）。

### 测试与验收证据

- 后端新增 6（总 **95**）：`Stage9FormEngineIntegrationTests` 6（schema 校验/发布不可变/单 ACTIVE；数据校验/联动/跨字段/子表/附件/级联；工作流绑定+$form 条件+FORM_FIELD+旧路径兼容；索引筛选+权限+跨租户；旧版本渲染；待办编辑表单）。89 基线全绿。
- 前端新增 7（总 **15 files / 70 tests**）：`FormRenderer.spec.ts` 4（渲染/默认值/必填；范围/正则/跨字段同文案；联动显隐/必填/禁用/选项变化+隐藏丢弃；只读）、`FormDesigner.spec.ts` 3（拖拽+属性+保存/发布；规则/跨字段/联动/布局；JSON 预览+删除字段）。
- 真实 E2E：`e2e-summary.json` **76/76**（F1–F7 + setup V9/权限/菜单/列/字典 + extra 审计/列表/ACTIVE 不可删/坏 schema）；`ui-summary.json` **30/30**（设计器真实拖拽 `nativeDrag=true`、13 类型渲染、联动显隐、前后端同文案 `equal=true`、发起→详情→待办改表单→通过、实例筛选、旧/新版本渲染；0 pageerror / 0 5xx；11 张 PNG）。
- 验收修复真实问题：① V9 `value_text` 全列 utf8mb4 索引超 3072 → 前缀 `value_text(191)`（本地清理失败迁移后重跑 v9 success=1）；② 发起弹窗中外层 el-form 校验到 FormRenderer 的 el-form-item `prop` → 移除 prop，由 FormRenderer 自管错误；③ 测试断言/ fixture 修正（非产品）。**FAIL 最小修复清单：无。**
- 文档：`docs/stage9-form-engine.md`（模块/表/schema 规范/表达式/实例/接口/组件 API/设计器使用/边界）、`docs/stage9-acceptance.md`、`docs/permission-matrix.md` §11、`docs/STATE.md`、`README.md`、`frontend/README.md`。

### 关键文件（Stage 9）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V9__form_engine.sql`
- 后端：`module-form/src/main/java/com/enterprise/platform/form/**`（`schema/FormSchemaValidator,FormDataValidator`、`service/FormDefinitionService,FormInstanceService`、`controller/FormDefinitionController,FormInstanceController`、`entity/mapper/dto/config`）；`module-workflow/.../service/FormBindingGateway.java`（端口）+ `WorkflowEngineService/WorkflowQueryService/WorkflowTaskController/WorkflowDtos/WfInstanceEntity/WfInstanceMapper` 增量。
- 测试：`Stage9FormEngineIntegrationTests.java`；`test-schema.sql`（3 张表 + V9 列/权限/role1 授权/字典）。前端：`types/form.ts`、`api/form.ts`、`utils/formSchema.ts`、`components/FormRenderer.vue`、`FormFieldControl.vue`、`views/form/definition/{index.vue,FormDesigner.vue,__tests__/FormDesigner.spec.ts}`、`views/form/instance/index.vue`、`components/__tests__/FormRenderer.spec.ts`；`types/workflow.ts`、`api/workflow.ts`、`WorkflowInstanceDetail.vue`、`views/workflow/{instance,task}/index.vue`。
- 证据：`docs/evidence/stage9/`（`e2e-summary.json/md`、`ui-summary.json/md`、11 张 PNG 01–11）。

### 本地验收残留（仅 data / 未手改业务 schema；8080/5173 已停）

- Flyway v9；`sys_permission` 128、有效菜单 134、role1 权限 128/菜单 134、form 7/workflow 15；字典 `form_instance_status` 1+1。
- `wf_form_def` 29、`form_instance` 31（其中 tenant_id=2 跨租户 fixture 2）、`form_instance_field` 83、`wf_instance` 带 form_key 29；`s9%` 用户 9 / 角色 6 / 字典 5；审计 module=form 63；`wf_task/wf_node_exec/wf_task_record` 新增若干。
- 验收轮次 RID：API E2E `1I8POI`（首轮断言失败）、`1I9F2E`（跨租户 id 冲突失败）、`1I9P5M`（最终 PASS）；UI `1IC73T`（首轮 el-form-item 缺陷失败）、`1IJGQT`（最终 PASS）。最终证据以 `1I9P5M` / `1IJGQT` 为准；`docs/evidence/stage9/` 已被最终 PASS 轮覆盖。
- 未手改业务 schema：仅 Flyway V9 + API/测试数据；另 §验收修复①的本地失败迁移修复（清理部分对象 + 失败 history 行）；验收后 Redis `auth:*` 已清、8080/5173 已停。

## Stage 8 交付记录

### 结论

- 功能：审批流引擎 `module-workflow` 全部落地 —— 流程定义 JSON（start/approval/condition/end + edges）版本化（DRAFT 可改/publish 后不可变/同 key 单 ACTIVE/停用）；
  执行引擎（发起→会签/或签→条件网关→结束；驳回 TO_STARTER/TO_PREVIOUS；转交；后加签；撤回；超时提醒/自动通过；businessKey 幂等；并发串行化+条件更新）；
  审批人规则 USER/ROLE/DEPT_LEADER/STARTER_MANAGER/FORM_FIELD；安全条件 DSL；14 类领域事件；完整 CRUD/list/detail/todo/done/counts/actions 接口；前端待办/已办、实例、详情时间线、**AntV X6 简化设计器**、发起入口。
- **验收：PASS（F 10/10 全部通过）；FAIL 最小修复清单：无。** 真实环境（MySQL 26.7+Redis+MinIO）API E2E **52/52 checks**（RID `1GJES1`）；
  Playwright UI smoke **13/13**（RID `1GREYV`，9 张截图 01–08 + 02b）；报告 [`docs/stage8-acceptance.md`](./docs/stage8-acceptance.md) + 设计 [`docs/stage8-workflow.md`](./docs/stage8-workflow.md)；证据 `docs/evidence/stage8/`。
- 门禁：后端 `mvn -B -ntp spotless:check test` → **89 tests / 0 failures / 0 errors**（57 基线 + 18：Stage8WorkflowIntegrationTests 11 + WorkflowExpressionTest 7）；
  前端 `pnpm test` → **13 files / 63 tests**（57 基线 + 6：WorkflowTask 3 + WorkflowDesigner 3），`pnpm lint`/`format:check`/`build` 通过。

### Flyway V8（真实 MySQL version=8 success=1；V1–V7 未改）

`backend/admin-api/src/main/resources/db/migration/V8__workflow_engine.sql`：
- `wf_def.active_key` + `uk_wf_def_active(tenant_id, active_key)`（ACTIVE=defKey，其余 NULL；唯一索引 + 发布事务锁同 key 版本 + 旧 ACTIVE 归档 → 同 key 单 ACTIVE）。
- 新表 `wf_node_exec`（instance_id/node_key/node_name/node_type/visit_no/status/approve_mode/required_count/approve_count/entered_at/finished_at/due_at/timeout_action/reminded_at/timeout_at/branch_target + 审计列；uk(tenant,instance,node_key,visit_no)；idx due）。
- `wf_task.node_exec_id` + `idx_wf_task_node_exec(tenant,node_exec_id,status)`。
- `wf_instance.uk_wf_instance_key_business(tenant_id, def_key, business_key)`（跨 defKey 版本的 businessKey 幂等阻断；V2 的 (tenant,def_id,business_key) 保留）。
- 种子 `sys_job` id=3：`流程超时扫描` / `workflow.timeout.scan` / cron `0 * * * * *` / status=1 / retry 0。
- 字典 `workflow_task_status`（type id14；data 41–45：PENDING 待处理 / APPROVED 已通过 / REJECTED 已驳回 / TRANSFERRED 已转交 / CANCELED 已取消）。
- **无新增权限/菜单**：复用 V4 `workflow:*` 14 权限码与 1060–1074 的 15 个菜单节点（真实库 role1 workflow 权限 14、菜单 15）；权限总数仍 **125**、有效菜单 **131**。H2 `test-schema.sql` 增补 5 张 wf 表（含 V8 列/索引）+ workflow 权限/role1 授权（测试专用；未改生产 V1–V7）。

### 状态机（摘要；完整 mermaid 见 `docs/stage8-workflow.md` §3）

- 实例：`RUNNING → APPROVED（到 END）/ REJECTED（TO_STARTER 驳回）/ CANCELED（发起人撤回）`；终态写 ended_at。
- 节点 `wf_node_exec`：`RUNNING → APPROVED / REJECTED / CANCELED`；START/CONDITION/END 自动节点进入即 APPROVED 并继续。
- 任务 `wf_task`：`PENDING → APPROVED / REJECTED / TRANSFERRED / CANCELED`。
- 完成条件：ALL 会签 `approve_count >= required_count`（全部候选+后加签人都通过）；ANY 或签「存在非 ADD_SIGN 的 APPROVED 且无 PENDING 的 ADD_SIGN」→ 一人通过即过（后加签时需加签人通过）；节点完成→取消同节点其余 PENDING→沿唯一出边继续。
- 条件网关：按出边顺序求值 condition，首个 true 命中；否则走唯一无 condition 默认边；无命中 400；记录 branch_target。
- 驳回策略 `settings.rejectPolicy`（节点可覆盖）：`TO_STARTER`（默认，实例 REJECTED 结束）/ `TO_PREVIOUS`（找最近上一个 APPROVAL 节点，visit_no+1 重开，实例仍 RUNNING，无上一个则退化为 REJECTED）。
- 转交：原任务 TRANSFERRED，同节点新建目标用户 PENDING（assignee_type=TRANSFER），不推进/不改计数。
- **后加签**：当前任务视为 APPROVED + 同节点新增 ADD_SIGN PENDING 任务（目标须启用/非本人/无同节点待办），required_count+1、approve_count+1；不自动完成，待 ADD_SIGN 通过（或签）/ 全部通过（会签）才完成。
- 撤回：仅发起人（`workflow:instance:cancel` 的 instance withdraw 或 `workflow:task:withdraw` 的 task withdraw，同一逻辑）；RUNNING 节点→CANCELED、PENDING 任务→CANCELED、实例 CANCELED + WITHDRAW 记录；非发起人 403。
- 超时：节点 timeoutSeconds 1~2592000 + timeoutAction；`REMIND`→给所有 PENDING 审批人发站内信（TODO，“审批超时提醒：…” linkUrl `/workflow/task`，落库+WS）并写 reminded_at（每节点一次）；`AUTO_APPROVE`→节点 APPROVED/timeout_at、PENDING 任务 CANCELED、record TIMEOUT_APPROVE、再继续流转。由 `WorkflowTimeoutJobHandler`(`workflow.timeout.scan`) → `WorkflowTimeoutService.scanDue()` 扫描跨租户 due 节点 + per-tenant TenantContext → `WorkflowEngineService.handleTimeout`（独立事务）；V8 种子 job3 由 JobScheduler 每分钟执行或 `/ops/jobs/3/execute` 手动触发。
- 并发/幂等：每个审批动作先 `WfInstanceMapper.selectForUpdate`（`SELECT ... FOR UPDATE`）锁实例后重读任务/节点；任务 `WHERE status='PENDING'`、节点 `WHERE status='RUNNING'` 条件更新 + `version=version+1`，影响 0 行→400 冲突；同 businessKey 唯一索引 + 预查（DuplicateKey→400）。真实 E2E：两个并发 approve → HTTP `[200,400]`、APPROVE 记录 1 条、任务 1 APPROVED+1 CANCELED、end 节点 1 个。
- 事件：`WorkflowEvent(type,tenantId,instanceId,defKey,businessKey,taskId,nodeKey,action,status,actorId,detail,occurredAt)` via `ApplicationEventPublisher`；内置 `WorkflowEventLogger` `@TransactionalEventListener(AFTER_COMMIT)` 日志；14 类：INSTANCE_STARTED/APPROVED/REJECTED/CANCELED、NODE_ENTERED/APPROVED/REJECTED、TASK_CREATED/APPROVED/REJECTED/TRANSFERRED/ADD_SIGNED、NODE_TIMEOUT_REMIND/AUTO_APPROVE。真实日志 121 行、14 类全出现；H2 `WorkflowEventCapture` @EventListener 断言。

### 条件 DSL 与审批人规则（详见设计文档 §5/§6）

- 自研 `ConditionExpression`：无 SpEL/反射/方法调用；文法 or→and→compare→add→mul→unary→primary；`$var`/`$form.x`/`$vars.x`/`$starterId`/`$starterDeptId`/`$defKey`/`$businessKey`/`$instanceId`；数字/字符串/true/false/null；`== != > >= < <= && || !`（也接受 and/or/not）、`+ - * / %`、括号、双/单引号字符串+转义；类型严格（逻辑要布尔、比较要同类；缺失变量→null）；保存/发布校验语法、求值校验类型；长度≤500；报错 400 明确。`WorkflowExpressionTest` 7 条。
- 审批人：USER（userIds 正整数，活跃校验）；ROLE（roleCode→role.status=1 & user_role & active 用户）；DEPT_LEADER（deptId 可选，默认发起人部门→leader_id，未设/停用报错）；STARTER_MANAGER（发起人部门负责人；若为本人沿 parent_id 链向上找非本人启用负责人，最多 20 层）；FORM_FIELD（field from 合并变量，支持单值/逗号/数组；错误/空报错）。解析结果去重排序；any empty/error → 400 回滚事务。`ApproverResolver` + `UserDirectoryService` 新增的 5 个跨模块读方法（不跨模块查表）。

### 接口（全部 Result 包装；@PreAuthorize + tenant；写接口 @AuditLog(module="workflow")；未用 @DataScope）

| 资源 | 接口（权限） |
| --- | --- |
| 流程定义 | `GET /workflow/definitions?page&size&defKey&keyword&status`（workflow:definition:list，行 definition=null）、`GET /{id}`（含 definition）、`POST /workflow/definitions`（create，自动版本+1 DRAFT，校验）、`PUT /{id}`（update，仅 DRAFT/defKey 不可改）、`DELETE /{id}`（delete，仅 DRAFT）、`POST /{id}/publish`（publish：旧 ACTIVE 归档→本版 ACTIVE）、`POST /{id}/disable`（publish：ACTIVE→ARCHIVED 停用） |
| 流程实例 | `GET /workflow/instances?page&size&status&startedBy&mine&defKey&keyword&startTime&endTime`（workflow:instance:list；mine=true 取当前用户；时间 yyyy-MM-dd HH:mm:ss）、`POST /workflow/instances`（instance:start，`{defKey,businessKey,title?,businessType?,formData?,variables?}`）、`GET /{id}`（detail: instance/definition 快照/nodes/tasks/records）、`POST /{id}/withdraw`（instance:cancel） |
| 待办任务 | `GET /workflow/tasks/todo?page&size&keyword`、`GET /done?...`、`GET /counts`（均 workflow:task:list）；`POST /tasks/{id}/approve`（task:approve）、`/reject`（task:reject）、`/transfer`（task:transfer，`{targetUserId,comment?}`）、`/add-sign`（task:addsign，`{targetUserId,comment?}`）、`/withdraw`（task:withdraw；仅发起人） |
| 错误 | 非 assignee / 非发起人 403；非法定义/坏状态/并发冲突/幂等重复/空候选 400（message 明确）；不存在/跨租户 404；401/403 统一 Result（未认证/无权限） |

### 前端

- 新增 `types/workflow.ts`、`api/workflow.ts`；`views/workflow/{task,instance,definition}/index.vue`；`views/workflow/components/WorkflowInstanceDetail.vue`（详情：标题/状态/当前节点/发起人/时间；表单数据 JSON + 流程变量 JSON；节点时间线；审批任务表；流转记录表；`data-testid`）；`views/workflow/definition/WorkflowDesigner.vue`。
- 设计器 AntV X6 2.9.7（`package.json` 新增依赖）：显式 width/height（560）+ resize；节点 zIndex 2、边 zIndex 1；START/END/APPROVAL/CONDITION 节点（端口 magnet）；拖节点 + 端口拖线（`edge:connected`）；属性面板（名称/审批方式/审批人类型及字段/超时/超时动作/节点驳回策略；边的 condition）；添加/删除节点；JSON 编辑（从画布同步/应用到画布）；`defineExpose getDefinition/setDefinition/applyJson/addNode/removeSelected`；父页面保存草稿/保存并发布提交 `{defKey,defName,definition,remark}`（保留 settings.rejectPolicy）。
- 待办页：待办/已办 tab + counts + 关键字 + ProTable；详情抽屉（`WorkflowInstanceDetail`）；PENDING 且 assignee=自己时显示 通过/驳回/转交/加签（v-auth 权限），发起人可 撤回；`ElMessageBox.prompt` 收集意见；操作后刷新详情/列表/计数；已处理/非本人隐藏操作。
- 实例页：状态 DictSelect(`workflow_status`)/defKey/keyword/mine/时间范围筛选 + ProTable；发起弹窗（ACTIVE 定义下拉可输入、title、businessKey、businessType、formData JSON、variables JSON；本地 JSON 对象校验）；详情抽屉 + 发起人撤回（instance:cancel）。
- 定义页：ProTable + 状态/关键字；DRAFT：编辑设计/发布/删除；非 DRAFT：新建版本（复制同 definition 新建下一版本）/ACTIVE 停用；设计器弹窗（defKey/defName/remark + WorkflowDesigner）；保存草稿/保存并发布；二次确认；v-auth。
- 动态路由来自 `/auth/me` 的 workflow/* 菜单 componentPath；无需新菜单。`DictTag` 用 workflow_status / workflow_task_status（V8 字典）。

### 测试与验收

- 后端新增 18（总 **89**）：`Stage8WorkflowIntegrationTests` 11（全流程会签/条件/结束；会签驳回 TO_STARTER+TO_PREVIOUS；或签；转交/后加签/撤回；幂等跨版本；并发双通过仅一次；超时 REMIND+AUTO_APPROVE 经 job 扫描；5 种审批人规则；定义生命周期/不可变/JSON 校验（环/无 START/无默认边/坏表达式/坏规则）；无权限 403；实例/todo/done/counts 查询） +
  `WorkflowExpressionTest` 7（DSL 比较/逻辑、嵌套 form、算术、缺失 null、非法语法、类型错误、集合路径）。57 基线全绿 → 89。
- 前端新增 6（总 **63** / 13 files）：`WorkflowTask.spec.ts` 3（列表/计数/tab、prompt→approve→按钮隐藏、已处理仅查看）、`WorkflowDesigner.spec.ts` 3（mock X6 初始序列化/新增+删除节点/JSON 编辑应用后 getDefinition 含 settings）。
- 真实环境 E2E：`e2e-summary.json` **52/52**：items 1–10 全 PASS + extra（定义生命周期与校验、待办/todo/done/counts/instance 筛选）。`ui-summary.json` **13/13**：动态路由页可达；X6 画布含节点可见（>20px 高）；端口拖线（边数 1→2）；拖节点位移；设计器 JSON 编辑→保存并发布→列表 ACTIVE；实例详情时间线/表单/任务/记录；发起弹窗；待办列表/详情/UI 通过→APPROVED/按钮隐藏；0 JS 异常/0 5xx。截图 01–08 + 02b。
- 验收修复（真实问题）：① X6 在 el-dialog 打开过渡期间容器高 0 → Graph 把 inline height 写成 0，节点不可见 → 传显式 width/height+resize，重跑可见；② 已有边 path 覆盖 START 输出端口 → 从端口拖线无反应 → 节点 zIndex=2、边 zIndex=1 后连线成功；③ 设计器 collectDefinition 漏 settings（rejectPolicy 保存丢失）→ 加 settingsState 并保留；④ TS/lint/test 小修（prompt 返回类型、radio setValue、FakeGraph 构造参数）。**FAIL 最小修复清单：无。**
- 文档：`docs/stage8-workflow.md`（状态机 mermaid/表/定义 JSON 校验/DSL/审批人/接口/事件/并发/前端/边界）、`docs/stage8-acceptance.md`、`docs/permission-matrix.md` §10、`docs/STATE.md`、README、frontend/README。

### 关键文件（Stage 8）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V8__workflow_engine.sql`
- 后端：`module-workflow/src/main/java/com/enterprise/platform/workflow/**`（`definition/{WorkflowModel,WorkflowDefinitionSupport}`、`expression/ConditionExpression`、`service/{WorkflowDefinitionService,ApproverResolver,WorkflowEngineService,WorkflowQueryService,WorkflowTimeoutService}`、`event/{WorkflowEvent,WorkflowEventPublisher,WorkflowEventLogger}`、`job/WorkflowTimeoutJobHandler`、`controller/{WorkflowDefinitionController,WorkflowInstanceController,WorkflowTaskController}`、entity/mapper/dto/config）
- IAM 扩展：`module-iam/.../iam/rbac/service/UserDirectoryService.java`（findActiveUserIdsByRoleCode/findDeptLeaderId/findParentDeptId/findUserDeptId/displayName）
- 测试：`backend/admin-api/src/test/java/.../Stage8WorkflowIntegrationTests.java`、`WorkflowExpressionTest.java`；`test-schema.sql`（wf 表+V8 列+workflow 权限/role1 授权）
- 前端：`frontend/src/types/workflow.ts`、`api/workflow.ts`、`views/workflow/{task,instance,definition}/index.vue`、`views/workflow/components/WorkflowInstanceDetail.vue`、`views/workflow/definition/WorkflowDesigner.vue`、`views/workflow/task/__tests__/WorkflowTask.spec.ts`、`views/workflow/definition/__tests__/WorkflowDesigner.spec.ts`；`package.json/pnpm-lock.yaml` 加 `@antv/x6` 2.9.7。
- 证据：`docs/evidence/stage8/`（`e2e-summary.json`、`e2e-summary.md`、`ui-summary.json`、9 张 PNG）。

### 本地验收残留（仅 data / 未手改 schema；8080/5173 已停）

- Flyway version=8；权限 125、有效菜单 131 不变；role1 workflow 权限 14 / workflow 菜单 15；`sys_job` 3 行（新增 id3 流程超时扫描，status=1，next_run_at 由调度器维护）；字典 workflow_task_status 1 类型 + 5 数据。
- `wf_def` 19 行（E2E `s8e2e_*` + UI `s8ui_*` 定义）、`wf_instance` 17、`wf_task` 26、`wf_node_exec` 48、`wf_task_record` 20。
- 用户：`s8e2e_{a,b,c}_1gjes1` 3 个 + 角色 `S8E2E_1GJES1`（workflow 14 权限）；UI fixture 用 admin(user 1) 作审批人；`sys_notification` 9（超时提醒等）；审计新增 module=workflow；登录日志新增若干；Stage7 残留保持。
- 未手工改库：只 Flyway V8 + API 写数据；验收后 Redis `auth:*` 已清、8080/5173 已停；临时脚本 `/tmp/s8-e2e-acceptance.cjs`、`/tmp/s8-ui-smoke.cjs` 未提交。

## Stage 7 交付记录

### 结论

- 功能：审计/登录日志**同步流式 XLSX 导出**（复用 `system:audit:export` / `system:loginlog:export`、复用 `SensitiveDataMasker`）；
  文件中心（MinIO 预签名直传 + 确认、分片初始化/上传/查询/合并/中断、sha256 秒传、缩略图、HMAC 短时签名下载、回收站逻辑删/恢复/彻底删、类型/大小/分片校验）；
  消息中心（站内信列表/未读数/已读/全部已读、通知模板 CRUD、Notifier 通道抽象 + Email/SMS Mock、订阅偏好、WebSocket JWT 握手 + Redis Pub/Sub 多实例广播、轻量调度 sys_job/sys_job_log 手动触发/失败重试/自动重试）；
  前端真实 `FileUpload`（分片/进度/秒传/断点续传）替换 `UploadPlaceholder`、顶栏 `NotificationBell` 浮层、通知设置页 + 文件/通知/模板/任务 4 个 ops 管理页；审计/登录日志页加导出按钮。
- **验收：PASS（E 七项全部通过）；FAIL 最小修复清单：无。** 真实 MySQL + Redis + MinIO/Silo 验收：API/WebSocket E2E **58/58**；Playwright UI smoke **13/13**（8 张截图，0 JS 异常）。
  报告：[`docs/stage7-acceptance.md`](./docs/stage7-acceptance.md)；原始结果与截图：`docs/evidence/stage7/`（`e2e-summary.json`、`ui-summary.json`、`audit-export-15K7RR.xlsx`、`login-export-15K7RR.xlsx`、01–08 PNG）。
- 门禁：后端 `mvn -B -ntp spotless:check test` → **71 tests / 0 failures / 0 errors**（57 基线 + 新增 14）；前端 `pnpm test` → **11 files / 57 tests**（48 基线 + 9：FileUpload 4 / NotificationBell 2 / NotificationSettings 3），`pnpm lint` / `format:check` / `build` 通过。

### Flyway V7 与权限点（真实 MySQL 已应用，V1–V6 未改）

`backend/admin-api/src/main/resources/db/migration/V7__audit_file_message_job.sql`：
- 新表 `sys_file_upload`（上传会话：upload_id/mode/file_id/storage_upload_id/bucket/object_key/original_name/file_size/content_type/extension/chunk_size/total_chunks/sha256/status/expires_at/审计列；uk(tenant_id, upload_id)）、
  `sys_notification_preference`（tenant_id/user_id/notification_type/channel/enabled；uk(tenant,user,type,channel)）。
- ALTER：`sys_notification` + `link_url`；`sys_job` + `retry_count`/`retry_interval_seconds`；`sys_job_log` + `attempt`/`retry_of`/`trigger_type`。
- 新权限 3 个（5123–5125）：`ops:file:restore`、`ops:file:purge`、`ops:notification:settings`；总权限 122→**125**（ops 17→20）。
  复用 V4 已有 `ops:file:*`、`ops:notification:*`、`ops:template:*`、`ops:job:*` 与 `system:audit:export`/`system:loginlog:export`（未新增重复码）。
- 新菜单 3 个（1129–1131）：1129 C「通知设置」`/ops/notification-settings` → `ops/notification-settings/index`（父 1042 运营中心、`ops:notification:settings`）；
  1130 F「恢复」/1131 F「彻底删除」（父 1043 文件管理）；授 SUPER_ADMIN（role_permission 123–125、role_menu 129–131）。
- 种子：字典 `notification_type`（13；SYSTEM/TODO/ANNOUNCEMENT 数据 38–40）；模板 `SITE_NOTICE`（1）/`EMAIL_NOTICE`（2）；任务 `系统心跳`（1，system.heartbeat，启用，cron 03:00）/`失败重试演练`（2，system.flaky，status=0 手动，cron 04:00）。
- 真实库计数：`sys_permission` 125（system 43、ops 20）；`sys_menu` deleted=0 **131**（= role1 role_menu 131；表内总行 140 含 Stage4–6 8 个+ 验收遗留软删菜单）；role1 权限 125；
  `sys_dict_type` 14 行（13 active）、`sys_dict_data` 42 行（40 active）；Flyway version=7 success=1（日志 `now at version v7`）。
- `docs/permission-matrix.md` 已同步 125 权限点 / 131 有效菜单 / ops 20 及 Stage 7 接口权限与 WS/文件设计摘要；H2 `test-schema.sql` 同步 7 张表 + V7 列 + 新权限/role1 授权（仅测试，不改生产 V1–V7）。

### A. 审计导出（定案：同步流式 XLSX）

- `GET /system/audit-logs/export`（`system:audit:export`）与 `GET /system/login-logs/export`（`system:loginlog:export`）：
  参数与列表同筛选（审计 module/username/userId/success/startTime/endTime；登录 username/userId/success/loginType/startTime/endTime；`sortBy/sortOrder` 白名单），不分页；单次最多 50,000 行。
- **返回**：HTTP 200 二进制 XLSX（`Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`；`Content-Disposition: attachment; filename="audit-logs-YYYYMMDD-HHmmss.xlsx"`；`Cache-Control: no-store`），**不包 Result**；
  失败（401/403/400）仍统一 `Result` JSON。选择说明：同步流式，不用异步任务/下载链接；POI `SXSSFWorkbook` 写响应流，无中间文件；最大 50k 行有界，更大需缩窄筛选。
- 脱敏：导出时 `requestParams`/`errorMsg`（审计）与 `message`（登录日志）再走 `SensitiveDataMasker.mask`；真实 E2E 中库里 `remark:"联系人手机 ***"`、导出 XLSX 内 `hasMasked=true`、`hasRawMobile=false`（无 13812345678）。导出动作也 `@AuditLog(module=system, action=audit-export|loginlog-export)`。
- 代码：`iam/admin/service/LogExcelExporter.java`；`AuditLogQueryService`/`LoginLogQueryService` 拆出 `buildWrapper` 并新增 `exportList`；控制器 `@GetMapping("/export")`。

### B. 文件中心（module-file）

- 存储抽象 `file.storage.FileStorage` → `MinioFileStorage`（MinIO SDK 9.0.4 `MinioAsyncClient`；默认 `platform.file.storage=minio`；启动 `ensureBucket()` 见日志 `Created object-storage bucket enterprise-files`）、
  `MemoryFileStorage`（仅 test profile，同一状态机）。配置读 `MINIO_ENDPOINT`（默认 http://127.0.0.1:9000）/`MINIO_ROOT_USER`/`MINIO_ROOT_PASSWORD`/`MINIO_BUCKET`/`MINIO_REGION`（`platform.file.minio.*`）。
- 接口：`POST /files/uploads/multipart`（初始化 / sha 秒传）、`POST /files/uploads/direct`（MinIO 预签名 PUT，900s）、`GET /files/uploads/{uploadId}`（断点进度）、
  `PUT /files/uploads/{uploadId}/parts/{partNumber}`（octet-stream 分片，可重传）、`POST .../complete`（合并/确认直传，校验片大小/sha）、`POST .../abort`；
  `GET /files`、`/files/trash`、`/files/stats`、`/files/{id}`、`/files/{id}/download`、`/files/{id}/thumbnail`；`DELETE /files/{id}`、`POST /files/{id}/restore`、`DELETE /files/{id}/purge`；
  `GET /files/signed-download`（permitAll + HMAC 自校验，无 Bearer）。
- 权限：upload/init/part/complete `ops:file:upload`；list/trash/stats/get `ops:file:list`；download/thumbnail `ops:file:download`；delete `ops:file:delete`；restore/purge 为 V7 新 `ops:file:restore`/`ops:file:purge`。
  `@AuditLog`：file-delete/restore/purge/upload-init/upload-complete/presign。
- 校验：扩展名白名单 + Content-Type 白名单（含 octet-stream，须有合法扩展名）；单文件默认 1 GiB；分片 5–32 MiB、默认 5 MiB、≤10,000 片；每片实际字节必须等于期望大小、partNumber 不越界；空/无扩展名/非法内容类型 400；会话 24h 过期。
- 秒传：init 带合法 sha256 → `findDuplicate`（tenant, sha256, SUCCESS, deleted=0, 对象仍存在）→ `instant=true` 返回原 file 记录不建会话；complete 并发再查一次，若相同 sha 的旧文件存在 → 删新对象，返回旧文件（`duplicate=true`，新行改 DUPLICATE）。
- 下载签名：`FileUrlSigner` HMAC-SHA256（`platform.security.jwt.secret`）签 `v1|tenantId|fileId|variant|w|h|expires(epoch秒)`；返回 `/api/files/signed-download?...&signature=...`；
  校验 `expires`（过期 403 “下载链接已过期，请重新获取”）+ HMAC（无效 403 “下载链接无效”）；`FileQueryService.openSigned` 用签名 tenant 设置 `TenantContext` 后按 id 查（租户插件 + 归属）；缩略图 `variant=thumb`。
  TTL `platform.file.download-url-seconds` 默认 60s；验收用 `FILE_DOWNLOAD_URL_SECONDS=5` 实测过期 403（有效期内 200、篡改签名 403）。
- 缩略图：Thumbnailator 生成 PNG（≤1024，请求 16~1024，保持比例），缓存对象 `thumbs/{fileId}/{w}x{h}.png`，仅 jpg/jpeg/png/gif/bmp；不存在则生成；返回签名 URL。
- 回收站：DELETE→`deleted=1`（对象保留）→ `/files/trash` 可见；restore 需对象仍存在→`deleted=0`；purge 仅 deleted=1 行：删对象 + 显式 SQL 物理删 `sys_file`（活跃文件 purge→404）。MyBatis-Plus 默认逻辑删过滤 deleted 行，故回收站用显式 mapper SQL（`selectDeletedPage`/`findDeletedById`/`restoreById`/`purgeHard`，全部显式 tenant）。
- 验收实测：直传 PUT→complete SUCCESS；105 MiB（21×5 MiB）分片后前 8 片中断→progress 返回 [1..8]→按缺口续传→complete SUCCESS→同 sha init `instant=true` 同 fileId→下载流式 sha256 一致；非法/超大/坏 MIME/坏 chunk 400；缩略图 64×64（136B PNG）；软删→恢复→purge 404。
- 关键文件：`module-file/.../file/{config,entity,mapper,dto,service,storage,controller}`（`FileStorage`、`MinioFileStorage`、`MemoryFileStorage`、`FileUploadService`、`FileQueryService`、`FileUrlSigner`、`FileProperties`、`FileController`、`FileUploadController`、`FileSignedDownloadController`）。

### C. 消息中心（module-message）

- 站内信 personal（仅登录，self-scope）：`GET /notifications`（page/size/isRead/notificationType，channel=SITE、receiver=当前用户）、`GET /notifications/unread-count`、`POST /notifications/{id}/read`（幂等）、`POST /notifications/read-all`。
- 管理：`GET /notifications/admin/list`（`ops:notification:list`，receiverId/isRead/type/channel 过滤）、`POST /notifications/admin/{id}/read`（`ops:notification:read`）、`POST /notifications/send`（`ops:notification:send`，`@AuditLog`）。
  发送字段 `{receiverId, notificationType?, title?, content?, channels?, templateCode?, templateParams?, linkUrl?}`；接收人经 `iam.rbac.service.UserDirectoryService.existsActiveUser` 校验（跨模块服务接口，非查表）；
  linkUrl 只允许站内绝对路径；标题≤255、内容≤10000；返回 `{notificationIds, deliveredChannels, skippedChannels}`；偏好关闭的通道进 skipped、不落库不发送；SITE 落库 + WS 推送，EMAIL/SMS 走 `Notifier`。
- 模板：`/ops/notification-templates` 全 CRUD（`ops:template:list/create/update/delete`）；分页 keyword/channel/status；`templateCode` 唯一（含软删 `countAnyByCode` 检查）、`{{var}}` 渲染；V7 种子 SITE_NOTICE/EMAIL_NOTICE。
- 通道抽象：`notification.Notifier` 接口；`EmailNotifier`/`SmsNotifier` @Component（Mock，仅 `[MOCK EMAIL]`/`[MOCK SMS]` 日志）；按 channel 注册分发；SITE 由服务落库。
- 订阅偏好：V7 `sys_notification_preference`；`GET/PUT /notifications/preferences`（仅认证、仅本人）；默认 3 类型×3 通道=9 全开；PUT 数组 upsert；发送时 `NotificationPreferenceService.isEnabled` 逐通道判断。
- WebSocket：`/ws/notifications?token=<AccessToken>`（也接受握手头 Authorization）；`NotificationWebSocketConfig` `@EnableWebSocket`、handler + `JwtHandshakeInterceptor`；
  握手复用 `JwtService.parseAccessToken` + `AuthStore.isAccessTokenBlacklisted`，缺失/非法/过期/黑名单→HTTP 401 拒绝 upgrade；`SecurityConfig` 仅 permitAll `/ws/**` 与 `/files/signed-download`（WS 认证由 interceptor 完成）。
  首帧 `{"type":"connected","userId","unreadCount","heartbeatSeconds":25}`；pong；断开清理；广播：`MessagePushPublisher`（默认 `RedisPushPublisher` `StringRedisTemplate.convertAndSend("platform:ws:notification", json)`，`RedisMessageListenerContainer` 订阅→`PushDispatcher`→本地 `NotificationSessionRegistry`；多实例各订各投本地 session）；
  `@Profile("test")` 用 `LocalPushPublisher`。消息 type=notification（data: id/title/content/notificationType/linkUrl/createdAt 字符串；unreadCount）、unread、connected、pong。
  前端 `stores/notifications.ts`：start() 拉 unread/recent + 连 WS；收到信封更新；断线指数退避重连（5s 起，max 30s，重连取当前内存 AccessToken）；25s 心跳 ping；stop/reset 清资源。`components/NotificationBell.vue`：el-badge 未读（>99→99+，0 隐藏）、popover 最近 10 条、全部已读、设置、查看全部、点条目已读+linkUrl跳转/兜底 /ops/notification；AppHeader 挂载 start、退出 reset。
  真实验收：目标用户 WS 连接→send→收到 notification unreadCount=1→read→收到 unread 0；无 token/非法 token curl 握手 401、WS 客户端未 open；偏好关闭 SITE 时 skipped。后端集成用 `RANDOM_PORT` 真 WebSocket 覆盖。
- 轻量调度：`JobScheduler` 单守护线程 ScheduledExecutorService 每 `platform.message.poll-interval-ms`(默认 30s) 扫 sys_job（status=1）：缺 next_run_at 只计算不立刻执行；到期先推进 next_run 再执行；跨租户扫描 `@InterceptorIgnore` + 每次显式 `TenantContext.Snapshot`；`platform.message.scheduler-enabled` / `JOB_SCHEDULER_ENABLED` 可配，test 关闭。
  handler 白名单 `JobHandlerRegistry`（`system.heartbeat` 成功；`system.flaky` attempt1 失败/attempt≥2 成功），不反射任意 bean。
  接口：`GET /ops/jobs`、`GET /ops/jobs/{id}`、`POST /ops/jobs`、`PUT /ops/jobs/{id}`、`DELETE /ops/jobs/{id}`、`POST /ops/jobs/{id}/execute`、`GET /ops/jobs/logs`（jobId/success 过滤分页）、`POST /ops/jobs/logs/{logId}/retry`（仅 success=0，`attempt=原+1`、`retry_of`、`trigger_type=RETRY`）；权限 `ops:job:list/create/update/delete/execute/log`。
  自动重试：job.retry_count 0~5（`retry_interval_seconds` 0~3600）失败后本次触发内重试到 retry_count+1；每次尝试独立 `sys_job_log`（success/message≤2000/duration/start_at/end_at/attempt/trigger_type）；每次更新 job.last_run_at；create/update 校验注册 handler + Spring Cron 6 段。
  V7 种子任务 id=1 系统心跳（启用，03:00）、id=2 失败重试演练（status=0 手动，system.flaky，retry_count=0）；真实 E2E：触发 id=2→log fail attempt1→日志列表查到→retry log→success attempt2→两条记录（evidence.job）。
- 前端 ops 页：`views/ops/file/index.vue`（标签 文件/回收站、统计、上传弹窗 FileUpload、下载/缩略图/删除/恢复/彻底删、v-auth）、`views/ops/notification/index.vue`（admin 列表筛选 + 发送弹窗 + 标记已读）、
  `views/ops/template/index.vue`（CRUD + 筛选）、`views/ops/job/index.vue`（CRUD + 手动执行确认 + 日志弹窗 + 失败日志重试 + 分页）、`views/ops/notification-settings/index.vue`（3×3 开关 + 保存 + 错误重试、字典标签）。
  另有 `api/files.ts`、`api/message.ts`、`types/ops.ts`、`utils/download.ts`（saveBlob/timestampForFile）、`api/system.ts` 加 exportAuditLogs/exportLoginLogs、audit/loginlog 页加导出按钮；`UploadPlaceholder.vue` 删除，user 表单头像接真实 FileUpload（form.avatar 传文件 id）。
- WS 备注：长连接握手时鉴权，登出后的旧连接不会主动踢（新连接/重连会被 401 拒）；单实例调度无分布式锁（多实例 Cron 可能重复，Stage13/14 再加固）；Email/SMS 为 Mock。

### 测试与验收证据

- 后端新增 **14**：`Stage7FileAndExportIntegrationTests` 8（分片/续传/秒传/缺片 400/坏类型大小 MIME 坏 chunk；直传预签名+确认+sha 不符；签名下载有效/篡改/过期；PNG 缩略图+尺寸/非图 400；回收站软删恢复 purge；审计/登录导出脱敏 XLSX；仅 list 权限可查但 export 403）；
  `Stage7MessageJobWebSocketIntegrationTests` 6（WS 推送/未读/已读/全部已读；无/坏/黑名单 token 握手拒；模板渲染+偏好 9 组合+跳过+恢复；受限用户 inbox 可读但 send/jobs/templates 403；手动失败→日志→重试成功→成功日志不可重试；自动重试 retryCount=1 + 心跳 + 未知 handler/坏 Cron 400）。
  → **71 tests（57 基线 + 14）/0 failures/0 errors**（`mvn -B -ntp spotless:check test`）。
- 前端新增 **9**（→ **11 files / 57 tests**，48 基线）：`FileUpload.spec.ts` 4（秒传、多分片+进度+complete、按 progress 跳过已上传分片续传、非法类型/超大本地拒）、`NotificationBell.spec.ts` 2（API 未读徽标+WS 信封更新+0 隐藏；全部已读清徽标）、`NotificationSettings.spec.ts` 3（字典 3×2 矩阵、切换开关保存全量矩阵、失败重试）；`pnpm lint`/`format:check`/`build` 通过。
- 真实 E2E（`/tmp/s7-e2e-acceptance.cjs` 临时脚本；RID `15K7RR`）：`docs/evidence/stage7/e2e-summary.json` **58/58 PASS**（含 7 项 required + 前置/extra）；UI Playwright `/tmp/s7-ui-smoke.cjs`：`ui-summary.json` **13/13 PASS**，截图 `01-bell-popover.png` … `08-notification-settings.png`（铃铛浮层/通知页/文件页/上传后/模板/任务/任务日志/通知设置）。
- E 七项对应：① 105 MiB 21 片（8 片后断点→progress [1..8]→续传余 13 片→complete SUCCESS→同 sha instant 同 fileId→下载 sha 一致）② exe/3GiB/坏 MIME/坏 chunk 400 ③ 下载 TTL5s→200；篡改 sig 403；过期 403 ④ 新用户 WebSocket 收到 notification（unread 1）→read→unread push 0→接口 0 ⑤ 无 token/坏 token 握手 401、WS 未 open ⑥ job id2 execute→fail attempt1→logs 查到→retry→success attempt2→两条 ⑦ config-create 审计脱敏（库里/导出 `***`、无原手机号）→导出 XLSX 200 attachment 可解析 34 行含本次。**总体 PASS；FAIL 最小修复清单：无。**
- 验收中发现并修复的真实问题：`PushMessage.createdAt` 用 `LocalDateTime` 经 Jackson 3 序列化为空格格式，Redis 监听 `JsonMapper.readValue` 反序列化失败被 `PushDispatcher` 丢弃 → 改为已格式化 `String`（`NotificationService.TIME_FORMAT`）后推送到 WS 成功；前端 `MultipartInitResponse.chunkSize` 实际是 Long→String，类型改 `LongValue` 并 `Number(...)` 归一；其余为验收脚本断言修正（epoch 秒过期边界、PNG 秒传分支、xlsx helper）。
- 文档：`docs/stage7-acceptance.md`、`docs/permission-matrix.md`、`docs/STATE.md`、`README.md`、`frontend/README.md` 已更新。

### 关键文件（Stage 7）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V7__audit_file_message_job.sql`
- 审计导出：`module-iam/.../iam/admin/service/LogExcelExporter.java`、`AuditLogQueryService.java`、`LoginLogQueryService.java`、`admin/controller/AuditLogAdminController.java`、`LoginLogAdminController.java`
- 文件：`module-file/src/main/java/com/enterprise/platform/file/**`（config/entity/mapper/dto/service/storage/controller，`FileStorage/MinioFileStorage/MemoryFileStorage/FileUploadService/FileQueryService/FileUrlSigner`）
- 消息：`module-message/src/main/java/com/enterprise/platform/message/**`（config/entity/mapper/dto/service/notification/ws/job/controller，`NotificationService/NotificationPreferenceService/NotificationTemplateService/JobService/JobScheduler/Notifier/EmailNotifier/SmsNotifier/NotificationWebSocketHandler/JwtHandshakeInterceptor/RedisPushPublisher/RedisPushConfig`）
- IAM 跨模块服务：`module-iam/.../iam/rbac/service/UserDirectoryService.java`；`SecurityConfig` 仅新增 permitAll `/files/signed-download`、`/ws/**`。
- 测试：`backend/admin-api/src/test/java/.../Stage7FileAndExportIntegrationTests.java`、`Stage7MessageJobWebSocketIntegrationTests.java`；`test-schema.sql`、`application-test.yml`
- 前端：`frontend/src/components/{FileUpload,NotificationBell}.vue`、`components/__tests__/{FileUpload,NotificationBell}.spec.ts`、`stores/notifications.ts`；
  `views/ops/{file,notification,template,job,notification-settings}/index.vue`（+`notification-settings/__tests__`）；`api/{files,message}.ts`、`types/ops.ts`、`utils/download.ts`；`AppHeader.vue`、`api/system.ts`、audit/loginlog 页、user 页、`vite.config.ts`（/ws 代理）。
- 证据：`docs/evidence/stage7/`（`e2e-summary.json`、`ui-summary.json`、`audit-export-15K7RR.xlsx`、`login-export-15K7RR.xlsx`、8 张 PNG）；`docs/stage7-acceptance.md`。

### 本地验收残留（仅 data / 未手改 schema；后端 8080 与 Vite 5173 已停）

- Flyway v7；`sys_permission` 125 / 有效菜单 131 / role1 权限 125、菜单 131。
- 文件：`sys_file` 5 行 = 有效 4（`s7-ui-small.txt`、`s7e2e-big-15k7rr.txt` 105 MiB、`s7e2e-direct-15k7rr.txt`、`s7e2e-photo-15inry.png`）+ 1 ABORTED（`s7e2e-big-15he20.txt`，失败轮次初始化，已 abort）；`sys_file_upload` 16 行（15 COMPLETED + 1 ABORTED）。
  验收后已用 API DELETE+purge 清理 8 个失败轮次文件（含 3 个早期 105 MiB 大对象）与旧 UI 上传副本；对象存储只保留上述有效对象（Silo `enterprise-files` bucket）。
- 用户：`s7e2e_*` 验收用户 5 个（`s7e2e_15k7rr` 为最终第 4 项接收用户；其余为早期失败轮次）；`sys_notification` 8、`sys_notification_preference` 4、模板 2 种子、任务 2 种子、`sys_job_log` 8（E2E 触发失败/重试等）、`sys_config` `s7e2e_*` 4 条（脱敏导出验证）。
- 审计/登录日志新增若干验收行（module=system 的 config-create、file-delete/purge、file-upload init/complete、template/job 操作等）；登录日志新增 admin + s7e2e 用户记录；Redis `auth:*` 验收后清理。
- 早期失败轮次产生的文件/证据已清理，最终 `e2e-summary.json` / `ui-summary.json` 对应上述残留；未手工改库（只 Flyway V7 + API 写数据）。

## Stage 6 交付记录

### 结论

- 功能：补齐字典类型/字典数据/参数配置/审计日志/登录日志后端接口（`@PreAuthorize` + tenant 归属）；`/system/users` **list()** 接入 `@DataScope`；8 个真实管理页面与 8 个通用组件（ProTable/SearchForm/EditDialog/DictSelect/DictTag/PermissionTreeSelect/ConfirmDelete/UploadPlaceholder）；前端用户页支持部门/角色/状态筛选、用户绑定角色、重置密码、启禁用、批量删除。
- **验收：PASS（A–E 八项全部通过）；FAIL 最小修复清单：无。** 真实 MySQL+Redis + Playwright 五个脚本共 **62/62 checks**；另有初始化阶段五类数据范围 API 断言 12 项全部通过。报告：[`docs/stage6-acceptance.md`](./docs/stage6-acceptance.md)；原始结果/截图：`docs/evidence/stage6/`。
- 门禁：后端 `mvn -B -ntp spotless:check test` → **57 tests / 0 failures / 0 errors / BUILD SUCCESS**（52 基线 + Stage6 5 条）；前端 `pnpm test` → **8 files / 48 tests passed**，`pnpm lint` / `pnpm format:check` / `pnpm build` 通过。

### Flyway V6 与权限点（真实 MySQL 已应用，V1–V5 未改）

`backend/admin-api/src/main/resources/db/migration/V6__admin_pages_rbac.sql`：
- 新权限点 `system:dictdata:list`(5119)、`create`(5120)、`update`(5121)、`delete`(5122)，模块 system/resource dictdata/action list|create|update|delete；
- 新 F 菜单 1126「字典项新增」、1127「字典项修改」、1128「字典项删除」（父 1030 字典管理），并授 `SUPER_ADMIN`（role_id=1，关系 id 119–122 / 126–128）。
- 辅助字典种子：type 11 `log_result`（成功/失败）、type 12 `yes_no`（是/否），data 34–37；DictSelect/DictTag 的状态/结果标签都走接口。
- 应用后真实库：`sys_permission` 122、`sys_menu` 128、role1 授权 122/128；Flyway `version=6 success=1`（启动日志 `Successfully validated 6 migrations`，`Current version ...: 6`）。V4 已有 `system:dict:*`/`config:*`/`audit:list`/`loginlog:list` 权限点与四个页面的菜单（含 componentPath）直接复用，未重复造码。
- `docs/permission-matrix.md` 已同步到 122 权限点 / 128 菜单 / system 43，新增字典数据能力、接口表与 Stage 6 数据范围边界。

### 后端新增接口（全部 Result 包装；Long id 仍为字符串；PageResult={list,total,page,size}）

| 资源 | 接口（方法/路径） | 权限点 / 说明 |
| --- | --- | --- |
| 字典类型 | `GET /system/dicts/types`（page/size/keyword/status/sortBy/sortOrder）；`GET /system/dicts/types/{id}`；`POST`；`PUT /types/{id}`；`DELETE /types/{id}` | `system:dict:list/create/update/delete`；新增/更新用 `TypeSaveRequest`（dictName、dictType、status、remark），有据可依的 dictType 格式与唯一约束；存在字典数据时禁改 dictType/禁删类型；`@AuditLog` |
| 字典数据 | `GET /system/dicts/data`（dictType/keyword/status + page/size/sortBy/sortOrder）；`GET/PUT/DELETE /data/{id}`；`POST /data`；`GET /system/dicts/options/{dictType}` | 数据 CRUD 用 `system:dictdata:list/create/update/delete`；options 只返回 status=1 且按 sort_no（供 DictSelect）；`@AuditLog` |
| 参数配置 | `GET /system/configs`（keyword/isSystem + page/size/sortBy/sortOrder）；`GET/PUT/DELETE /configs/{id}`；`POST` | `system:config:list/create/update/delete`；configKey 唯一 + 格式校验；`@AuditLog` |
| 审计日志 | `GET /system/audit-logs`（page/size + module/username/userId/success/startTime/endTime + sortBy/sortOrder；只读） | `system:audit:list`；时间 `yyyy-MM-dd HH:mm:ss`；排序白名单（createdAt/durationMs/id/username/module/userId）；租户过滤 |
| 登录日志 | `GET /system/login-logs`（page/size + username/userId/success/loginType/startTime/endTime + sortBy/sortOrder；只读） | `system:loginlog:list`；排序白名单；租户过滤 |

实现：`module-iam/.../iam/admin/{entity,mapper,dto,service,controller}`，`IamMapperConfig` 新增 `iam.admin.mapper` 扫描。
- 字典：`DictAdminService`（listTypes/getType/create/update/delete、listData/getData/create/update/delete、options）；
- 参数：`ConfigAdminService`；日志：`AuditLogQueryService`、`LoginLogQueryService`；公共 `AdminQuerySupport`（tenant/page clamp 1..100/sort 白名单/时间解析）。
- 错误：重复码/值/键、字典数据保护、字典类型不存在等返回标准 `{code,message,data,traceId}`（400/404）；分页大小上限 100，非法排序回落默认列。
- 审计读接口不写 `@AuditLog`（避免递归）；写接口加 `@AuditLog(module="system", action=..., resource=sys_*)`，为审计日志页提供真实数据。

### `/system/users` 接入 `@DataScope`（仅此管理列表）

- `UserAdminService.list()` 加 `@DataScope`，构造 `QueryWrapper`（`tenant_id=当前`，`orderByAsc(id)`）后调用 `DataScopeCriteria.apply(wrapper)`：
  - ALL 无条件；DEPT `dept_id=当前用户dept_id`；DEPT_AND_CHILDREN 子树 dept ids `IN`；CUSTOM `sys_role_dept` 并集 `IN`；SELF 沿用 `created_by=当前用户`；空范围 `1=0`。
  - 仍先由 TenantLineInnerInterceptor 追加 tenant 条件；`GET /system/users/{id}` 及用户写接口、部门/角色/菜单/字典/参数/日志列表**不**加 `@DataScope`，只保留 `@PreAuthorize` + 显式 tenant 归属。
- 真实 MySQL 验收（同一批用户/同批数据清理后重测，`/tmp/s6-scope-final.json`）：**ALL=21、DEPT=4、DEPT_AND_CHILDREN=5、SELF=1、CUSTOM=2**；前端 CHILD 用户登录 `/system/user` 看到 8 个用户（清理前含 batch 测试用户）、DEPT 用户看到 7 个（各自与实时 `/system/users` API 结果一致），换角色后列表不同。`Stage6AdminApiIntegrationTests` 覆盖同样断言。
- 前端用户页标题处标注仅本列表受 `@DataScope` 约束；dept/role 名称映射若缺 `system:dept:list`/`system:role:list` 会回退显示 ID，不绕过权限。

### 通用组件清单（`frontend/src/components`）

| 组件 | 能力 |
| --- | --- |
| `ProTable.vue` | 统一表格：`load(query)` 分页（`el-pagination` 总数字/每页数/跳页）、列头 `sort-change`→`sortBy/sortOrder`、列显示设置（内联面板 + checkbox）、密度（small/default/large）、多选（`v-model:selection`）、loading 遮罩/首次骨架屏、空状态 `el-empty`、错误状态+重试、删除末页自动回退；`expose search/reload/clearSelection/getSelection` |
| `SearchForm.vue` | 条件区：默认字段 + `#advanced` 折叠区（展开/收起）、查询（native submit）/重置、loading；`#advanced` 不存在时不显示折叠按钮 |
| `EditDialog.vue` | 新增/编辑弹窗：标题/宽度/确认取消、提交 loading、提交中禁止关闭、`destroy-on-close`；`#footer` 自带确定按钮 `data-testid=edit-dialog-confirm` |
| `DictSelect.vue` + `stores/dict.ts` | 按 `dictType` 调 `GET /system/dicts/options/{dictType}` 的带缓存下拉（loading/清理）；不硬编码枚举；`invalidate` 在字典增改删后失效缓存 |
| `DictTag.vue` | 用同一字典 options 渲染标签；`listClass/cssClass` 映射 el-tag type；接口加载前安全回退 raw value |
| `PermissionTreeSelect.vue` | `kind=menu|permission|dept` 三种来源（`/system/menus`、`/system/permissions`、`/system/depts`），el-tree checkbox，`v-model` 字符串 ID；权限点按 module 分组（合成 `module:*` 组 id 过滤，不落库）；菜单自动补祖先目录；加载/错误重试/空态；~133/7/128 节点均可用 |
| `ConfirmDelete.vue` | `ElMessageBox.confirm` 二次确认 + 插槽 label；支持 disabled/loading/link/buttonType；批量删除复用 |
| `UploadPlaceholder.vue` | Stage 7 前的禁用上传占位（文案“上传能力将在 Stage 7 接入”）；用于用户弹窗头像字段 |

### 页面（`frontend/src/views/system/*/*.vue`，componentPath 映射自动替换 RoutePlaceholder）

- `user/index.vue`（`system/user/index`，路由 `/system/user`）：getUser 列表（`@DataScope` 结果，客户端关键字/部门子树/角色/状态筛选与分页）；新增/编辑（用户名/密码/昵称/真实姓名/部门/多角色/手机/邮箱/性别/状态/备注/上传占位）；重置密码；启禁用（确认 + 状态回显）；单删 + 勾选批量删除（确认、循环 API、结果提示）；`v-auth` 隐藏无权限按钮。
- `dept/index.vue`（`/system/dept`）：树表格（default-expand-all）、关键字/状态筛选（本地 filterTree）；新增根部门/子部门、编辑、移动（改上级 select，后端递归 path；真实 path 递归验证）；删除保护（子部门/用户）；loading/错误重试/空态。
- `role/index.vue`（`/system/role`）：列表/搜索；新增（默认 dataScope=4 呈现“仅本人”）/编辑/删除；分配弹窗（el-tabs：菜单树 / 权限点树 / 自定义部门树）——读写 menuIds/permissionIds/deptIds；保存后调 `/assign`，提示“相关用户重新登录后菜单/权限生效”。
- `menu/index.vue`（`/system/menu`）：树表格；M/C/F 新增（行内“新增子菜单”按父类型默认 M/C/F）、编辑、删除（子菜单保护）；路由/组件标识/权限码/图标/排序/可见/状态；F 类型权限码必填前端校验；`DictTag` 标注 menu_type/yes_no/user_status。
- `dict/index.vue`（`/system/dict`）：类型 ProTable（关键词/状态/分页/排序）+ 点击「字典项」进入第二级数据 ProTable（dictType/keyword/status 分页排序）；两套 CRUD（类型按钮用 `system:dict:*`，数据按钮用 `system:dictdata:*`）；变更后 `dictStore.invalidate`。
- `config/index.vue`（`/system/config`）：后端分页/排序 ProTable；keyword/isSystem 筛选；新增（校验非法 configKey）/编辑/删除。
- `audit/index.vue`（`/system/audit`）：只读 ProTable；module/username/success 基本筛选 + 高级 userId/时间范围；success DictTag、duration 格式化；分页/排序后端。
- `loginlog/index.vue`（`/system/loginlog`）：只读 ProTable；username/success 基本 + 高级 loginType/时间范围；分页/排序后端。
- 辅助：`frontend/src/types/system.ts`（UserView/Role/RoleDetail/Dept/AdminMenu/Permission/Dict/Config/Audit/LoginLog/查询参数类型）；`frontend/src/api/system.ts`（全部 `/system/*` 调用 + cleanParams）；`frontend/src/utils/{table,format,confirm}.ts`；`types/table.ts`。

### 已补接口缺口清单

- 已补：`/system/dicts/types`、`/system/dicts/data`（含 options）全 CRUD；`/system/configs` 全 CRUD；`/system/audit-logs`、`/system/login-logs` 只读分页筛选；用户列表 `@DataScope`。
- 仍缺（非 Stage 6 范围）：审计/登录日志**导出**（Stage 7）；用户/角色/菜单/部门列表仍为 List 无后端分页（前端客户端筛选分页）；`/system/tenants`、`/system/permissions` 页面 CRUD 未补（V4 权限点种子未动）；`/system/depts` 等无 dataScope；无新 DDL 除 V6。

### 测试与验收证据

- 后端新增 `Stage6AdminApiIntegrationTests` **5**：
  1) `dictTypeAndDataCrudWithFiltersAndOptions`（类型/数据 CRUD、唯一冲突 400、字典数据保护、options 只回启用、按 sortNo 排序）；
  2) `configCrudSupportsPagingSortingAndFilters`（page=1/2&size=2、configKey 升序、keyword/isSystem、更新、重复键/超长值 400、删除后 404）；
  3) `auditAndLoginLogsArePagedFilteredAndTenantScoped`（插入 5 条+异租户审计/4 条+异租户登录日志，module/username/userId/success/时间范围/分页排序、异租户不泄漏、非法时间 400）；
  4) `userListRespectsDataScopeByDepartment`（5 类角色 + 真实 API 创建/登录：DEPT/CHILD/CUSTOM/SELF 结果差异断言）；
  5) `newAdminEndpointsDenyUsersWithoutPermissions`（新四类接口无权限 → 403 标准 Result）。
  结果：**57 tests / 0 failures / 0 errors**（原有 52 全绿）。H2 `test-schema.sql` 新增 `sys_dict_type`/`sys_dict_data` + 种子、字典/参数/日志/新 dictdata 权限与角色授权、204–207 页面菜单（未改生产 V1–V5）。
- 前端新增 **8** 单测：`components/__tests__/ProTable.spec.ts` 6（首载 query/分页翻页/排序映射/列设置隐藏/错误重试/空态），`DictSelect.spec.ts` 2（按 dictType 调接口渲染，缓存与切换类型请求）；原有 40 条（含 v-auth 3、Auth 4、http 10、auth store 10、tabs 5、menuRoutes 8）全绿 → **48 tests / 8 files**。
- 真实浏览器验收（Playwright 1.65 headless Chromium，脚本 `/tmp/s6-e2e-*.cjs` 临时，结果 JSON 归档）：
  - `e2e-a1.json` 11/11：用户页创建/API 字段一致/编辑/重置新密码可登录/禁用→启用/删除/勾选 2 行批量删除（确认“确定删除选中的 2 个用户吗？”、2 删 1 留）/DictSelect 从 `/system/dicts/options/user_status` 取“启用,停用”；
  - `e2e-a2.json` 16/16：部门 3 根/子/移动 path 递归/编辑/删除；角色新增（默认 SELF）/编辑/删除；菜单 M→C→F 创建、F 权限码空校验、编辑、F→C→M 删除；
  - `e2e-a3.json` 22/22：字典类型+数据两级 CRUD/删除、参数 CRUD/非法 key 前端校验、**分页** (page=1&size=10 → 12 条 total；page=2 剩余 `_01,_00`)、**每页数** 20→12 行、**列头排序** asc（首行 _00）/desc（首行 _11）；审计日志列表/模块/用户筛选、空态（暂无数据）、`route.abort()` 断网→错误态+重试恢复、登录日志用户名筛选；
  - `e2e-b.json` 8/8：成员初始菜单（工作台+用户管理）→ 无按钮（新增/批量删除/行编辑/重置/禁用/删除全不可见，rows=10、refresh 可见）→ 管理员角色分配弹窗勾选变更菜单 1007→1034/权限 5006→5033 → 成员重新登录后侧栏“工作台+参数管理”、/auth/me permissions 一致、新授权 `/system/config` 可打开 → CHILD 与 DEPT 用户 UI 用户列表与实时 API 一致（清理前 8 vs 7，包含目标 a1 与否）；
  - `e2e-c.json` 5/5：用户页部门（含子树）筛选、角色筛选、状态 DictSelect 筛选、用户弹窗选部门+角色 → 落库 deptId/roleIds 正确（补充验证）。
  - 合计 **62/62**；截图见 `docs/evidence/stage6/01..12-*.png`；`summary.json` 汇总；`scope-final.json` 为最终五范围 API 结果（21/4/5/1/2）。
- 验收八项对应：① 用户/部门/角色/菜单/字典/参数 CRUD + 日志查询（A1/A2/A3），② 分页/每页数/列头（A3 2a–2e），③ 批量二次确认（A1 #3），④ DictSelect 接口（A1 #4 + C 状态筛选 + 代码审计），⑤ 角色菜单重登（B 5-*），⑥ 空态/断网重试（A3 6-*），⑦ 无权限按钮隐藏（B #7），⑧ 用户列表数据范围（setup 12 项 + B 8-* + scope-final）。**总体 PASS；FAIL 最小修复清单：无。**
- 阶段内实际修复：`PermissionTreeSelect` 权限分组节点曾设 `disabled:true` 导致 Element Plus 把子节点一并禁用（改为组不可作为权限保存、隐藏合成 checkbox、emit 时过滤 `module:*`）；`PermissionTreeSelect` 菜单勾选自动补父目录。前端单测 mock 类型参数/`data-testid` 均按实现修正。

### 关键文件（Stage 6）

- 迁移：`backend/admin-api/src/main/resources/db/migration/V6__admin_pages_rbac.sql`
- 后端：`backend/module-iam/src/main/java/com/enterprise/platform/iam/admin/{entity,mapper,dto,service,controller}/*`（Dict/Config/AuditLog/LoginLog）；`iam/config/IamMapperConfig.java`；`iam/rbac/service/UserAdminService.java`（list @DataScope）
- 测试：`backend/admin-api/src/test/java/com/enterprise/platform/admin/Stage6AdminApiIntegrationTests.java`；`backend/admin-api/src/test/resources/test-schema.sql`；前端 `frontend/src/components/__tests__/{ProTable,DictSelect}.spec.ts`
- 前端：`frontend/src/views/system/{user,dept,role,menu,dict,config,audit,loginlog}/index.vue`；`frontend/src/components/{ProTable,SearchForm,EditDialog,DictSelect,DictTag,PermissionTreeSelect,ConfirmDelete,UploadPlaceholder}.vue`；`types/{system,table}.ts`；`api/system.ts`；`stores/dict.ts`；`utils/{table,format,confirm}.ts`
- 文档/证据：`docs/stage6-acceptance.md`；`docs/evidence/stage6/*`（JSON 结果 6 个 + 截图 12 张）；`docs/permission-matrix.md`；`docs/STATE.md`；`README.md`；`frontend/README.md`

### 本地验收残留（仅 data / 未手改 schema；后端与 Vite 验收后停止）

- 核心验收数据：`S6E2E_P0V8GQI_{MEMBER,SCOPE_DEPT,SCOPE_CHILD,SCOPE_SELF,SCOPE_CUSTOM}` 角色 5 个、相关用户 9 个（成员 1 + 四范围用户 4 + 目标 4）、`S6E2E-*` 部门 3 个（A/A1/B）；`s6page_p0v8gqi_00..11` 参数配置 12 条；审计日志 `module=system` 24 条 + Stage 2 原有 7 条 `module=test`；`s6%` 登录日志约 26 条。成员角色最终被验收改为授权“工作台 + 参数管理（页面标题参数配置）/config:list”，不再有 user:list（重新运行 B 脚本会先 API 重置基线）。
- 已清理的失败/调试残留：`S6UI-*` 部门（一次失败轮次）与菜单（一次失败轮次）已软删/清理；`s6ui_debug_p0v8gqi` 参数；setup 的 3 个未使用 `s6batch_*` 用户；成功脚本的 S6UI 用户/角色/字典/参数等均已删除（逻辑删除行仍在表内，API/列表不可见）。`auth:*` Redis 键在收尾时清理。
- 未变更 schema：V1–V5 未改，V6 通过 Flyway 应用成功（version=6 success=1）；没有手改表结构；`mvn install -DskipTests` 重新打包 jar 以启动（现场验收阶段）；后端/前端 8080/5173 验收后停止。
- 无关旧残留：Stage4 的 `S4RT-*`、Stage5 的 `S5RT_*` 数据保留。

## Stage 5 交付记录

### 结论

- 功能：axios 请求层（Result 解包 / 后端 message 统一提示 / 网络与超时错误 / 401 单飞 Refresh 后重试一次 / 刷新失败清态跳登录）、Pinia auth store（Access 仅内存、Refresh 仅 sessionStorage）、路由守卫与动态路由、`v-auth` + `<Auth>`、登录页（tenantCode 默认 default 可折叠）、Layout（多级折叠菜单/顶栏/用户与退出/主题/暗黑/面包屑/多标签 keep-alive）、工作台占位、403/404/500、暗黑模式/主题色、轻量 i18n zh-CN/en、通用 `RoutePlaceholder`、Vitest 40 条。
- **验收：PASS（1–8 全部通过）；FAIL 最小修复清单：无。** 真实后端（MySQL+Redis）+ 无头浏览器 E2E **23/23 checks**，布局折叠专项通过；完整报告见 [`docs/stage5-acceptance.md`](./docs/stage5-acceptance.md)，原始结果与截图见 `docs/evidence/stage5/`。
- 门禁：`cd frontend && pnpm test` → **6 files / 40 tests passed**；`pnpm lint` → 0 warning/error；`pnpm format:check` → 通过；`pnpm build` → 通过；后端 `mvn -B -ntp spotless:check test` → **52 tests / 0 failures / 0 errors，BUILD SUCCESS**（未改后端代码）。

### 前端目录与职责（Stage 5）

```text
frontend/src/
├── api/http.ts          # axios 单例 baseURL=/api；Result 解包；错误归一 ApiError；401 单飞 refresh；重试一次
├── api/auth.ts          # /auth/captcha|login|refresh|logout|me（含 skipAuth/skipAuthRefresh/silent 开关）
├── api/health.ts        # Stage 0 遗留，工作台健康探测（直接 actuator 未包 Result）
├── stores/auth.ts       # accessToken/refreshToken/user/roles/permissions/menus；login/refresh/loadMe/logout/clearAuth；hasPerm
├── stores/tabs.ts       # 多标签 [path,title]；sessionStorage 持久化/关闭/prune/reset
├── stores/app.ts        # 暗黑/主题色/侧边栏折叠（localStorage ep.ui.prefs）
├── stores/health.ts     # Stage 0 遗留
├── router/index.ts      # 静态白名单路由、Root(Layout)、404 catch-all、守卫、动态安装/重置、会话失效处理
├── router/menuRoutes.ts # 纯函数 menusToRoutes / findFirstRoutePath / joinRoutePath
├── router/viewLoader.ts # import.meta.glob 懒加载 + RoutePlaceholder 兜底
├── layouts/DefaultLayout.vue + layouts/components/{AppSidebar,AppHeader,AppTabs,SidebarMenuItem,menuIcons}.ts
├── views/{login,dashboard,placeholder,error}/…  # LoginView / DashboardView / RoutePlaceholder / 403-404-500
├── components/Auth.vue  # 按钮级权限组件
├── directives/auth.ts   # v-auth（单码或 any-of 数组；display:none + data-auth-hidden）
├── i18n/                # index.ts + zh-CN.ts + en.ts
├── types/{api,auth}.ts  # Result/PageResult；AuthDtos 镜像（Long=string）
├── utils/{storage,notify,redirect,theme}.ts
└── **/__tests__/*.spec.ts + test/setup.ts（6 files / 40 tests）
```

### 请求层与 Token 策略（实测）

- `baseURL=/api`；请求拦截器只从 Pinia adapter 取 Access 注入 `Authorization: Bearer …`；`api/http.ts` 不 import store/router（`setAuthAdapter` 由 `main.ts` 注入），避免循环依赖，便于单测。
- 成功响应统一解包 `Result{code,message,data,traceId}`：`code===0` 返回 `data`；非 0 抛 `ApiError(message=后端 message, code, httpStatus, traceId)` 并统一 `ElMessage` 提示（`silent` 可让登录页内联展示）。HTTP 错误优先用后端 `Result.message`；无响应→网络异常/超时文案；`ErrorCode=1000` 等业务码不按 HTTP status 假设。
- **401**：`config._retry` 防重试循环；并发 401 共享唯一 `refreshInFlight`；若在途期间别的请求已把 token 换新则直接重试；刷新成功后重试原请求**一次**；刷新失败 / 重试仍 401 → 适配器 `onAuthFailure` → 清 auth + 移除动态路由 + 清标签 + `router.replace('/login?reason=expired&redirect=原路径')`。401 刷新成功不弹错。
- **Access 仅内存（Pinia）**，`Authorization` 不落任何 Web Storage；**Refresh 仅 sessionStorage `ep.auth.refreshToken`**（禁止 localStorage）；`localStorage` 只有 `ep.ui.prefs`/`ep.ui.locale` 等 UI 偏好；tabs 存 `sessionStorage['ep.ui.tabs']`（仅 path/title）。
- 登录 `POST /auth/login` body `{username,password,uuid,code,tenantCode?}`（captchaUuid/captchaCode 是 action 参数，映射为 uuid/code）；省略/空白 tenantCode 不发送；登录成功 → 存 tokens → `loadMe()` → 路由守卫装载动态路由。
- `logout()` best-effort 调 `/auth/logout`（Bearer + refreshToken）后**总是**清本地；顶栏退出另清动态路由与 tabs 并回 `/login`。
- 刷新流程：`refresh()` 单飞、用旧 refresh 调 `/auth/refresh`、响应（access+refresh+user+permissions）覆盖 state 并写 sessionStorage；失败清空 state。F5：sessionStorage 有 refresh → 守卫 `refresh()` → `loadMe()` → `installDynamicRoutes()` → 重解析当前 URL。

### 动态路由映射规则（`router/menuRoutes.ts`）

- `/auth/me` `menus` 树：`M`（目录）不生成页面路由，只作父路径/面包屑；`C` 每个节点一条 `Root`(Layout) 的子路由；`F` 永不生成路由，归入所属 C 的 `meta.buttons=[{title,perms}]`（递归收集）。无 `routePath` 的 C 跳过。
- `joinRoutePath(parentPath, node.routePath)` 归一化：绝对/相对子路径均支持、重复 `/` 合并、去尾 `/`；路由名 `Menu_{id}`，path 为去掉前导 `/` 的相对路径用于 `router.addRoute('Root', …)`。
- `meta.perms = node.perms || node.permissionCode`（旧字段兼容）；`meta.title/icon/menuId/breadcrumb/componentPath/keepAlive` 来自节点；守卫再校验 `to.meta.perms` 无权限 → `/403`。
- `componentPath` → `import.meta.glob('../views/**/*.vue')`：`../views/{componentPath}.vue` 命中则 `defineAsyncComponent` 懒加载；未命中 → `RoutePlaceholder`（用 `meta.buttons` + `v-auth` 显示该页按钮，并用 `<Auth>` 显示已授权限）；`login/error/placeholder` 被 glob 排除，避免重复打包。
- 守卫顺序：公开白名单 `/login /403 /404 /500`；未登录有 refresh → 恢复；未登录无 refresh → `/login?redirect=…`；已登录但动态路由未装 → loadMe + install + 重解析；`/`(Root) → `findFirstRoutePath`；未知路径（已登录）→ 404；`safeRedirect` 仅接受站内绝对路径（拒绝 `//`、`/login*`）。
- 重置：`resetDynamicRoutes()` 调用每次 `addRoute` 返回的 remover 并清 `dynamicRoutesReady`；每次登录/刷新恢复按最新 `/auth/me` 重建，无菜单/权限硬编码、无前端缓存菜单。`RoutePlaceholder` 会在 Stage 6 逐个被 `views/{componentPath}.vue` 真实页面替换。

### 布局 / 页面 / 主题 / i18n

- `DefaultLayout`: 左侧 `AppSidebar`（el-menu router，递归 `SidebarMenuItem`，M 折叠子菜单，Element Plus 图标按 `menu.icon` 名解析，`visible=0`/F 不进侧栏；折叠 232→64px），顶部 `AppHeader`（折叠按钮、面包屑 `meta.breadcrumb`、用户下拉/退出、暗黑开关、主题色取色、语言下拉），`AppTabs`（标签点击/关闭，至少保留一个，关闭当前跳邻居），内容区 `<router-view>` + `<keep-alive :max="20">`。
- 标签页状态 `sessionStorage['ep.ui.tabs']`；F5 后 store 恢复并 `prune` 掉路由不存在的 tab；当前路由重访时自动补 tab。
- 登录页 `/login`：brand 面板 + 表单；tenantCode 默认值 `default`、可折叠输入；`el-form` 规则与后端 Bean Validation 对齐（username 必填/≤64，password 必填/≤128，code 必填，tenantCode ≤64，纯空白判空）；验证码 `GET /auth/captcha` 点击刷新（base64 canvas，不缓存）；登录失败内联展示后端 message 并刷新验证码；成功后回 `redirect` 或菜单首页。
- 工作台 `dashboard/index`：欢迎语、权限点/角色/可见菜单统计、当前会话信息、后端 health 状态卡（复用 Stage0 health store）；无业务 API 调用，不假定管理列表 dataScope。
- 403/404/500 使用 `ErrorShell`（返回首页；500 可刷新）；`NotFound` catch-all 在 Layout 外。暗黑：`html.dark` + Element Plus dark css vars + `applyTheme()` 在 App.vue watchEffect；主题色 `--el-color-primary` + 派生 light-N/dark-2；`localStorage ep.ui.prefs`。i18n：自写轻量 `t()` + `zh-CN/en` 字典 + Element Plus locale 联动，`ep.ui.locale`。
- `v-auth` 指令（mounted/updated；单码或数组 any-of；无权限 `display:none` + `data-auth-hidden`）与 `<Auth :perm>` 组件（默认 slot / no-perm slot）；在 `main.ts` 全局注册 `app.directive('auth', …)`。

### 测试与验收证据

- 新增 Vitest **40**：`api/__tests__/http.spec.ts` 10（Result 解包、后端 message/silent、401 刷新重试、并发单飞、刷新失败、重试上限、skipAuthRefresh、网络错误、超时）；`stores/__tests__/auth.spec.ts` 10（登录/tenantCode 省略/F5 恢复/刷新失败清态/refresh 单飞/无 token 拒绝/logout 容错/loadMe 失败清态/hasPerm/loadMe）；`tabs.spec.ts` 5；`router/__tests__/menuRoutes.spec.ts` 8；`directives/__tests__/auth.spec.ts` 3；`components/__tests__/Auth.spec.ts` 4。
- 真实 E2E（Playwright 1.65 headless Chromium，临时脚本未提交）23/23 PASS：
  1. admin 登录 → `/dashboard`；权限 118 / 角色 1 / 可见菜单 37；`localStorage` 无令牌、`sessionStorage` 仅 refresh+tabs；Access 在内存。
  2. 受限角色登录 → 顶层菜单 8→2、叶子 30→2，菜单与权限来自 `/auth/me`（3 权限）。
  3. `/system/user`：admin 5 按钮；受限用户只有「新增」（隐藏：修改/删除/重置密码/导出）；`v-auth`/`Auth` 单测 7 条另证。
  4. F5 → 仍在 `/system/user`、标题「用户管理」、标签 `[工作台, 用户管理]` 保留、refresh 轮换。
  5. 短 TTL 后端（env `PLATFORM_SECURITY_JWT_ACCESS_TOKEN_SECONDS=10`）Access 过期 2505ms 后，在页面内发起受保护请求：`/auth/me 401 → /auth/refresh 200 → /auth/me 200`；两次 Authorization 指纹不同；无 error toast；URL/标签未变。
  6. 删除 Redis 3 个 `auth:refresh:*` 后再过期：`/auth/me 401 → /auth/refresh 401` → `/login?reason=expired&redirect=/system/user`，告警「登录已过期，请重新登录」，sessionStorage/tabs 清空，localStorage 无令牌。
  7. 空表单/纯空白被前端拦截且不发请求；后端直连 65 字符 username → 400 `username: username 长度不能超过 64`，空表单 → 标准 Result 400 + traceId；错误验证码 → 400 `验证码错误或已过期` 页面内联展示并刷新验证码。
  8. 前端 40 tests / lint / format:check / build；后端 52 tests 全绿（见上）。
- 额外：暗黑开/关；主题色 `#7c3aed` 写入 `--el-color-primary`；i18n 切 English 后 `Welcome back, 超级管理员` 再切回中文；403/404/500 页面文本与未登录未知路径 `redirect` 守卫；控制台 4 条均为故意触发的 400/401 网络日志，无 pageerror；侧边栏折叠 232→64px（`el-menu--collapse`）、44 图标/7 子菜单，展开后用户管理可见。
- 截图/原始 JSON：`docs/evidence/stage5/`（登录页、admin 工作台、暗黑、受限工作台/管理页、F5 后、Access 刷新后、Refresh 失效登录页、折叠侧栏 + `e2e-results.json`、`layout-results.json`）。

### 关键文件（Stage 5）

- 请求层/API：`frontend/src/api/{http,auth}.ts`；stores：`frontend/src/stores/{auth,tabs,app}.ts`；路由：`frontend/src/router/{index,menuRoutes,viewLoader}.ts`
- 布局/页面：`frontend/src/layouts/DefaultLayout.vue` + `layouts/components/*`；`views/{login,dashboard,placeholder,error}/…`；`components/Auth.vue`；`directives/auth.ts`
- 配置/测试：`frontend/vitest.config.ts`、`frontend/src/test/setup.ts`、`frontend/src/**/__tests__/*.spec.ts`、`frontend/package.json`、`pnpm-lock.yaml`；`.github/workflows/frontend.yml` 加 `pnpm test`
- 文档：`docs/stage5-acceptance.md`、`docs/evidence/stage5/*`

### 本地验收残留（仅 data / 未手改 schema；后端与 Vite 已停）

- MySQL 新增：`S5RT_MY0BT29Y_USERLIST` 角色 1 行（`data_scope=4`，权限 3，菜单 1001/1002/1007/1008）、`s5rt_my0bt29y` 用户 1 行；`sys_login_log` 增加 S5RT 用户 2 条与 admin 3 条（含一条错误验证码失败记录）。未新增/修改表，V1–V5 未改（启动日志 Flyway `Successfully validated 5 migrations`、`Current version ...: 5`）。
- Redis：`auth:refresh:*` / `auth:perm:*` 验收键已清理；admin 无锁定键。Vite 5173 / 后端 8080 验收后停止。
- 本地仍保留 Stage 4 的 `S4RT-*` 残留；与 Stage 5 无关。

## Stage 4 交付记录

### 结论

- 功能：RBAC/组织/菜单 CRUD、租户感知登录、动态菜单双过滤、`@DataScope` 五种数据范围、demo 接口、缓存失效、越权/跨租户测试全套。
- **验收：PASS（1–8 全部通过）；最小修复清单：无。** 详情见下方表格。

### 数据库：Flyway V5（不手改库）

- 新增 `backend/admin-api/src/main/resources/db/migration/V5__rbac_data_scope.sql`，已在 MySQL 成功应用（`flyway_schema_history`
  version 5 success=1；日志 `Successfully applied 1 migration ... now at version v5`）。
  1. 新表 `sys_role_dept(id, tenant_id, role_id, dept_id, 审计列, deleted, version)`，唯一 `(tenant_id, role_id, dept_id)`；
  2. `crm_customer` 增加 `dept_id BIGINT NOT NULL DEFAULT 0` 与 `idx_customer_dept (tenant_id, dept_id, status)`（为 dataScope demo 提供部门列）；
  3. **校正 `sys_role.data_scope` 契约映射为 1 ALL / 2 DEPT / 3 DEPT_AND_CHILDREN / 4 SELF / 5 CUSTOM**
     （V1 DDL 旧注释与 V4 字典旧标签曾将 2/3 对调；V5 同时修正 `sys_dict_data` 的 data_scope=2/3 标签与排序）。
- V1–V4 未修改（保持 Flyway checksum 稳定）；没有手改本地 schema。原有 28 张表与种子保留。
- 多租户登录依赖的唯一约束 `uk_user_tenant_username (tenant_id, username)` 在 V1 已存在，本阶段没有重复添加。

### 多租户登录（Stage 3 遗留已解决）

- `POST /auth/login` 请求新增**可选** `tenantCode`（`String`，<=64）；缺省/空白时使用配置
  `platform.security.default-tenant-code=default`（application.yml）。旧请求体（username/password/uuid/code）仍兼容。
- 先以 `tenant_code` 查 `sys_tenant`：要求 `status=1`、`deleted=0`、`expire_at IS NULL OR expire_at > CURRENT_TIMESTAMP`；
  不存在/停用/过期统一返回 HTTP 400 / code 400 / `租户不存在或已停用`（`ErrorCode.PARAM_ERROR`）。
- 随后按 **`(tenant_id, username)`** 查 `sys_user`（`IamAuthMapper.findUserForLogin`），不再全局按 username 取第一条。
  `AuthUserRow.tenantId` 进入 Access JWT claims 与 `CurrentUser`（`UserPrincipal` 本来就有 tenantId）；同名跨租户由 tenantCode 区分。
- 失败计数/锁定 Redis key 改为租户维度：`auth:login:fail:{tenantId}:{normalizedUsername}`、
  `auth:login:lock:{tenantId}:{normalizedUsername}`；不同租户同名用户互不影响。
- 登录日志缺失租户时也记录已解析的 tenantId（未知用户记 0）；登录成功/失败文案与旧契约一致（错密/未知用户均为 `用户名或密码错误`）。
- H2 测试覆盖：同 username `admin` 同时存在于默认租户与 `s4-tenant`，无 tenantCode 命中 1/1，`tenantCode=s4-tenant` 命中 9002/9001，
  非法 tenantCode → 标准 400。
- `JwtAuthenticationFilter` 每次请求多查一次 `findUserById(tenantId,userId)`：用户不存在或 `status!=1` 时不再认证
  （禁用/删除后旧 Access Token 也拒绝，不必等 JWT 过期）。

### 组织 / 账号 / 角色 / 菜单 / 权限管理接口

前置：管理接口全部在 `module-iam`；方法级 `@PreAuthorize` 使用**种子 `system:*` 权限码**（任务中的 `sys:user:*` 为前缀简称）。
除登录/验证码/刷新/health/docs（及 dev/test 的 `/test/**`）外，其余请求默认需要 Bearer Access Token；401/403 走 Stage 3 标准 Result。
所有按 id 的查询/修改/删除在 service 内显式 `tenant_id` 过滤（BaseMapper 租户插件再叠加）；跨租户 id → 404 `...不存在或无权访问`。

| 资源 | 方法/路径（均 `Result` 包装） | 权限点（@PreAuthorize） |
| --- | --- | --- |
| 部门 | `GET /system/depts`（树，含 path/parentId/children）；`POST /system/depts`；`PUT /system/depts/{id}`；`DELETE /system/depts/{id}` | `system:dept:list/create/update/delete` |
| 用户 | `GET /system/users`；`GET /system/users/{id}`；`POST /system/users`；`PUT /system/users/{id}`；`DELETE /system/users/{id}`；`POST /system/users/{id}/reset-password`；`PUT /system/users/{id}/status` | list；list；create；update；delete；reset；update |
| 角色 | `GET /system/roles`；`GET /system/roles/{id}`（RoleDetail 含 menuIds/permissionIds/deptIds）；`POST /system/roles`；`PUT /system/roles/{id}`；`DELETE /system/roles/{id}`；`PUT /system/roles/{id}/assign`、`/menus`、`/permissions`、`/depts` | list；list；create；update；delete；assign |
| 菜单 | `GET /system/menus`（M/C/F 树）；`POST /system/menus`；`PUT /system/menus/{id}`；`DELETE /system/menus/{id}` | `system:menu:list/create/update/delete` |
| 权限点 | `GET /system/permissions`（可选 `?module=system`） | `system:permission:list` |

关键行为：

- **部门树/物化 path**：根 `path=/id/`，子 `path=父 path + id + "/"`；移动部门时先拒绝移动到自身/子树（400），再递归刷新所有后代 path；
  删除前拒绝“存在子部门”或“部门下存在用户”（HTTP 400 / `ErrorCode.BUSINESS_ERROR` code 1000）。`leader_id/sort_no/phone/email/status` 可改。
- **用户**：创建/重置密码使用 `PasswordEncoder`（BCrypt，入库 `$2a$` 哈希；响应永不含 password/哈希）；可带 `deptId`、`roleIds`、状态、
  昵称、realName、mobile、email、gender、avatar、remark；`PUT` 的 `roleIds` 省略=保持，空列表=清空绑定；`PUT /status` 启禁用
  （不能禁用自己）；`DELETE` 不能删除自己/内置 `admin`（清 user_role + 失效缓存）；`POST reset-password`。
- **角色**：`data_scope` 对应 1–5；POST 缺省 `dataScope` → `4`（SELF，最小）；非法值 400；角色编码同租户唯一；`SUPER_ADMIN` 不可删除；
  更新/删除/分配均进行缓存失效；`assign` 可只传 menuIds / permissionIds / deptIds 中的任意非空列表（null=不变，空列表=清空）。
- **菜单**：支持 M/C/F，`parentId/menuName/menuType/routePath/componentPath/redirect/icon/permissionCode|perms/sortNo/visible/status`；
  父级循环校验；删除前拒绝有子菜单；删除时移除 `sys_role_menu` 关联；`perms` 与 `permissionCode` 都接受（优先 permissionCode），响应两者都返回。
- **关系表替换**：`sys_user_role / sys_role_menu / sys_role_permission / sys_role_dept` 使用 `RbacRelationMapper` 显式 tenant 的
  **硬删除后重插**（`@InterceptorIgnore(tenantLine="true")`），避免 Stage 1 唯一键不含 `deleted` 导致“软删旧关系后无法复用”的冲突。

### 数据权限 `@DataScope`（核心）

**实现选择（2）Mapper 层 Wrapper 注入**（不是全局 SQL 重写拦截器）：

- 定义 `@DataScope`（方法注解）+ `DataScopeType`（ALL/DEPT/DEPT_AND_CHILDREN/SELF/CUSTOM）+ `DataScopeContext`（ThreadLocal）+
  `DataScopeResolver` + `DataScopeAspect`（AOP，解析当前用户有效范围后放入 context，finally 恢复）+ `DataScopeCriteria`（用
  MyBatis-Plus `QueryWrapper` 注入 `dept_id =` / `dept_id IN` / `created_by =` / `1=0` 条件）。
- 选择理由：不写全局 SQL 改写器，显式、可单元测试，避免 JSqlParser 对 alias/join/子查询的歧义；租户条件仍由
  `TenantLineInnerInterceptor` 独立追加，两者叠加无冲突。**`@DataScope` 当前只标注在 demo 服务的 `list()`、`get(id)`、`update(id)`**。
- 规则（以本阶段契约 2/3 顺序为准）：
  - 无启用角色/无有效值 → SELF（最小）；多角色取最宽 `ALL > DEPT_AND_CHILDREN > CUSTOM > DEPT > SELF`。
  - ALL：不追加条件。
  - DEPT：`dept_id = 当前 sys_user.dept_id`。
  - DEPT_AND_CHILDREN：`dept_id IN (SELECT id FROM sys_dept WHERE tenant_id=当前 AND (id=当前部门 OR path LIKE '{当前部门path}%'))`
    实际由 `DeptPathUtils.likePattern(path)` 生成 `path%` 并查子树部门 id 后 IN（`/1/2/` 不会匹配 `/1/20/`）。
  - SELF：`created_by = 当前用户 id`。
  - CUSTOM：当前用户所有启用且 `data_scope='5'` 的 role 在 `sys_role_dept` 的 dept_id 并集 → `dept_id IN (...)`。
  - 空集合/无部门/没有 context：`1 = 0`（拒绝全部，默认最小）。
- **演示接口**（`platform.test.enabled=true` 时才注册，且 `isAuthenticated()` 而非管理权限码；`/test/**` URL 本身仅在开关开启时放行）：
  - `GET /test/data-scope/customers`（`@DataScope` 列表，返回 `crm_customer` 行：id/customerNo/customerName/deptId/ownerId/createdBy/status）
  - `GET /test/data-scope/customers/{id}`、`POST /test/data-scope/customers`（播种，不 scope 过滤；校验 dept 属于本租户，created_by 由当前用户自动填入）、
    `PUT /test/data-scope/customers/{id}`（`@DataScope`，不可见 = 404 `数据不存在或无权访问`，因此越权修改被拒）
  - `DataScopeCustomerEntity` 映射实体/ Mapper 在 admin-api test 包，基于真实 `crm_customer`；不是正式 CRM 业务模块代码。
- 多租户叠加：真实 demo 数据由 API 写入时 tenant_id 由租户插件填入；查询先受租户插件约束；`crm_customer.dept_id` 是 V5 新增。
- **边界**：`/system/users` 等管理列表仍是 `@PreAuthorize` + tenant 归属校验，**未**自动按 dataScope 过滤；demo/按 id 的越权修改已验证，
  不要把 demo 的范围效果直接当作管理列表行为。这一点写入了 `docs/permission-matrix.md` 的边界提醒。

### 动态菜单（`/auth/me`）与角色菜单

- `IamAuthMapper.selectMenus` 现已 `JOIN sys_role r` 并过滤 `r.status=1 AND r.deleted=0`（停用角色不再带出菜单）；
  返回的候选菜单先经 `sys_role_menu` 关联，再由 `MenuService` **继续按当前用户权限码集合过滤**：
  `permission_code == null || permissions.contains(permission_code)`。角色只给菜单行但不给对应 `sys_role_permission` 时，
  该菜单/按钮从 `/auth/me` 消失（Stage4 测试已做负向断言：角色 B 有菜单 201 但无 `system:user:list`，响应不含“用户管理”）。
- 菜单节点新增 `perms`（= `permissionCode` 的别名）；旧 `permissionCode` 字段保留，不破坏 Stage3 `/auth/me` 契约。
  菜单管理树返回完整的 `MenuDtos.MenuNode`（含 redirect/status/perms）。
- 角色菜单分配：`PUT /system/roles/{id}/menus`（或 `/assign`）；权限分配独立走 `/permissions`。`/auth/me` 菜单不缓存（实时查库），
  但角色变更仍会走统一缓存失效。

### 权限缓存失效 / 租户归属 / 安全

- `PermissionService.evictUserPermissions(tenantId,userId)`（Stage 3 已有）保持；新增
  `PermissionService.evictUserPermissionsAfterCommit(tenantId, Collection<Long>)`：在事务 `afterCommit` 逐用户调用前者
  （无事务则立即调用）。角色更新/删除/menus/permissions/depts 分配、用户创建/更新/删除/status（角色绑定）都会触发；
  影响用户来自 `user_role`（在删除角色/更换关联前读取）。`JwtAuthenticationFilter` 每请求用 `PermissionService` 重新取权限，
  所以授权/撤权后下一次请求立即生效（真实 Redis 验收：403 → 授权 → 200 → 撤销 → 403）。
- 管理按 id 查询显式 `tenant_id`；`RbacRelationMapper` 的所有删除/查询 SQL 显式 tenant；租户插件不改 sys_tenant/
  flyway_history，其余表继续自动隔离。登录/数据范围解析在无 TenantContext 时使用显式 tenant 的 IAM 查询（`@InterceptorIgnore`）。
- 403：无权限角色调 `/system/users` → HTTP 403 / code 403 / `{code,message,data:null,traceId}`；未认证 `/system/users` → 401 标准 JSON。
- 无手改密码/令牌日志；Stage 4 无新增审计记录（管理接口未加 `@AuditLog`，留待后续审计阶段）；登录日志继续。
- 移除的仍只是 Stage2 占位 Provider/ContextFilter；Stage3 的 `UserPrincipal`/SecurityContext `/auth/*` 字段/响应未破坏，
  Access JWT claim 仍含 userId/tenantId/jti/permissions/permDigest 等；`JwtAuthenticationFilter` 额外检查用户仍然 active。

### 测试与验收

- 最终测试：`cd backend && export JAVA_HOME=$(/usr/libexec/java_home -v 21) && mvn -B -ntp spotless:check test`
  → **52 tests, 0 failures, 0 errors, 9 test classes**。
  - Stage 2 既有 22：全绿（H2 schema 已扩展，原断言保留；`/placeholder` 仍认证后 200、无 token 401）。
  - Stage 3 既有 10：全绿（admin/default 租户仍可无 tenantCode 登录；旧 `/auth/*` 契约不破）。
  - 新增 `Stage4RbacIntegrationTests` **11**：部门树/移动子树/循环保护/删除保护；用户 BCrypt 创建、重置密码、启禁用旧 token 失效、删除；
    两角色菜单树差异+权限双过滤；无权限 403；五种 dataScope 结果集；越权修改 404+数据不变；跨租户 GET/PUT 404；tenantCode
    默认/显式/非法；Redis 权限缓存失活（授权/撤销）；角色 CRUD 默认 SELF/删除保护；菜单 CRUD + 权限模块查询。
  - 新增 `DataScopeUnitTests` **9**（无 Spring）：代码映射、默认 SELF 与最宽多角色策略、ALL 无条件、DEPT 等值、
    DEPT_AND_CHILDREN 集合、SELF created_by、CUSTOM 集合排序并集、空范围拒绝、path 前缀与边界。
  - **越权相关用例单独列出（3 个）**：`noPermissionRoleGets403StandardResult`（无权限 403）、
    `outOfScopeUpdatesAreRejectedAndDataStaysUnchanged`（非本部门/非本人修改 404 且数据不变）、
    `crossTenantReadAndUpdateAreDenied`（跨租户读/改 404）。
- 真实 MySQL+Redis 验收（2026-12-23，V5 已应用，后端 8080，`S4RT-*` 动态前缀）：
  - 两角色 `/auth/me` 根菜单 A=`[工作台,系统管理]`、B=`[系统管理]`；B 被分配“用户管理”菜单但无对应 `system:user:list` 权限码 → 被过滤；
    A 的“新增”F 节点含 `permissionCode/perms=system:user:create`。F1 PASS。
  - 无权限角色 `GET /system/users` → 403、code 403、`无访问权限`。F2 PASS。
  - 同一批 demo 行（C1 自建/deptA，C2 管理员/deptA，C3 管理员/deptA1，C4 管理员/deptB）分别返回：
    ALL=`C1,C2,C3,C4`；DEPT=`C1,C2`；DEPT_AND_CHILDREN=`C1,C2,C3`；SELF=`C1`；CUSTOM(deptA1+deptB)=`C3,C4`。F3 PASS（5 项）。
  - 跨租户：真实库没有租户管理 API/第二个租户；由 H2 双租户 fixture `crossTenantReadAndUpdateAreDenied` 验证（tenant A token
    对 tenant B user id GET/PUT 均 404，nickname 未变）。F4 证据为集成测试（不失为有效证据）。
  - 越权修改：dept 范围用户改 C4 → 404；self 范围用户改 C2 → 404；C2/C4 名称未变。F5 PASS。
  - 新角色（省略 dataScope）→ dataScope `4`/`本人`，无 `permissionIds`/`menuIds`；该角色用户 demo 只返回 C1。F6 PASS。
  - 测试 F7：**52 tests / 0 failures / 0 errors**；越权用例 3 个单列（见上）。
  - 文档 F8：`docs/permission-matrix.md` 已输出（含 118 权限点模块清单、角色×权限点×数据范围矩阵、数据范围规则、验收对照）。
  - 其余真实验证：`tenantCode` 显式 `default` → 200/tenantId 1；非法 tenantCode → 400 `租户不存在或已停用`；
    Redis 授权失效 hook 在真实 Redis 上 PASS；无 token `/system/users` → 401；platform OpenAPI 含 `/system/users`、`/system/roles/{id}/assign`、
    `/test/data-scope/customers`、`/auth/login`；Swagger UI 200；后端启动无 ERROR；Flyway 正常应用 V5。
- **总评：PASS。最小修复清单：无。**
- 本地验收残留（仅 data，未手改 schema）：MySQL 中 `S4RT-*` 角色 10、用户 10、部门 3、crm_customer 4 行、登录日志（S4RT 用户）10 条；
  这些是 API 创建的验收数据，新建角色默认 SELF 的验证数据也包含其中；`auth:*` Redis 键验收后已清空（admin 未锁定）。
  既有 Stage2/3 残留保留（3 条软删 sys_config、7 条 sys_audit_log、之前登录日志）。

### Stage 4 关键文件

- 迁移：`backend/admin-api/src/main/resources/db/migration/V5__rbac_data_scope.sql`
- 登录改造：`backend/module-iam/.../service/AuthService.java`、`mapper/IamAuthMapper.java`、`security/JwtAuthenticationFilter.java`、`config/SecurityProperties.java`、`application.yml`
- 数据权限：`backend/module-iam/.../datascope/{DataScope,DataScopeType,ResolvedDataScope,DataScopeContext,DataScopePolicy,DeptPathUtils,DataScopeResolver,DataScopeAspect,DataScopeCriteria,DataScopeMapper}.java`
- 管理：`backend/module-iam/.../rbac/{entity,mapper,dto,service,controller}/`；demo：`backend/admin-api/.../test/{DataScopeDemo*,DataScopeCustomer*}.java`
- 测试：`backend/admin-api/src/test/java/com/enterprise/platform/admin/{Stage4RbacIntegrationTests,DataScopeUnitTests}.java`；
  `src/test/resources/{test-schema.sql,application-test.yml}`
- 矩阵：`docs/permission-matrix.md`；本轮还更新 `README.md`、`docs/STATE.md`。

## Stage 3 交付记录（保留）

- Spring Security 7 无状态过滤链、401/403 统一 Result、JwtAuthenticationFilter/UserPrincipal、SecurityContextCurrentUserProvider；
  `/auth/captcha|login|refresh|logout|me`；Access JWT 30min、Refresh 随机 token 7d 存 Redis GETDEL 轮换、登出 jti 黑名单；
  BCrypt + 5 次失败锁 15min + sys_login_log + 5 分钟权限缓存；凭据/ token 日志不落明文。
- Access claims：`sub,userId,tenantId,username,jti,permissions,permDigest,tokenType,iat,exp`；`/auth/me` 的 user/roles/permissions/menus。
- Redis keys Stage 4 更新：`auth:login:fail:{tenantId}:{normalizedUsername}`、`auth:login:lock:{tenantId}:{normalizedUsername}`；
  其余沿用 `auth:captcha:{uuid}`、`auth:refresh:{sha256(raw)}`、`auth:blacklist:{jti}`、`auth:perm:{tenantId}:{userId}`。
- `JWT_SECRET` 在本地 `.env`（未提交）；`.env.example` 有占位；`application.yml` 的 `platform.security.*` 有 TTL/锁定/缓存配置。
- `module-iam` 依赖：security、data-redis、webmvc、validation、springdoc-api、jjwt 0.13.0；`admin-api` 依赖 module-iam。Boot4
  `UserDetailsServiceAutoConfiguration` 已排除。JWT 选择 JJWT（自包含 HMAC，避免 Resource Server/JWK 自动配置）。
- Stage 3 的 10 个认证测试与 Stage2 的 22 个测试继续在 Stage4 全绿；旧 `/auth/login` 请求体不带 tenantCode 仍可用。
- 早期阶段：V1–V4 Flyway、28 张表 + history、V4 默认租户/部门/超管(admin / Admin@123456 BCrypt)/SUPER_ADMIN/125 菜单/118 权限/
  10 类 33 条字典、审计/多租户/自动填充/日志 trace/OpenAPI 等契约保留；`sys_user` 唯一 `(tenant_id, username)` 已存在；
  `sys_tenant` 的 `tenant_code` 种子=`default`（tenantId=1，status=1，expire 2099，deleted=0）。本地 Pre-Stage4 H2 表已被新 schema 扩全。
- 本地基础设施仍为 Homebrew MySQL 26.7.0(3306) + Compose Redis 7(6379)；Compose mysql 容器未启动。旧草稿 stash@{0} 不 pop。
- 仍须记住：修改 `common` 后要先 `mvn -f backend/pom.xml install -DskipTests` 再 `-pl admin-api spring-boot:run`，否则 spring-boot:run
  会使用 ~/.m2 中的旧 common。测试 profile 使用 `application-test.yml` + `test-schema.sql`（H2，Flyway 关闭）；`@ActiveProfiles("test")` 不叠加 dev。
