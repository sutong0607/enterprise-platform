# 演示库脚本（Stage 15-3）

本目录只服务于 `enterprise_platform_demo` **演示库**，不修改原 `enterprise_platform` 的数据，也不是 Flyway 的一部分。
业务说明、账号、表计数与验收见 [docs/demo-data.md](../../docs/demo-data.md)。

## 实现方式：方案 1（Spring 启动按开关灌种子）

- 代码：`backend/admin-api/src/main/java/com/enterprise/platform/admin/demo/DemoDataSeeder.java` + `DemoSeedRunner.java`。
- 默认**关闭**：不设 `DEMO_SEED_ENABLED` 时，启动日志只有 `DEMO_SEED_DISABLED`，不做任何写入。
- `DEMO_SEED_ENABLED=true`：`ApplicationRunner` 在 Flyway 完成后执行：
  - 默认租户（id=1）：只灌业务展示数据（CRM/流程/表单/报表/计费/KB/开放平台/通知/日志/配置）；
  - 星河科技 `xinghe`、云帆制造 `yunfan`：新建租户（`TenantAdminService.create`，含初始 admin / TENANT_ADMIN 角色 / 引导工作台）→ 复制默认租户的 164 菜单 / 178 权限（id 偏移）→ 建 18 部门 / 18 用户 / 4 个额外角色 → 灌全套业务数据。
  - 租户已完整（指纹检查）则 `DEMO_SEED_SKIP ... alreadyComplete=true`，**不写任何行**；不完整（半套）会自动 purge 并重建。
- `DEMO_SEED_REBUILD=true`：本次启动强制清理重建。xinghe/yunfan 走 Stage 14 `TenantLifecycleService.purge()`（归档到 `sys_tenant_archive` 后物理删除 tenant 的所有行）；默认租户清本阶段的展示业务表。**只在需要时设一次，完成后去掉此变量**，否则每次重启都会重建。
- 为什么不用纯 `seed-demo.sql`：审批流实例/任务/节点/时间线、表单实例与旧版本绑定、订阅状态机、用量→账单→支付→回调→发票的一致性必须走既有引擎/服务；手写中间表会破坏状态和账本。Seeder 仅对租户/部门/角色/用户/菜单/权限/字典/CRM 等配置与参考数据使用显式 `tenant_id` 的 SQL；所有关键业务数据均通过真实 Service 写入（`WorkflowEngineService`、`FormInstanceService`、`ReportDatasetService`/`ReportDashboardService`、`Billing*Service` + `BillingCallbackService.handle`、`NotificationService`、`Kb*Service`、`Open*Service`）。
- 不新增 DDL（无 V17；V1–V16 冻结未改）；没有删除或修改 `sys_menu` / `sys_permission` 行。

## 准备

1. MySQL 8.4 LTS 可用；本机实测是 Homebrew MySQL 26.7。Redis 7、MinIO 兼容对象存储运行中（发票 PDF 可选）。
2. `.env` 已在仓库根目录（gitignored；从 `.env.example` 复制）。变量：`DB_HOST/PORT/NAME/USER/PASSWORD`、`REDIS_*`、`JWT_SECRET`、`BILLING_CALLBACK_SECRET` 等。
3. 用有权限的 MySQL 管理员账号创建演示库并授权（app 账号没有全局 CREATE DATABASE 权限）：

   ```bash
   mysql -uroot -p < scripts/demo/create-demo-database.sql
   # 或手动：CREATE DATABASE IF NOT EXISTS enterprise_platform_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   #         GRANT ALL PRIVILEGES ON enterprise_platform_demo.* TO 'app'@'localhost';
   ```
4. 构建后端 jar（JDK 21+；本机用 jdk-25，`release 21`）：

   ```bash
   export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home
   mvn -B -ntp -f backend/pom.xml -pl admin-api -am -DskipTests package
   ```

## 首次灌种子 / 正常启动

```bash
# 推荐：脚本默认 DB_NAME=enterprise_platform_demo、DEMO_SEED_ENABLED=true
scripts/demo/run-demo-backend.sh
```

等价手动命令：

```bash
set -a; source .env; set +a
export DB_NAME=enterprise_platform_demo DEMO_SEED_ENABLED=true DEMO_SEED_REBUILD=false
java -jar backend/admin-api/target/admin-api-0.1.0-SNAPSHOT.jar
```

日志（stdout）依次出现：

