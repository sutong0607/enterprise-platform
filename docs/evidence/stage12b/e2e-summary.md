# Stage 12-2 Billing API E2E evidence

- RID: 1R8EMU
- at: 2026-12-24T16:07:06.236Z
- checks: 58/58 PASS, failed=0

| Item | Passed | Failed |
| --- | --- | --- |
| setup | 6 | 0 |
| E1 | 10 | 0 |
| E2 | 9 | 0 |
| E3 | 19 | 0 |
| E4 | 6 | 0 |
| E5 | 5 | 0 |
| E6 | 3 | 0 |

## Checks

- PASS [setup] admin login works
- PASS [setup] Flyway V13 success=1 and V1-V12 history intact
- PASS [setup] 11 Stage 12-2 billing tables exist
- PASS [setup] billing:* permissions = 21, all granted to SUPER_ADMIN
- PASS [setup] billing menus (计费中心/套餐/订阅/账单与发票/支付与流水) exist and are granted to role 1
- PASS [setup] admin /auth/me carries billing permissions and 计费中心 menu
- PASS [E1] subscription created ACTIVE with plan snapshot (v1, CNY 10.0000)
- PASS [E1] completed-period bill generated (base fee 10.0000, ISSUED)
- PASS [E1] payment order created PENDING with amount 10.0000
- PASS [E1] payment creation idempotent: same paymentNo, only one row
- PASS [E1] first signed callback processed (accepted, not duplicate)
- PASS [E1] payment SUCCESS, bill PAID paid_amount 10.0000, provider txn written back
- PASS [E1] exact duplicate callback returns accepted+duplicate without re-posting
- PASS [E1] callback log stays ONE row; duplicate_count=1; payment/bill/ledger not duplicated
- PASS [E1] same callbackId + fresh nonce is idempotent too (duplicate count 2, still one ledger entry)
- PASS [E1] first callback body/signature/timestamp/nonce persisted in raw callback log
- PASS [E2] forged signature rejected 403 (standard Result error)
- PASS [E2] forged callback logged INVALID/REJECTED and funds untouched
- PASS [E2] expired timestamp (valid signature, now-3600s) rejected 403
- PASS [E2] expired callback logged EXPIRED and funds untouched
- PASS [E2] nonce replay with different callbackId rejected 403 (防重放)
- PASS [E2] replay logged REPLAY and did not change funds
- PASS [E2] missing signature header rejected 403
- PASS [E2] amount mismatch (valid signature) rejected 400, logged FAILED, no double ledger
- PASS [E2] raw callback log keeps both valid+invalid attempts (all raw bodies recorded)
- PASS [E3] three usage reports accepted (25+5 api_calls, 8 storage_gb)
- PASS [E3] bill amounts decimal-exact: 99.9900 + 20×0.3333 + 3×1.2345 = 110.3595
- PASS [E3] bill items: BASE 1×99.9900; API 20×0.3333=6.6660; storage 3×1.2345=3.7035
- PASS [E3] BILL_GENERATED ledger row with amount 110.3595 and DECIMAL(18,4) column
- PASS [E3] regenerating same subscription+period returns the same bill (unique period)
- PASS [E3] invoice applied: APPLIED, amount 110.3595 snapshot
- PASS [E3] expect 400 for POST /billing/invoices/apply
- PASS [E3] invoice issued: ISSUED + PDF artifact size > 0 + issuedAt
- PASS [E3] expect 400 for POST /billing/invoices/2136131539608477697/reject
- PASS [E3] expect 400 for POST /billing/invoices/2136131539608477697/issue
- PASS [E3] invoice signed download URL returned (short TTL, variant invoice)
- PASS [E3] signed invoice URL downloads real PDF (no bearer token)
- PASS [E3] tampered invoice signed URL rejected 403
- PASS [E3] invoice ledger entries INVOICE_APPLIED + INVOICE_ISSUED with amount 110.3595
- PASS [E3] @AuditLog rows exist for billing plan-create/usage-report/bill-generate/invoice-issue
- PASS [E3] billing audit rows are in sys_audit_log with module=billing
- PASS [E3] invoice APPLIED -> REJECTED; rejected invoice cannot be issued
- PASS [E3] invoice APPLIED -> CANCELLED; cancelled invoice cannot be issued
- PASS [E3] signed bill URL downloads bill text containing TOTAL=110.3595
- PASS [E4] REJECT plan: usage 6/10 accepted; duplicate dedupeKey returns duplicate=true and is not counted twice
- PASS [E4] expect 400 for POST /billing/usage/report
- PASS [E4] REJECT policy blocks over-quota report (6+5>10): 400, no usage row, used_quota stays 6
- PASS [E4] expect 400 for POST /billing/usage/report
- PASS [E4] expect 400 for POST /billing/usage/report
- PASS [E4] OVERAGE policy accepts 12 then 3: used_quota=15, overage_quantity=5 (included 10)
- PASS [E5] billing.jobs.ensure created sys_job rows for billing.subscription.cycle and billing.bill.cycle (reusing JobScheduler)
- PASS [E5] real JobScheduler fired billing.bill.cycle on cron and generated exactly one bill for the completed period
- PASS [E5] sys_job_log has SUCCESS SCHEDULE run for billing.bill.cycle (and subscription.cycle also ran)
- PASS [E5] bill-period uniqueness holds while scheduler may run again (still 1 bill for sub)
- PASS [E5] NotificationService produced SITE notification 计费账单已生成 for the bill
- PASS [E6] tenant 1 admin cannot read tenant 2 plan/bill or refund tenant 2 payment (all 404)
- PASS [E6] tenant 1 list queries do not include tenant 2 rows
- PASS [E6] cross-tenant rows remain untouched in DB (paid_amount 0.0000, plan name original)
