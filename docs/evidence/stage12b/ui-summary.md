# Stage 12-2 Billing UI smoke evidence

- RID: 1R8NDL
- E2E RID: 1R8EMU
- at: 2026-12-24T16:07:29.574Z
- checks: 22/22 PASS, failed=0
- pageErrors: 0, serverErrors: 0

## Checks

- PASS login: admin logged into the real Web GUI
- PASS menu: sidebar exposes 计费中心 with its pages
- PASS plan page: lists E2E plan with DECIMAL price and overage policy
- PASS plan page: creating a plan through the dialog persists quota items and shows it in the table
- PASS plan page: editing bumps the plan version and shows the new price 11.9900
- PASS subscription page: lists E2E subscriptions with state-machine statuses and quota usage
- PASS subscription page: opening a subscription from the selected plan creates an ACTIVE subscription with plan v2 snapshot
- PASS subscription page: reporting usage via dialog updates quota usage to 2/5 in the row
- PASS subscription page: renew confirms and extends the subscription (toast)
- PASS subscription page: cancel confirms and moves the subscription to 已取消
- PASS bill page: lists E2E bill with decimal total 110.3595 and status
- PASS bill page: detail dialog shows BASE + OVERAGE items with decimal amounts
- PASS bill page: generate dialog calls the period-bill API and returns a bill
- PASS invoice tab: apply from a bill switches to the invoice tab and shows APPLIED 已申请
- PASS invoice tab: issuing an APPLIED invoice moves it to 已开具
- PASS invoice tab: download opens a short-lived signed URL returning application/pdf 200
- PASS payment page: lists the E1 payment with SUCCESS status, provider txn and decimal amount
- PASS payment page: refund confirm moves the SUCCESS payment to 已退款
- PASS payment page: 资金流水 tab shows the new PAYMENT_REFUNDED ledger row with amount 10.0000
- PASS payment page: filtering the ledger by PAYMENT_SUCCEEDED shows the settled payment entry
- PASS no uncaught page errors during UI smoke
- PASS no 5xx HTTP responses during UI smoke

## Screenshots

- ui-01-billing-plan-list.png
- ui-02-billing-plan-created.png
- ui-03-billing-plan-edited.png
- ui-04-billing-subscription-list.png
- ui-05-billing-subscription-created.png
- ui-06-billing-subscription-usage.png
- ui-07-billing-subscription-cancelled.png
- ui-08-billing-bill-list.png
- ui-09-billing-bill-detail.png
- ui-10-billing-invoice-applied.png
- ui-11-billing-invoice-issued.png
- ui-12-billing-invoice-downloaded.png
- ui-13-billing-payment-list.png
- ui-14-billing-payment-refunded.png
- ui-15-billing-event-ledger.png
- ui-16-billing-event-succeeded.png
