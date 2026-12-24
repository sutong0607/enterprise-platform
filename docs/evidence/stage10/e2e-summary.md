# Stage 10 CRM API E2E summary

- RID: `1LTH7O`
- Time: 2026-12-24T13:35:31.800Z
- Checks: **75/75 PASS**

| # | Item | Check | Result |
| --- | --- | --- | --- |
| 1 | setup | Flyway current version is 10 success=1 | PASS |
| 2 | setup | crm_opportunity has V10 columns | PASS |
| 3 | setup | V10 CRM tables exist | PASS |
| 4 | setup | CRM permissions = 22 (18 V4 + 4 V10) | PASS |
| 5 | setup | four new CRM capability permissions exist | PASS |
| 6 | setup | six new CRM menu nodes exist (board/job/import/transfer/stage/approval) | PASS |
| 7 | setup | effective menu = 140 = role1 menu, permissions = 132 | PASS |
| 8 | setup | six new CRM dictionary types are seeded | PASS |
| 9 | setup | admin /auth/me carries 22 crm permissions and board/job menus | PASS |
| 10 | F1 | admin creates customers with derived dept from owner | PASS |
| 11 | F1 | admin creates opportunities with dept derived from owner | PASS |
| 12 | F1 | DEPT scope customer list sees only own department row | PASS |
| 13 | F1 | DEPT scope opportunity list sees only own department row | PASS |
| 14 | F1 | DEPT user cannot read out-of-scope customer/opportunity by id | PASS |
| 15 | F1 | SELF scope customer list sees only rows they created | PASS |
| 16 | F1 | SELF scope opportunity list sees only rows they created | PASS |
| 17 | F1 | SELF user gets 404 reading admin-created rows | PASS |
| 18 | F1 | admin (ALL) sees all three customers and opportunities | PASS |
| 19 | F1 | customer:list-only role can view customers but cannot create or list opportunities | PASS |
| 20 | F1 | user without CRM permissions gets 403 on customer list and create | PASS |
| 21 | F1 | cross-tenant customer row invisible in list and 404 by id | PASS |
| 22 | F2 | customer update persists changed shortName/remark | PASS |
| 23 | F2 | owner change through plain update is rejected (must use assign/transfer) | PASS |
| 24 | F2 | assign changes owner/dept and syncs opportunity owner/dept | PASS |
| 25 | F2 | assign writes a transfer history row (ASSIGN, from ownerA/deptA to ownerB/deptB, reason) | PASS |
| 26 | F2 | transfer records a TRANSFER history row and updates dept | PASS |
| 27 | F2 | batch assign returns successCount=2 and no failures | PASS |
| 28 | F2 | batch delete deletes visible rows and reports missing id as failure | PASS |
| 29 | F2 | customer:list-only user gets 403 on delete | PASS |
| 30 | F2 | contact CRUD under customer; only one primary kept (newest becomes primary) | PASS |
| 31 | F2 | contact of another (visible) customer can be created but cannot be switched | PASS |
| 32 | F2 | follow-up create fills followUser; timeline ordered desc and paged | PASS |
| 33 | F2 | follow-up create updates customer.lastContactAt and detail embeds timeline/contacts | PASS |
| 34 | F2 | follow-up with opportunity syncs nextFollowAt on the opportunity | PASS |
| 35 | F2 | invalid followType is rejected with 400 | PASS |
| 36 | F2 | timeline contains newest-first follow-ups with names | PASS |
| 37 | F2 | audit records for CRM writes (create/update/assign/transfer/batch/contact/followup) exist | PASS |
| 38 | F3 | board groups opportunities by 6 stages with counts and amount sums | PASS |
| 39 | F3 | stage move LEAD→QUALIFIED keeps OPEN and sets default winRate 30 | PASS |
| 40 | F3 | stage move to WON syncs status=WON and winRate=100 | PASS |
| 41 | F3 | stage log rows recorded (LEAD→QUALIFIED, QUALIFIED→WON) with operator | PASS |
| 42 | F3 | terminal WON opportunity cannot change stage (400) | PASS |
| 43 | F3 | creating an opportunity directly in terminal stage is rejected | PASS |
| 44 | F3 | stage change through generic update is rejected (must use stage endpoint) | PASS |
| 45 | F3 | board reflects moved stage counts (LEAD 3, WON 1 with O1 item) | PASS |
| 46 | F3 | advanced filter amountMin/amountMax returns only O2 (20000) | PASS |
| 47 | F3 | sortBy amount desc orders O2(20000), O1(10000), O3(8000), selfOpp(5000) | PASS |
| 48 | F3 | user without crm:opportunity:stage gets 403 on stage move | PASS |
| 49 | F4 | import template downloads as xlsx with 客户名称 header and guide sheet | PASS |
| 50 | F4 | import upload returns an async job (PENDING/RUNNING) with fileName | PASS |
| 51 | F4 | small import job SUCCESS: total 7, processed 7, success 2, failed 5, progress 100 | PASS |
| 52 | F4 | import imported 2 valid customers | PASS |
| 53 | F4 | imported row parsed types/level/source and auto customerNo | PASS |
| 54 | F4 | error detail has 5 rows with row numbers 3..7 and messages | PASS |
| 55 | F4 | error detail exposes fieldName and rawRow summary | PASS |
| 56 | F4 | unparseable xlsx leads to FAILED job with explicit errorMessage | PASS |
| 57 | F4 | missing required header leads to FAILED job (缺少必需列) | PASS |
| 58 | F4 | non-xlsx upload is rejected synchronously with 400 | PASS |
| 59 | F5 | large async import job reaches SUCCESS with 120/120 processed and progress=100 | PASS |
| 60 | F5 | job progress snapshots show async processing state (or at least PENDING/RUNNING→SUCCESS sequence) | PASS |
| 61 | F4 | export job SUCCESS with totalRows == current TAG customer count and progress 100 | PASS |
| 62 | F4 | export download returns xlsx with header + one row per exported customer | PASS |
| 63 | F4 | exported rows contain imported + existing customers | PASS |
| 64 | F4 | customer:list-only user gets 403 on import template, export, jobs and download | PASS |
| 65 | F4 | import-only user can list jobs/template but gets 403 downloading an export file | PASS |
| 66 | F6 | approval submit via formKey+businessKey starts workflow and returns RUNNING | PASS |
| 67 | F6 | opportunity approval fields written back (approvalStatus RUNNING, instance id, discount/contract) | PASS |
| 68 | F6 | workflow instance carries CRM businessType/businessKey, bound form schema and $form condition branch (normal node) | PASS |
| 69 | F6 | FORM_FIELD approver resolved pending task to admin (form field value) | PASS |
| 70 | F6 | approve task writes APPROVED back to CRM approval + opportunity | PASS |
| 71 | F6 | form validation failure returns 400 with 表单校验失败 message and no new approval | PASS |
| 72 | F6 | high discount (35>20) takes the $form.discountRate condition branch (highDiscount node) | PASS |
| 73 | F6 | submitting while an approval is RUNNING is rejected with 400 | PASS |
| 74 | F6 | reject task writes REJECTED back to CRM approval + opportunity; both approvals visible | PASS |
| 75 | F6 | opportunity:list-only user can read approvals but gets 403 submitting one | PASS |

