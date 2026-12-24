import { expect, test } from '@playwright/test'
import { Api, RID, closeRedis, paymentCallbackRaw, sendPaymentCallback, tag } from '../support/api'

function pad(n: number): string {
  return String(n).padStart(2, '0')
}
function localIso(date: Date): string {
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}` +
    `T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
  )
}

test.describe('主流程 · 计费全链路', () => {
  let api: Api
  test.beforeAll(async () => {
    api = await Api.create()
  })
  test.afterAll(async () => {
    await api.dispose()
    await closeRedis()
  })

  test('套餐 → 订阅 → 用量 → 账单 → 发票 → 支付回调 → 退款（幂等）', async () => {
    const admin = await api.login('admin', 'Admin@123456')
    const token = admin.accessToken
    const planCode = tag('E13PLAN')
    const deductionKey = tag('E13U1')
    const payKey = tag('E13PAY')

    // 0. the tenant allows one active/pending subscription at a time: cancel leftovers so the
    // suite is repeatable against a long-lived environment (e.g. the Stage 12 acceptance data).
    const existing = await api.ok<any>('GET', '/billing/subscriptions?size=100', { token })
    for (const row of existing.list ?? []) {
      if (row.status === 'ACTIVE' || row.status === 'PENDING') {
        await api.ok('POST', `/billing/subscriptions/${row.id}/cancel`, {
          token,
          data: { reason: 'Stage 13 E2E cleanup' },
        })
      }
    }

    // 1. plan with one metered quota
    const plan = await api.ok<any>('POST', '/billing/plans', {
      token,
      data: {
        planCode,
        planName: `E2E 计量套餐 ${planCode}`,
        description: 'Stage 13 E2E billing chain',
        billingCycle: 'MONTH',
        price: '10.0000',
        currency: 'CNY',
        overagePolicy: 'OVERAGE',
        status: 'ENABLED',
        quotas: [
          {
            metricCode: 'api_calls',
            metricName: 'API 调用',
            includedQuota: '10',
            overageUnitPrice: '0.5000',
          },
        ],
      },
    })
    expect(plan.planCode).toBe(planCode)

    // 2. subscription started one month ago so a complete billing period exists
    const start = new Date(Date.now() - 32 * 24 * 3600 * 1000)
    const startIso = localIso(start)
    const subscription = await api.ok<any>('POST', '/billing/subscriptions', {
      token,
      data: { planId: plan.id, startAt: startIso, autoRenew: false, remark: 'Stage 13 E2E' },
    })
    expect(subscription.status).toBe('ACTIVE')

    // 3. usage: 15 calls, over the included 10; replay with the same dedupeKey is idempotent
    const usagePayload = {
      subscriptionId: subscription.id,
      metricCode: 'api_calls',
      quantity: '15',
      source: 'API',
      occurredAt: localIso(new Date(start.getTime() + 2 * 24 * 3600 * 1000)),
      dedupeKey: deductionKey,
    }
    const usage1 = await api.ok<any>('POST', '/billing/usage/report', {
      token,
      data: usagePayload,
    })
    expect(usage1.duplicate).toBe(false)
    const usage2 = await api.ok<any>('POST', '/billing/usage/report', {
      token,
      data: usagePayload,
    })
    expect(usage2.duplicate).toBe(true)
    const subscriptionDetail = await api.ok<any>('GET', `/billing/subscriptions/${subscription.id}`, {
      token,
    })
    expect(Number(subscriptionDetail.quotas[0].usedQuota)).toBe(15)

    // 4. bill: 10.0000 base + 5 * 0.5000 overage = 12.5000 (generation is period-idempotent)
    const bill = await api.ok<any>('POST', '/billing/bills/generate', {
      token,
      data: { subscriptionId: subscription.id, periodStart: startIso },
    })
    expect(Number(bill.totalAmount)).toBe(12.5)
    const billAgain = await api.ok<any>('POST', '/billing/bills/generate', {
      token,
      data: { subscriptionId: subscription.id, periodStart: startIso },
    })
    expect(String(billAgain.id)).toBe(String(bill.id))

    // 5. invoice: apply → issue (mock PDF) → signed download → PDF magic bytes
    const invoice = await api.ok<any>('POST', '/billing/invoices/apply', {
      token,
      data: {
        billId: bill.id,
        title: `E2E 测试企业 ${RID}`,
        taxNo: `91310000E13${RID}`,
        email: 'billing-e2e@example.com',
      },
    })
    expect(invoice.status).toBe('APPLIED')
    const issued = await api.ok<any>('POST', `/billing/invoices/${invoice.id}/issue`, { token })
    expect(issued.status).toBe('ISSUED')
    const signed = await api.ok<any>('GET', `/billing/invoices/${invoice.id}/download-url`, {
      token,
    })
    expect(signed.url).toContain('/billing/public/invoice-download?')
    const pdf = await api.fetchBinary(signed.url.replace(/^\/api/, ''))
    expect(pdf.status).toBe(200)
    expect(pdf.body.subarray(0, 8).toString('latin1')).toBe('%PDF-1.4')

    // 6. payment order + idempotencyKey dedupe
    const payment = await api.ok<any>('POST', '/billing/payments', {
      token,
      data: { billId: bill.id, idempotencyKey: payKey },
    })
    expect(payment.status).toBe('PENDING')
    const paymentAgain = await api.ok<any>('POST', '/billing/payments', {
      token,
      data: { billId: bill.id, idempotencyKey: payKey },
    })
    expect(paymentAgain.paymentNo).toBe(payment.paymentNo)

    // 7. signed public callback (HMAC-SHA256 + timestamp + Redis nonce) marks the bill PAID
    const raw = paymentCallbackRaw(
      payment.paymentNo,
      tag('E13CB'),
      `TXN-${RID}`,
      '12.5000',
    )
    const first = await sendPaymentCallback(api, raw)
    expect(first.status).toBe(200)
    expect(first.body.data.accepted).toBe(true)
    expect(first.body.data.duplicate).toBe(false)

    const paidBill = await api.ok<any>('GET', `/billing/bills/${bill.id}`, { token })
    expect(paidBill.status).toBe('PAID')
    const paidPayment = await api.ok<any>('GET', `/billing/payments/${payment.id}`, { token })
    expect(paidPayment.status).toBe('SUCCESS')

    // Same callback id with a fresh timestamp+nonce is a duplicate → no double credit.
    const replay = await sendPaymentCallback(api, raw)
    expect(replay.status).toBe(200)
    expect(replay.body.data.duplicate).toBe(true)
    expect(Number((await api.ok<any>('GET', `/billing/bills/${bill.id}`, { token })).paidAmount)).toBe(
      12.5,
    )

    // Forged signature is rejected 403 and does not touch the bill.
    const forgedRaw = paymentCallbackRaw(payment.paymentNo, tag('E13FORGED'), `TXN-F-${RID}`, '12.5000')
    const forged = await sendPaymentCallback(api, forgedRaw, { signature: 'deadbeef' })
    expect(forged.status).toBe(403)
    expect((await api.ok<any>('GET', `/billing/bills/${bill.id}`, { token })).status).toBe('PAID')

    // 8. full refund restores the bill and records a REFUNDED payment.
    const refunded = await api.ok<any>('POST', `/billing/payments/${payment.id}/refund`, {
      token,
      data: { remark: 'Stage 13 E2E 退款' },
    })
    expect(refunded.status).toBe('REFUNDED')
    const billAfterRefund = await api.ok<any>('GET', `/billing/bills/${bill.id}`, { token })
    expect(billAfterRefund.status).not.toBe('PAID')
    expect(Number(billAfterRefund.paidAmount)).toBe(0)

    // Second refund is rejected.
    await api.expectStatus(
      'POST',
      `/billing/payments/${payment.id}/refund`,
      { token, data: {} },
      400,
    )
  })
})
