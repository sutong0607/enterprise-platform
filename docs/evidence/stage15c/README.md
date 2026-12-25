# Stage 15-3 证据索引（演示库与演示数据）

验收报告：[docs/demo-data.md](../../demo-data.md)；逐项门禁：[gates.json](./gates.json)（10/10 PASS）。

| 证据 | 用途 |
| --- | --- |
| `gates.json` | 10 项验收：criterion / status / detail / evidence |
| `backup.json` | 原 `enterprise_platform` 的 mysqldump 路径、大小、sha256、67 表 |
| `prod-row-counts-baseline.tsv` / `prod-row-counts-after.tsv` | 原库 67 表精确 COUNT(*) 操作前后对比（一致） |
| `flyway-history.tsv` / `flyway-v1-v16.log.txt` | demo 库 V1–V16 全 success（16 行 success=1） |
| `demo-counts-after-rebuild.tsv` / `demo-counts-after-second-start.tsv` | 幂等：重建后 vs 第二次启动 SKIP 后，逐行计数一致 |
| `demo-counts-final.tsv` | 最终 demo 库 67 表 exact COUNT(*) |
| `demo-counts-by-tenant.json` | default / xinghe / yunfan 三套范围的分表计数 + 状态/表单版本/通知已读等明细 |
| `api-verification.json` | /auth/me、CRM 数据范围、租户隔离、工作流/表单/报表/计费/通知/KB/Open 的 API 实测 |
| `browser-page-tour.json` | Playwright 真实 UI 登录后 admin 39/39 C 页面可达、placeholder 0、pageerror 0；xinghe_admin CRM 有数据 |
| `dashboard-browser-verification.json` | xinghe_admin 看板 viewer：6 组件 / 3 canvas / 0 error |
| `test-prefix-scan.json` | 4.3MB demo dump 的 `E2E/S1x` 前缀扫描，0 命中 |
| `seed-run-rebuild.log.txt` / `seed-run-skip.log.txt` | 重建与幂等 SKIP 的日志摘录 |
| `backend-tests-summary.txt` / `frontend-tests-summary.txt` / `frontend-gates.txt` | 测试基线 142 / 37 files·157 tests，lint/format/build 通过 |
| `screenshots/*.png` | 平台租户列表、admin CRM、xinghe CRM、xinghe 待办、xinghe 看板（渲染）；共 5 张 |

所有计数均由真实 MySQL `COUNT(*)`（`WHERE deleted=0`）生成；运行时计数（如 `sys_login_log`、`sys_job_log`）会随真实登录与调度继续变化，幂等比较以同一时间点快照为准。