## Evidence

```json
{
  "startedAt": "2026-12-24T13:35:22.980Z",
  "authMe": {
    "customerPerms": 22,
    "hasBoardMenu": true,
    "hasJobMenu": true
  },
  "setup": {
    "flyway": "10:1",
    "permCount": 22,
    "totalPerm": 132,
    "menuEffective": 140,
    "role1Menu": 140,
    "newMenus": [
      "1135:商机看板",
      "1136:任务中心",
      "1137:导入",
      "1138:转移",
      "1139:阶段流转",
      "1140:发起审批"
    ],
    "dictTypes": [
      "crm_customer_source",
      "crm_customer_status",
      "crm_customer_type",
      "crm_follow_type",
      "crm_job_status",
      "crm_opportunity_status"
    ],
    "rid": "1LTH7O"
  },
  "actors": {
    "deptA": "2136093382271725570",
    "deptB": "2136093382347223042",
    "roleIds": {
      "selfRole": "2136093382783430657",
      "deptRole": "2136093382997340161",
      "readRole": "2136093383211249665",
      "oppReadRole": "2136093383399993346",
      "noPermRole": "2136093383509045250"
    },
    "ownerA": "2136093383983001602",
    "ownerB": "2136093384444375041",
    "selfUserId": "2136093384914137089",
    "deptUserId": "2136093385362927617",
    "readUserId": "2136093385803329537",
    "oppReadUserId": "2136093386260508673",
    "noPermUserId": "2136093386709299202",
    "adminId": "1"
  },
  "scope": {
    "deptCustomerTotal": 1,
    "deptOppTotal": 1,
    "selfCustomerTotal": 1,
    "selfOppTotal": 1,
    "adminCustomerTotal": 3
  },
  "crossTenantId": "1798119325980100001",
  "audit": {
    "auditBefore": 51,
    "auditAfter": 68,
    "actions": {
      "customer-create": 15,
      "opportunity-create": 12,
      "customer-update": 6,
      "customer-assign": 3,
      "customer-transfer": 3,
      "customer-batch-assign": 3,
      "customer-batch-delete": 3,
      "contact-create": 9,
      "contact-update": 3,
      "followup-create": 11
    },
    "sample": [
      "customer-create|1|/crm/customers",
      "customer-create|1|/crm/customers",
      "customer-create|1|/crm/customers"
    ]
  },
  "board": {
    "before": {
      "totalCount": 4,
      "totalAmount": 43000,
      "stages": [
        {
          "stage": "LEAD",
          "count": 4,
          "amountSum": 43000
        },
        {
          "stage": "QUALIFIED",
          "count": 0,
          "amountSum": 0
        },
        {
          "stage": "PROPOSAL",
          "count": 0,
          "amountSum": 0
        },
        {
          "stage": "NEGOTIATION",
          "count": 0,
          "amountSum": 0
        },
        {
          "stage": "WON",
          "count": 0,
          "amountSum": 0
        },
        {
          "stage": "LOST",
          "count": 0,
          "amountSum": 0
        }
      ]
    },
    "after": {
      "totalCount": 4,
      "totalAmount": 43000,
      "stages": [
        {
          "stage": "LEAD",
          "count": 3,
          "amountSum": 33000
        },
        {
          "stage": "QUALIFIED",
          "count": 0,
          "amountSum": 0
        },
        {
          "stage": "PROPOSAL",
          "count": 0,
          "amountSum": 0
        },
        {
          "stage": "NEGOTIATION",
          "count": 0,
          "amountSum": 0
        },
        {
          "stage": "WON",
          "count": 1,
          "amountSum": 10000
        },
        {
          "stage": "LOST",
          "count": 0,
          "amountSum": 0
        }
      ]
    }
  },
  "stageFlow": {
    "o1": [
      "LEAD→QUALIFIED→WON"
    ],
    "logs": [
      {
        "from": "LEAD",
        "to": "QUALIFIED",
        "remark": "E2E 阶段推进"
      },
      {
        "from": "QUALIFIED",
        "to": "WON",
        "remark": "E2E 签约赢单"
      }
    ],
    "terminalRejected": "已结束的商机（WON/LOST）不可再变更阶段"
  },
  "import": {
    "job": {
      "id": "2136093399422234626",
      "status": "SUCCESS",
      "totalRows": 7,
      "processedRows": 7,
      "successRows": 2,
      "failedRows": 5,
      "progress": 100
    },
    "errors": [
      {
        "rowNo": 3,
        "fieldName": "客户名称",
        "message": "客户名称不能为空"
      },
      {
        "rowNo": 4,
        "fieldName": "客户编号",
        "message": "客户编号已存在：S101LTH7O-IMP-1"
      },
      {
        "rowNo": 5,
        "fieldName": "邮箱",
        "message": "邮箱格式不正确"
      },
      {
        "rowNo": 6,
        "fieldName": "客户级别",
        "message": "客户级别不合法：X（可选 A/B/C）"
      },
      {
        "rowNo": 7,
        "fieldName": "负责人ID",
        "message": "负责人不存在或未启用：99999999"
      }
    ],
    "snapshots": [
      {
        "status": "RUNNING",
        "progress": 0,
        "processedRows": 0,
        "totalRows": 0,
        "atMs": 9
      },
      {
        "status": "RUNNING",
        "progress": 57,
        "processedRows": 4,
        "totalRows": 7,
        "atMs": 70
      },
      {
        "status": "SUCCESS",
        "progress": 100,
        "processedRows": 7,
        "totalRows": 7,
        "atMs": 102
      }
    ]
  },
  "progress": {
    "snapshots": [
      {
        "status": "RUNNING",
        "progress": 0,
        "processedRows": 0,
        "totalRows": 0,
        "atMs": 13
      },
      {
        "status": "RUNNING",
        "progress": 0,
        "processedRows": 1,
        "totalRows": 120,
        "atMs": 41
      },
      {
        "status": "RUNNING",
        "progress": 1,
        "processedRows": 2,
        "totalRows": 120,
        "atMs": 78
      },
      {
        "status": "RUNNING",
        "progress": 3,
        "processedRows": 4,
        "totalRows": 120,
        "atMs": 108
      },
      {
        "status": "RUNNING",
        "progress": 5,
        "processedRows": 6,
        "totalRows": 120,
        "atMs": 138
      },
      {
        "status": "RUNNING",
        "progress": 6,
        "processedRows": 8,
        "totalRows": 120,
        "atMs": 169
      },
      {
        "status": "RUNNING",
        "progress": 8,
        "processedRows": 10,
        "totalRows": 120,
        "atMs": 199
      },
      {
        "status": "RUNNING",
        "progress": 10,
        "processedRows": 12,
        "totalRows": 120,
        "atMs": 227
      },
      {
        "status": "RUNNING",
        "progress": 11,
        "processedRows": 14,
        "totalRows": 120,
        "atMs": 258
      },
      {
        "status": "RUNNING",
        "progress": 13,
        "processedRows": 16,
        "totalRows": 120,
        "atMs": 286
      },
      {
        "status": "RUNNING",
        "progress": 15,
        "processedRows": 18,
        "totalRows": 120,
        "atMs": 317
      },
      {
        "status": "RUNNING",
        "progress": 15,
        "processedRows": 19,
        "totalRows": 120,
        "atMs": 348
      },
      {
        "status": "RUNNING",
        "progress": 17,
        "processedRows": 21,
        "totalRows": 120,
        "atMs": 378
      },
      {
        "status": "RUNNING",
        "progress": 19,
        "processedRows": 23,
        "totalRows": 120,
        "atMs": 408
      },
      {
        "status": "RUNNING",
        "progress": 20,
        "processedRows": 25,
        "totalRows": 120,
        "atMs": 439
      },
      {
        "status": "RUNNING",
        "progress": 22,
        "processedRows": 27,
        "totalRows": 120,
        "atMs": 475
      },
      {
        "status": "RUNNING",
        "progress": 23,
        "processedRows": 28,
        "totalRows": 120,
        "atMs": 510
      },
      {
        "status": "RUNNING",
        "progress": 25,
        "processedRows": 30,
        "totalRows": 120,
        "atMs": 537
      },
      {
        "status": "RUNNING",
        "progress": 26,
        "processedRows": 32,
        "totalRows": 120,
        "atMs": 567
      },
      {
        "status": "RUNNING",
        "progress": 28,
        "processedRows": 34,
        "totalRows": 120,
        "atMs": 595
      },
      {
        "status": "RUNNING",
        "progress": 30,
        "processedRows": 36,
        "totalRows": 120,
        "atMs": 624
      },
      {
        "status": "RUNNING",
        "progress": 31,
        "processedRows": 38,
        "totalRows": 120,
        "atMs": 654
      },
      {
        "status": "RUNNING",
        "progress": 33,
        "processedRows": 40,
        "totalRows": 120,
        "atMs": 684
      },
      {
        "status": "RUNNING",
        "progress": 35,
        "processedRows": 43,
        "totalRows": 120,
        "atMs": 718
      },
      {
        "status": "RUNNING",
        "progress": 36,
        "processedRows": 44,
        "totalRows": 120,
        "atMs": 749
      },
      {
        "status": "RUNNING",
        "progress": 38,
        "processedRows": 46,
        "totalRows": 120,
        "atMs": 777
      },
      {
        "status": "RUNNING",
        "progress": 40,
        "processedRows": 48,
        "totalRows": 120,
        "atMs": 806
      },
      {
        "status": "RUNNING",
        "progress": 42,
        "processedRows": 51,
        "totalRows": 120,
        "atMs": 835
      },
      {
        "status": "RUNNING",
        "progress": 43,
        "processedRows": 52,
        "totalRows": 120,
        "atMs": 867
      },
      {
        "status": "RUNNING",
        "progress": 45,
        "processedRows": 54,
        "totalRows": 120,
        "atMs": 895
      },
      {
        "status": "RUNNING",
        "progress": 47,
        "processedRows": 57,
        "totalRows": 120,
        "atMs": 925
      },
      {
        "status": "RUNNING",
        "progress": 49,
        "processedRows": 59,
        "totalRows": 120,
        "atMs": 955
      },
      {
        "status": "RUNNING",
        "progress": 50,
        "processedRows": 61,
        "totalRows": 120,
        "atMs": 985
      },
      {
        "status": "RUNNING",
        "progress": 52,
        "processedRows": 63,
        "totalRows": 120,
        "atMs": 1014
      },
      {
        "status": "RUNNING",
        "progress": 54,
        "processedRows": 65,
        "totalRows": 120,
        "atMs": 1044
      },
      {
        "status": "RUNNING",
        "progress": 55,
        "processedRows": 67,
        "totalRows": 120,
        "atMs": 1072
      },
      {
        "status": "RUNNING",
        "progress": 57,
        "processedRows": 69,
        "totalRows": 120,
        "atMs": 1102
      },
      {
        "status": "RUNNING",
        "progress": 59,
        "processedRows": 71,
        "totalRows": 120,
        "atMs": 1132
      },
      {
        "status": "RUNNING",
        "progress": 60,
        "processedRows": 72,
        "totalRows": 120,
        "atMs": 1165
      },
      {
        "status": "RUNNING",
        "progress": 62,
        "processedRows": 75,
        "totalRows": 120,
        "atMs": 1194
      },
      {
        "status": "RUNNING",
        "progress": 64,
        "processedRows": 77,
        "totalRows": 120,
        "atMs": 1228
      },
      {
        "status": "RUNNING",
        "progress": 65,
        "processedRows": 79,
        "totalRows": 120,
        "atMs": 1259
      },
      {
        "status": "RUNNING",
        "progress": 67,
        "processedRows": 81,
        "totalRows": 120,
        "atMs": 1290
      },
      {
        "status": "RUNNING",
        "progress": 68,
        "processedRows": 82,
        "totalRows": 120,
        "atMs": 1318
      },
      {
        "status": "RUNNING",
        "progress": 70,
        "processedRows": 84,
        "totalRows": 120,
        "atMs": 1346
      },
      {
        "status": "RUNNING",
        "progress": 71,
        "processedRows": 86,
        "totalRows": 120,
        "atMs": 1374
      },
      {
        "status": "RUNNING",
        "progress": 74,
        "processedRows": 89,
        "totalRows": 120,
        "atMs": 1402
      },
      {
        "status": "RUNNING",
        "progress": 75,
        "processedRows": 91,
        "totalRows": 120,
        "atMs": 1439
      },
      {
        "status": "RUNNING",
        "progress": 76,
        "processedRows": 92,
        "totalRows": 120,
 
```
