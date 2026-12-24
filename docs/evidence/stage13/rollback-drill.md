# Stage 13 备份恢复 / 回滚演练记录

- 时间：2026-12-25（Asia/Shanghai）；环境：本地真实 MySQL（26.7.0，含 Stage 1–12 全部数据）+ 运行中的后端 8080。
- 结论：**PASS（7/7 步骤）**。JSON 证据：[`rollback-drill.json`](./rollback-drill.json)。
- 演练性质：全库 `mysqldump` 备份 → API 写入模拟“发布后脏数据”（一个 `S13RBDRILL*` 计费套餐 + 审计行）→ 用备份恢复全库 → 基线行数逐表相等、演练套餐消失、`flyway_schema_history` 仍 13 条/最新版本 13/无失败、应用 `/actuator/health` 与公开 `/auth/captcha` 均 200。
- 备份：`/tmp/s13-rollback-drill-backup.sql.gz`（214902 字节，sha256 `d6024e4d6a8dda10…`）；**未入库**（含平台数据与密码哈希）；保留在 `/tmp` 仅作演练留档。
- 恢复耗时（RTO）：**0.98 秒**（本地 1.5MB 级演练库、66 张表）。

## 演练步骤与结果

| # | 步骤 | 结果 | 关键数据 |
| --- | --- | --- | --- |
| 1 | baseline captured | PASS | flyway=13:13:0; counts={'sys_user': 124, 'sys_audit_log': 1002, 'crm_customer': 193, 'billing_plan': 17, 'billing_subscription': 11, 'sys_job': 10} |
| 2 | mysqldump backup created | PASS |  |
| 3 | simulated release write (bad release) | PASS | planCode=S13RBDRILL1317, Δbilling_plan=+1 |
| 4 | database restore from backup | PASS |  |
| 5 | rollback restores data to baseline (drill plan removed) | PASS | counts={'sys_user': 124, 'sys_audit_log': 1002, 'crm_customer': 193, 'billing_plan': 17, 'billing_subscription': 11, 'sys_job': 10} |
| 6 | Flyway history intact after restore (13 applied, 13 latest, no failure) | PASS | before=13:13:0, after=13:13:0 |
| 7 | application healthy and serving after restore | PASS |  |

## 使用的命令（可复现）

```bash
# 1) 备份（本机 app 账号无 RELOAD/FLUSH_TABLES 权限，故未用 --single-transaction；
#    生产请用 DBA 账号：mysqldump --single-transaction --routines --triggers ...）
mysqldump --skip-lock-tables --no-tablespaces --set-gtid-purged=OFF \
  -h 127.0.0.1 -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" > drill.sql
gzip -9 drill.sql

# 2) 模拟发布写入（API）：登录后 POST /billing/plans {planCode:"S13RBDRILL…"}

# 3) 恢复（app 账号无 SUPER：过滤 SQL_LOG_BIN / GTID_PURGED 会话语句；--binary-mode 处理 LONGBLOB）
gunzip -c drill.sql.gz | grep -vE '^(SET @@SESSION\.SQL_LOG_BIN|SET @MYSQLDUMP_TEMP_LOG_BIN|SET @@GLOBAL\.GTID_PURGED)' \
  | mysql --binary-mode -h 127.0.0.1 -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME"

# 4) 校验
mysql -e "SELECT COUNT(*) total, SUM(success=0) failed FROM flyway_schema_history;"  # 13 / 0
mysql -e "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 1;"  # 13 / 1
curl -fsS http://127.0.0.1:8080/actuator/health   # 200
```

## 说明与限制

- 演练使用本地应用账号（仅 `enterprise_platform.*` 授权，无全局 `RELOAD/FLUSH_TABLES/SUPER`），因此：备份采用 `--skip-lock-tables --no-tablespaces --set-gtid-purged=OFF`（非 `--single-transaction` 的一致性快照；本演练期间无并发写）；恢复前过滤 binlog/GTID 会话语句。生产备份请用 DBA/备份专用账号执行 `--single-transaction --routines --triggers --events`，恢复请走 DBA 通道。
- 恢复会回到备份时刻（RPO=备份点）；发布后的增量写会丢失，审批与 RPO 评估见 `stage13-release-checklist.md` §2/§5。
- 本阶段 **未新增任何 DDL**（V1–V13 冻结，最新为 V13）；回滚应用镜像到 Stage 12 代码时与 V13 schema 完全兼容，无需回退 schema。若为 Stage 14+ 新增迁移，回滚需按清单“代码回滚优先、迁移不兼容再恢复备份”。
