# Stage 11 report UI smoke summary

- RID: `1O5WIX`
- Tag: `S11UI1O5WIX`
- Checks: **28/28 PASS**
- Screenshots: 13
- pageerror: 0 · 5xx: 0

| # | Check | Result |
| --- | --- | --- |
| 1 | login: admin logged into the real Web GUI | PASS |
| 2 | dataset page lists E2E datasets | PASS |
| 3 | dataset created through the SQL editor (params + fields) and toast shown | PASS |
| 4 | new dataset appears in the ProTable list | PASS |
| 5 | test-run dialog prefilled the default value from the parameter definition | PASS |
| 6 | test-run rendered rows + dataSource=report + columns | PASS |
| 7 | rules dialog saved role rule (SUPER_ADMIN ALL + hidden column remark) | PASS |
| 8 | hidden column configured in UI disappears from the test-run result (备注 / remark hidden) | PASS |
| 9 | dashboard browse page lists the published E2E dashboard for admin (role-visible) | PASS |
| 10 | drag from the left palette onto the canvas created a widget | PASS |
| 11 | designer canvas holds 5 widgets (TABLE dragged + METRIC/LINE/BAR/PIE added) | PASS |
| 12 | property panel adjusts widget size (w: 3 -> 4) | PASS |
| 13 | unsaved preview dialog shows 5 widget results incl. metric text and ECharts canvases | PASS |
| 14 | designer save created the dashboard with 5 widgets via POST /report/dashboards | PASS |
| 15 | saved widget types include METRIC/LINE/BAR/PIE/TABLE; metric fieldMap/params persisted; width change persisted | PASS |
| 16 | designer publish changed the dashboard to PUBLISHED | PASS |
| 17 | designer share dialog exposes /report/dashboard/view?share=<token> | PASS |
| 18 | viewer page shows the dashboard title, 5 widgets, metric value and ECharts canvases | PASS |
| 19 | metric widget displays a numeric value | PASS |
| 20 | viewer export Excel triggers a real file download (.xlsx) | PASS |
| 21 | published UI dashboard appears in the browse cards with a 查看 button | PASS |
| 22 | subscription created through the configuration dialog | PASS |
| 23 | subscription row lists target dashboard, cron, recipient and channels | PASS |
| 24 | 立即运行 produced a SUCCESS run with notifications for the configured recipient | PASS |
| 25 | run-now success toast reports notified count | PASS |
| 26 | run-history dialog shows the MANUAL SUCCESS snapshot with recipient/notified counts | PASS |
| 27 | no JS pageerror occurred during the UI smoke | PASS |
| 28 | no HTTP 5xx response occurred during the UI smoke | PASS |

## Screenshots

- ui-01-dataset-list.png
- ui-02-dataset-create-dialog.png
- ui-03-dataset-run-dialog.png
- ui-04-dataset-rules-dialog.png
- ui-05-dashboard-list.png
- ui-06-designer-widgets.png
- ui-07-designer-preview-dialog.png
- ui-08-designer-share-dialog.png
- ui-09-dashboard-viewer.png
- ui-10-subscription-list.png
- ui-11-subscription-create-dialog.png
- ui-12-subscription-list-after-create.png
- ui-13-subscription-runs-dialog.png
