import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { BillingEventView, BillingPaymentView as BillingPayment } from '../../../types/billing'

const mocks = vi.hoisted(() => ({
  listBillingPayments: vi.fn(),
  listBillingEvents: vi.fn(),
  refundBillingPayment: vi.fn(),
}))

vi.mock('../../../api/billing', () => ({
  listBillingPayments: mocks.listBillingPayments,
  listBillingEvents: mocks.listBillingEvents,
  refundBillingPayment: mocks.refundBillingPayment,
}))

import BillingPaymentView from '../payment/index.vue'

function payment(overrides: Partial<BillingPayment> = {}): BillingPayment {
  return {
    id: 'pay1',
    paymentNo: 'PAY202612250001',
    billId: 'bill1',
    subscriptionId: 'sub1',
    amount: 110.3595,
    currency: 'CNY',
    channel: 'MOCK',
    status: 'SUCCESS',
    providerTxnId: 'TXN-123',
    idempotencyKey: 'pay-key-1',
    paidAt: '2026-12-25 11:00:00',
    createdAt: '2026-12-25 10:59:00',
    updatedAt: '2026-12-25 11:00:00',
    ...overrides,
  }
}

function event(overrides: Partial<BillingEventView> = {}): BillingEventView {
  return {
    id: 'ev1',
    eventType: 'PAYMENT_SUCCEEDED',
    bizType: 'PAYMENT',
    bizId: 'pay1',
    bizKey: 'PAYMENT_SUCCEEDED:PAY202612250001',
    amount: 110.3595,
    currency: 'CNY',
    operatorId: '0',
    occurredAt: '2026-12-25 11:00:00',
    ...overrides,
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listBillingPayments.mockResolvedValue({
    list: [payment(), payment({ id: 'pay2', paymentNo: 'PAY-PENDING', status: 'PENDING' })],
    total: 2,
    page: 1,
    size: 10,
  })
  mocks.listBillingEvents.mockResolvedValue({ list: [event()], total: 1, page: 1, size: 10 })
  mocks.refundBillingPayment.mockResolvedValue(payment({ status: 'REFUNDED' }))
  useAuthStore().permissions = [
    'billing:payment:list',
    'billing:payment:refund',
    'billing:event:list',
  ]
})

function mountPage() {
  return mount(BillingPaymentView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

describe('BillingPaymentView (支付单与资金流水)', () => {
  it('lists payments and only exposes refund for SUCCESS payments', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const table = wrapper.find('[data-testid="billing-payment-table"]')
    expect(table.text()).toContain('PAY202612250001')
    expect(table.text()).toContain('110.3595')
    expect(table.text()).toContain('支付成功')
    expect(table.text()).toContain('TXN-123')
    expect(
      wrapper
        .findAll('[data-testid="billing-payment-refund"]')
        .filter((b) => b.attributes('data-row-id') === 'pay2').length,
    ).toBe(0)
    expect(mocks.listBillingPayments).toHaveBeenCalledWith({
      page: 1,
      size: 10,
      keyword: undefined,
      status: undefined,
    })
  })

  it('refunds a successful payment after confirmation', async () => {
    const confirmSpy = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const refund = wrapper
      .findAll('[data-testid="billing-payment-refund"]')
      .find((b) => b.attributes('data-row-id') === 'pay1')
    if (!refund) throw new Error('refund button for pay1 not found')
    await refund.trigger('click')
    await flushPromises()

    expect(confirmSpy).toHaveBeenCalled()
    expect(mocks.refundBillingPayment).toHaveBeenCalledWith('pay1', '管理后台退款')
    confirmSpy.mockRestore()
  })

  it('shows the append-only funds ledger on the event tab', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const eventTab = wrapper.findAll('.el-tabs__item').find((t) => t.text().includes('资金流水'))
    if (!eventTab) throw new Error('event tab not found')
    await eventTab.trigger('click')
    await flushPromises()
    await nextTick()

    expect(mocks.listBillingEvents).toHaveBeenCalledWith({
      page: 1,
      size: 10,
      eventType: undefined,
      bizType: undefined,
    })
    const table = wrapper.find('[data-testid="billing-event-table"]')
    expect(table.text()).toContain('PAYMENT_SUCCEEDED')
    expect(table.text()).toContain('PAYMENT_SUCCEEDED:PAY202612250001')
    expect(table.text()).toContain('110.3595')
  })
})