```
DEMO_SEED_START rebuild=false
DEMO_SEED_PREPARE scope=platform tenantId=1 rebuild=false     # 仅首次/重建
DEMO_SEED_DATA tenantCode=default customers=30 ...            # 每范围一行
DEMO_SEED_SCOPE scope=tenant tenantCode=xinghe tenantId=... adminUsername=xinghe_admin seeded=true
...
DEMO_SEED_DONE rebuild=false
```

之后再以 `DEMO_SEED_ENABLED=true` 重启，应看到三个范围 `DEMO_SEED_SKIP ... alreadyComplete=true` 与 `DEMO_SEED_DONE`；
此时对比所有表 `COUNT(*)` 应与上一次一致（幂等已实测，见 `docs/evidence/stage15c/`）。

验证健康：`curl -s http://127.0.0.1:8080/actuator/health` → `{"status":"UP"}`。

## 重建 / 清空

```bash
# 强制清理并重建（一次即可；完成后不要保留 REBUILD）
scripts/demo/run-demo-backend.sh rebuild
# 或
DEMO_SEED_ENABLED=true DEMO_SEED_REBUILD=true DB_NAME=enterprise_platform_demo \
  java -jar backend/admin-api/target/admin-api-0.1.0-SNAPSHOT.jar
```

- 会影响：`xinghe`/`yunfan` 的租户行及全部 tenant 数据被 purge（`sys_tenant_archive` 追加归档行）；默认租户的展示业务表清零；
- 不会影响：`enterprise_platform`、V1–V16 的 catalog/种子、demo 里的 `sys_menu`/`sys_permission`（默认租户 164/178 保持）；
- 重建后租户 id 会变（雪花 id）；一律使用 tenant_code 登录。
- 彻底清理：停后端；用 DBA 账号执行 `DROP DATABASE enterprise_platform_demo;`（千万不要对 `enterprise_platform` 执行）；或者把 `.env` 的 `DB_NAME` 改回 `enterprise_platform` 后重启即可“离开”演示库。
- 只停止种子：去掉 `DEMO_SEED_ENABLED`（默认 false）重启；演示库保留。

## 备份（操作前的原库）

```bash
set -a; source .env; set +a
BK=/tmp/stage15c-backup-$(date +%Y%m%d-%H%M%S); mkdir -p "$BK"
mysqldump -h"$DB_HOST" -P"$DB_PORT" -u"$DB_USER" -p"$DB_PASSWORD" \
  --skip-lock-tables --no-tablespaces --hex-blob enterprise_platform \
  > "$BK/enterprise_platform.sql"
```

- 本轮备份：`/tmp/stage15c-backup-20261225-214421/enterprise_platform.sql`（1.9MB，67 张表，sha256 记录在 `docs/evidence/stage15c/backup.json`）；**不入 git**。
- 说明：app 账号没有 `RELOAD/FLUSH_TABLES`，所以无法 `--single-transaction` 的 flush 步骤；使用 `--skip-lock-tables`，且备份期间没有对 production 库做任何写入。原库 67 张表的精确 `COUNT(*)` 在操作前后逐表一致（见 `prod-row-counts-baseline.tsv` / `prod-row-counts-after.tsv`）。

## 切换演示库 / 切回

- `.env` 的 `DB_NAME` 当前值维持 `enterprise_platform`（生产/日常库）；做演示时改成 `enterprise_platform_demo` 再重启后端（或 `DB_NAME=enterprise_platform_demo scripts/demo/run-demo-backend.sh`）。
- 页面/前端不需要改动：前端仍然请求同一个 8080；Vite 代理目标 `VITE_API_PROXY_TARGET=http://localhost:8080`。
- **切换后退出重新登录**：Access/Refresh token 与 Redis 权限缓存按用户 id 存，不是跨库通用的。
- 演示账号与登录方式见 `docs/demo-data.md` §3：`admin / Admin@123456`（默认租户，tenantCode 留空），`xinghe_admin`/`yunfan_admin` + `Demo@123456`（tenantCode=xinghe/yunfan）。

## 备注

- 本目录的 `create-demo-database.sql`、`run-demo-backend.sh` 都是可选便捷脚本；核心逻辑在 Java Seeder 中。
- `.env`（密码/密钥）、dump、备份目录不进 git；不要将任何真实凭据写入文档。
- 演示数据为人工编排的虚构业务数据（公司与税号虚构），只用于展示；`Demo@123456` 只用于演示，不能用于生产。
