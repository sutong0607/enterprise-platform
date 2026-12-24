# Stage 11 Report API E2E summary

- RID: `1O0U3F`
- Tag: `S11E1O0U3F`
- Time: 2026-12-24T14:37:20.766Z
- Checks: **131/131 PASS**

| # | Item | Check | Result |
| --- | --- | --- | --- |
| 1 | setup | Flyway current version is 11 success=1 | PASS |
| 2 | setup | six V11 report tables exist | PASS |
| 3 | setup | permissions = 138 and rpt capability permissions = 20 (V4 14 renamed + 6 new) | PASS |
| 4 | setup | effective menus = role1 menus = 149, role1 permissions = 138 | PASS |
| 5 | setup | nine V11 menu nodes exist (designer/viewer + publish/export/rule/run buttons) | PASS |
| 6 | setup | SUPER_ADMIN role holds all 20 rpt permissions | PASS |
| 7 | setup | admin /auth/me carries 20 rpt permissions and report pages | PASS |
| 8 | setup | report datasource is the configured READ-ONLY source (active=report, configured=true) | PASS |
| 9 | setup | backend log identifies the active report datasource | PASS |
| 10 | F1 | dataset created (id/params/fields/timeout/maxRows/cache defaults) | PASS |
| 11 | F1 | dataset detail returns params + fields + empty rules | PASS |
| 12 | F1 | dataset list search finds the dataset | PASS |
| 13 | F1 | parameterised run with default ownerId=1 returns the 2 admin-owned customers | PASS |
| 14 | F1 | result carries columns (label + numeric type), rowCount, maxRows, duration, truncated/cached flags | PASS |
| 15 | F1 | explicit ownerId override (bound NUMBER parameter) returns the 3 sales-A customers | PASS |
| 16 | F1 | missing required parameter namePattern is rejected (400) | PASS |
| 17 | F1 | NUMBER parameter type mismatch is rejected (400) | PASS |
| 18 | F1 | unknown parameter is rejected (400) | PASS |
| 19 | F1 | dataset update persists name/limits/cache | PASS |
| 20 | F1 | audit log records dataset-create / dataset-update | PASS |
| 21 | F1 | tenant ownership: a dataset moved to tenant 2 is a 404 for tenant 1 admin | PASS |
| 22 | F1 | deleted dataset returns 404 | PASS |
| 23 | F1 | no-permission user cannot create a dataset (403) | PASS |
| 24 | F1 | no-permission user cannot test-run a dataset (403) | PASS |
| 25 | F1 | dataset-level controls verified (CRUD, parameter binding, defaults, required/type/unknown, audit, tenant 404) | PASS |
| 26 | F2 | multi-statement / stacked DDL is rejected (semicolon) | PASS |
| 27 | F2 | SQL comment is rejected | PASS |
| 28 | F2 | block comment is rejected | PASS |
| 29 | F2 | DML DELETE is rejected | PASS |
| 30 | F2 | DML UPDATE is rejected | PASS |
| 31 | F2 | UNION is rejected | PASS |
| 32 | F2 | sub-query is rejected | PASS |
| 33 | F2 | sensitive table (sys_user) is denied | PASS |
| 34 | F2 | denied system table (sys_tenant) is denied | PASS |
| 35 | F2 | table outside the prefix whitelist is rejected | PASS |
| 36 | F2 | string interpolation ${} is rejected | PASS |
| 37 | F2 | dangerous function SLEEP is rejected | PASS |
| 38 | F2 | undeclared named parameter is rejected | PASS |
| 39 | F2 | SELECT without FROM is rejected | PASS |
| 40 | F2 | SQL injection payload in a bound parameter returns 0 rows (parameter is never concatenated) | PASS |
| 41 | F2 | the same dataset returns the exact match for a normal parameter value | PASS |
| 42 | F2 | tenant_id predicate is injected for every table: OR 1=1 cannot leak tenant 2 rows | PASS |
| 43 | F2 | tenant 2 fixture is not visible in the dataset result | PASS |
| 44 | F2 | SQL guard rejects DDL/DML, comments, multi statements, sub-queries/UNION, denied tables, interpolation and dangerous functions | PASS |
| 45 | F3 | dataset without rules: admin sees all 7 tenant-1 tagged rows with remark visible | PASS |
| 46 | F3 | three per-role rules saved (ALL/SELF/DEPT) with role names + hidden columns | PASS |
| 47 | F3 | audit log records dataset-rules-save | PASS |
| 48 | F3 | ALL rule (admin role 1): all 7 rows, hidden column remark removed from columns and row keys | PASS |
| 49 | F3 | SELF rule (sales A): only the 3 rows with owner_id=current user; remark hidden | PASS |
| 50 | F3 | DEPT rule (sales B): own department + child department rows (2), remark visible (not hidden for role B) | PASS |
| 51 | F3 | user whose roles match no rule is denied (403) | PASS |
| 52 | F3 | execute-only user cannot read rule configuration (403) | PASS |
| 53 | F3 | CUSTOM rule binds :currentUserId and :userDeptIds (subtree): 2 rows and merged hidden remark | PASS |
| 54 | F3 | changing rules changes the result for the same dataset per role (admin sees 7 with remark) | PASS |
| 55 | F3 | rule referencing an unknown role is rejected (400) | PASS |
| 56 | F3 | SELF rule without rowColumn is rejected (400) | PASS |
| 57 | F3 | CUSTOM rule with stacked SQL is rejected (400) | PASS |
| 58 | F3 | rejected rule saves do not wipe the previously saved rules (transactional replace) | PASS |
| 59 | F3 | empty rules list restores default: execute-permitted user C can now query all 7 rows | PASS |
| 60 | F4 | dashboard created as DRAFT with 5 widgets (METRIC/LINE/BAR/PIE/TABLE) and dataset names | PASS |
| 61 | F4 | widget layout positions/sizes persisted | PASS |
| 62 | F4 | dashboard list search returns widgetCount=5 | PASS |
| 63 | F4 | DRAFT dashboard is not in the browser available list | PASS |
| 64 | F4 | designer ad-hoc preview returns the metric result (COUNT of admin-owned customers) | PASS |
| 65 | F4 | saved dashboard preview: 5 results, no errors, metric matches, line/bars/pie/table data present | PASS |
| 66 | F4 | periodic refresh metadata is stored (refreshSeconds=30) | PASS |
| 67 | F4 | publish changes status to PUBLISHED and sets publishedAt | PASS |
| 68 | F4 | published dashboard appears in the browser list for admin | PASS |
| 69 | F4 | role visibility: viewer (rpt:dashboard:view only) cannot see a dashboard visible to role 1 only | PASS |
| 70 | F4 | viewer gets 403 when role is not in visibleRoleIds | PASS |
| 71 | F4 | viewer without dashboard:create cannot create a dashboard (403) | PASS |
| 72 | F4 | adding viewer role to visibleRoleIds makes the dashboard appear for the viewer | PASS |
| 73 | F4 | viewer (no dataset:execute permission) can view the published dashboard and gets all 5 widget results | PASS |
| 74 | F4 | viewer has no rpt:dataset:execute so cannot test-run datasets directly | PASS |
| 75 | F4 | hot dashboard results are cached: first preview miss, second preview cached=true | PASS |
| 76 | F4 | removing the viewer role hides the dashboard from the viewer again | PASS |
| 77 | F4 | share enabled returns a token and a /report/dashboard/view?share=... path | PASS |
| 78 | F4 | share link lets the viewer see the dashboard even though its role is not visible (login + dashboard permission required) | PASS |
| 79 | F4 | share link without login is rejected (401) | PASS |
| 80 | F4 | disabled share link returns 404 | PASS |
| 81 | F4 | regenerate yields a new share token | PASS |
| 82 | F4 | unpublished dashboard share link returns 404 | PASS |
| 83 | F4 | unpublished dashboard viewer call returns 403 | PASS |
| 84 | F4 | unknown widget type is rejected (400) | PASS |
| 85 | F4 | widget exceeding grid columns is rejected (400) | PASS |
| 86 | F4 | widget referencing a missing dataset is rejected (404) | PASS |
| 87 | F4 | audit log records dashboard-create / publish / share | PASS |
| 88 | F5 | subscription created with a sys_job id and a nextRunAt (cron */5 * * * * *) | PASS |
| 89 | F5 | sys_job row uses invoke_target report.subscription, group REPORT_SUBSCRIPTION, cron, status 1 | PASS |
| 90 | F5 | real JobScheduler triggered the subscription cron within 30s (trigger=SCHEDULE, snapshot SUCCESS) | PASS |
| 91 | F5 | scheduled snapshot contains widgets + real dataset rows + dataSource=report + dashboard name in summary | PASS |
| 92 | F5 | disabling a subscription syncs sys_job: status=0, cron updated, next_run_at cleared (null persisted) | PASS |
| 93 | F5 | Stage 7 notification centre has SITE notifications for exactly the 2 resolved recipient users | PASS |
| 94 | F5 | notification payload: type SYSTEM, channel SITE, title 报表订阅：..., content includes dashboard summary and link | PASS |
| 95 | F5 | scheduler job log records success=1 trigger=SCHEDULE for the report.subscription handler | PASS |
| 96 | F5 | subscription last_status=SUCCESS and last_run_at filled by the scheduler run | PASS |
| 97 | F5 | manual run returns SUCCESS with recipientCount=1 notifiedCount=1 and a snapshotId | PASS |
| 98 | F5 | manual snapshot row: trigger=MANUAL, SUCCESS, 1 recipient / 1 notified; notification added by exactly 1 | PASS |
| 99 | F5 | run history returns both SCHEDULE and MANUAL snapshots (newest first) | PASS |
| 100 | F5 | invalid cron expression is rejected (400) | PASS |
| 101 | F5 | invalid target type is rejected (400) | PASS |
| 102 | F5 | unknown USER recipient is rejected (400) | PASS |
| 103 | F5 | invalid EMAIL recipient is rejected (400) | PASS |
| 104 | F5 | unsupported channel SMS is rejected (400) | PASS |
| 105 | F5 | empty recipient list is rejected (400) | PASS |
| 106 | F5 | dashboard referenced by a subscription cannot be deleted (400) | PASS |
| 107 | F5 | DATASET-target subscription runs with bound params (ownerId filter via noPattern) and sends 1 SITE notification | PASS |
| 108 | F5 | audit log records subscription-create and subscription-run | PASS |
| 109 | F6 | dataset Excel export returns 200 + xlsx content-type + attachment filename | PASS |
| 110 | F6 | Excel data sheet: header labels (客户编号/客户名称/负责人) + 7 data rows in order | PASS |
| 111 | F6 | Excel meta sheet records dataSource=report, rowCount=7, maxRows and dataset name | PASS |
| 112 | F6 | Excel export respects the dataset row policy (7 tagged rows only; other customers excluded) | PASS |
| 113 | F6 | dataset PDF export returns a valid PDF 1.4 document (header, EOF, page/image XObjects, JPEG DCT images) | PASS |
| 114 | F6 | dashboard Excel has one sheet per widget (METRIC/LINE/BAR/PIE/TABLE) plus meta | PASS |
| 115 | F6 | dashboard 客户明细 sheet has the exported table (header 客户编号/客户名称/负责人 + tagged rows) | PASS |
| 116 | F6 | dashboard Excel meta records dashboard name/id, widgetCount=5 | PASS |
| 117 | F6 | dashboard PDF export is a valid PDF with at least one page and DCT image streams | PASS |
| 118 | F6 | export-only role (rpt:export:excel) can export a dataset to Excel | PASS |
| 119 | F6 | export-only role lacks rpt:export:pdf -> PDF export is 403 | PASS |
| 120 | F6 | no-permission user cannot export (403) | PASS |
| 121 | F6 | audit log records export-excel / export-pdf | PASS |
| 122 | F7 | /report/options exposes the active report datasource (report, configured, jdbc url, username) and active is not primary | PASS |
| 123 | F7 | every dataset test-run result reports dataSource=report (independent report pool, not primary) | PASS |
| 124 | F7 | query log line records datasource=report for each execution | PASS |
| 125 | F7 | provider started a separate read-only pool (Hikari report-readonly-pool) and set the MySQL session READ ONLY | PASS |
| 126 | F7 | fallback behaviour (unconfigured -> primary) is covered by the H2 test ReportDataSourceProviderTest; live env uses report | PASS |
| 127 | F8 | statement timeout: a >1s query is cancelled at 1s and returns a 查询超时 400 error | PASS |
| 128 | F8 | timeout protection returns promptly (elapsed < 8s) instead of hanging | PASS |
| 129 | F8 | row limit: maxRows=5 returns exactly 5 rows with truncated=true, rowCount=5, maxRows=5 | PASS |
| 130 | F8 | timeoutSeconds outside 1-60 is rejected at save time (400) | PASS |
| 131 | F8 | maxRows above the configured maximum is rejected at save time (400) | PASS |

## Evidence

```json
{
  "startedAt": "2026-12-24T14:37:05.499Z",
  "datasource": {
    "active": "report",
    "configured": true,
    "url": "jdbc:mysql://127.0.0.1:3306/enterprise_platform?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
    "username": "app"
  },
  "startupLog": {
    "reportDatasourceLine": "2026-12-24T22:32:10.248+08:00 INFO  [] [main] c.e.p.r.s.ReportDataSourceProvider - Report datasource: report (separate read-only pool, url=jdbc:mysql://127.0.0.1:3306/enterprise_platform?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true, user=a***)",
    "migrations": [
      "Migrating schema `enterprise_platform` to version \"11 - report dashboard\""
    ]
  },
  "setup": {
    "flyway": "11:1",
    "permCount": 138,
    "rptPermCount": 20,
    "menuEffective": 149,
    "role1Menu": 149,
    "role1Perm": 138,
    "role1Rpt": 20,
    "rid": "1O0U3F",
    "tag": "S11E1O0U3F"
  },
  "actors": {
    "deptA": "2136108913137725441",
    "deptB": "2136108913200640001",
    "deptBChild": "2136108913246777345",
    "roleA": "2136108913301303297",
    "roleB": "2136108913448103937",
    "roleC": "2136108913573933058",
    "roleViewer": "2136108913691373569",
    "roleExport": "2136108913825591298",
    "roleRecv": "2136108913934643202",
    "roleNoPerm": "2136108913980780545",
    "userA": "2136108914366656514",
    "userB": "2136108914752532481",
    "userC": "2136108915138408450",
    "userViewer": "2136108915536867330",
    "userExport": "2136108915931131906",
    "userNoPerm": "2136108916337979393",
    "userRecv1": "2136108916715466753",
    "userRecv2": "2136108917092954113"
  },
  "customers": {
    "cA1": "2136108921249509377",
    "cA2": "2136108921312423937",
    "cA3": "2136108921371144194",
    "cB1": "2136108921429864449",
    "cB2": "2136108921492779010",
    "cAdm1": "2136108921568276481",
    "cAdm2": "2136108921635385346",
    "count": 7
  },
  "tenantFixture": {
    "id": "990011",
    "tenantId": 2,
    "note": "approval fixture inserted via SQL for tenant predicate test; removed after F2"
  },
  "f3": {
    "admin": 7,
    "self": 3,
    "dept": 2,
    "custom": 2,
    "denied": 403,
    "hidden": {
      "admin": true,
      "self": true,
      "dept": true
    }
  },
  "f4": {
    "dashboardId": "2136108925582225409",
    "expectedMetric": 15,
    "widgets": [
      {
        "type": "METRIC",
        "title": "客户总数",
        "dataset": "S11E1O0U3F 看板指标数据"
      },
      {
        "type": "LINE",
        "title": "客户等级分布",
        "dataset": "S11E1O0U3F 看板图表数据"
      },
      {
        "type": "BAR",
        "title": "等级柱状",
        "dataset": "S11E1O0U3F 看板图表数据"
      },
      {
        "type": "PIE",
        "title": "等级占比",
        "dataset": "S11E1O0U3F 看板图表数据"
      },
      {
        "type": "TABLE",
        "title": "客户明细",
        "dataset": "S11E1O0U3F 行列权限数据集"
      }
    ],
    "shareTokensIssued": 2,
    "cacheFlags": {
      "first": [
        false,
        false,
        true,
        true,
        false
      ],
      "second": [
        true,
        true,
        true,
        true,
        true
      ]
    }
  },
  "f5": {
    "subscriptionId": "2136108928774090753",
    "jobId": "2136108928778285058",
    "cron": "*/5 * * * * *",
    "scheduleSnapshot": [
      "SCHEDULE",
      "SUCCESS",
      "3",
      "3"
    ],
    "notifications": 2,
    "receivers": [
      "2136108916715466753",
      "2136108917092954113"
    ],
    "manual": {
      "snapshotId": "2136108954724249601",
      "status": "SUCCESS",
      "message": "看板《S11E1O0U3F 销售看板》\n· 客户总数：15\n· 客户等级分布：4 行\n· 等级柱状：4 行\n· 等级占比：4 行\n· 客户明细：7 行，共 5 个组件、20 行数据快照",
      "recipientCount": 1,
      "notifiedCount": 1
    },
    "runTriggers": [
      "MANUAL",
      "SCHEDULE"
    ],
    "datasetSubscriptionId": "2136108955676356610",
    "datasetSubscriptionRun": {
      "snapshotId": "2136108955823157250",
      "status": "SUCCESS",
      "message": "数据集《S11E1O0U3F 导出数据集》返回 7 行（上限 1000），列：客户编号、客户名称、负责人",
      "recipientCount": 1,
      "notifiedCount": 1
    }
  },
  "f6": {
    "datasetExcel": {
      "file": "s11-dataset-export-1O0U3F.xlsx",
      "bytes": 4370,
      "rows": 7,
      "header": [
        "客户编号",
        "客户名称",
        "负责人"
      ],
      "meta": {
        "dataset": "S11E1O0U3F 导出数据集",
        "datasetId": "2136108928711176194",
        "dataSource": "report",
        "rowCount": "7",
        "maxRows": "1000",
        "truncated": "false",
        "exportedAt": "2026-12-24 22:37:16",
        "columns": "[客户编号, 客户名称, 负责人]"
      }
    },
    "datasetPdf": {
      "file": "s11-dataset-export-1O0U3F.pdf",
      "bytes": 144618,
      "pages": 2
    },
    "dashboardExcel": {
      "file": "s11-dashboard-export-1O0U3F.xlsx",
      "sheets": [
        "客户总数",
        "客户等级分布",
        "等级柱状",
        "等级占比",
        "客户明细",
        "meta"
      ]
    },
    "dashboardPdf": {
      "file": "s11-dashboard-export-1O0U3F.pdf",
      "bytes": 183621,
      "pages": 2
    },
    "exportOnlyRole": {
      "excel": 200,
      "pdf": 403
    }
  },
  "source": {
    "active": "report",
    "configured": true,
    "url": "jdbc:mysql://127.0.0.1:3306/enterprise_platform?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
    "username": "app",
    "probeConnectionId": 509,
    "queryLogLines": [
      "2026-12-24T22:37:18.151+08:00 INFO  [d8ccec706a9447828e6249c6a2ef1d21] [http-nio-8080-exec-9] c.e.p.r.service.ReportQueryExecutor - report-query datasetId=2136108928711176194 name=S11E1O0U3F 导出数据集 datasource=report cached=false rows=7 truncated=false durationMs=0 timeoutSeconds=15",
      "2026-12-24T22:37:18.320+08:00 INFO  [26c427e69a424da2b628e382b7628c40] [http-nio-8080-exec-4] c.e.p.r.service.ReportQueryExecutor - report-query datasetId=2136108962513072130 name=S11E1O0U3F 数据源探针 datasource=report cached=false rows=1 truncated=false durationMs=0 timeoutSeconds=15"
    ],
    "providerLog": "2026-12-24T22:32:10.248+08:00 INFO  [] [main] c.e.p.r.s.ReportDataSourceProvider - Report datasource: report (separate read-only pool, url=jdbc:mysql://127.0.0.1:3306/enterprise_platform?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true, user=a***)",
    "dbUserConnections": 1
  },
  "f8": {
    "timeout": {
      "elapsedMs": 1037,
      "timeoutSeconds": 1,
      "error": "查询超时（超过 1 秒），请优化 SQL 或增加过滤条件"
    },
    "rowLimit": {
      "rowCount": 5,
      "maxRows": 5,
      "truncated": true
    }
  },
  "checksPassed": 131,
  "residue": {
    "report_dataset": 24,
    "report_access_rule": 0,
    "report_dashboard": 2,
    "report_widget": 10,
    "report_subscription": 4,
    "report_snapshot": 6,
    "reportAudit": 140,
    "subscriptionJobs": 4
  },
  "finish": {
    "at": "2026-12-24T14:37:20.766Z",
    "total": 131,
    "passed": 131
  }
}
```
