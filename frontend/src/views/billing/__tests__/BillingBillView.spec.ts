import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { BillingBillView as BillingBill, BillingInvoiceView } from '../../../types/billing'

const mocks = vi.hoisted(() => ({
  listBillingBills: vi.fn(),
  listBillingInvoices: vi.fn(),
  generateBillingBill: vi.fn(),
  getBillingBillDownloadUrl: vi.fn(),
  getBillingInvoiceDownloadUrl: vi.fn(),
  applyBillingInvoice: vi.fn(),
  createBillingPayment: vi.fn(),
  issueBillingInvoice: vi.fn(),
  rejectBillingInvoice: vi.fn(),
  cancelBillingInvoice: vi.fn(),
}))

vi.mock('../../../api/billing', () => ({
  listBillingBills: mocks.listBillingBills,
  listBillingInvoices: mocks.listBillingInvoices,
  generateBillingBill: mocks.generateBillingBill,
  getBillingBillDownloadUrl: mocks.getBillingBillDownloadUrl,
  getBillingInvoiceDownloadUrl: mocks.getBillingInvoiceDownloadUrl,
  applyBillingInvoice: mocks.applyBillingInvoice,
  createBillingPayment: mocks.createBillingPayment,
  issueBillingInvoice: mocks.issueBillingInvoice,
  rejectBillingInvoice: mocks.rejectBillingInvoice,
  cancelBillingInvoice: mocks.cancelBillingInvoice,
}))

import BillingBillView from '../bill/index.vue'

function bill(overrides: Partial<BillingBill> = {}): BillingBill {
  return {
    id: 'bill1',
    billNo: 'BILL202612250001',
    subscriptionId: 'sub1',
    planId: 'plan1',
    planName: '基础套餐',
    periodStart: '2026-11-25 10:00:00',
    periodEnd: '2026-12-25 10:00:00',
    currency: 'CNY',
    subtotal: 110.3595,
    totalAmount: 110.3595,
    paidAmount: 0,
    outstandingAmount: 110.3595,
    status: 'ISSUED',
    generatedAt: '2026-12-25 10:05:00',
    dueAt: '2027-01-01 10:05:00',
    items: [
      {
        id: 'item1',
        itemType: 'BASE',
        metricCode: 'PLAN_FEE',
        metricName: '套餐基础费',
        quantity: 1,
        unitPrice: 99.99,
        amount: 99.99,
        description: '基础套餐 MONTH 基础费',
        sortNo: 0,
      },
      {
        id: 'item2',
        itemType: 'OVERAGE',
        metricCode: 'api_calls',
        metricName: 'API 调用',
        quantity: 20,
        unitPrice: 0.3333,
        amount: 6.666,
        description: 'API 调用 超额 20',
        sortNo: 1,
      },
    ],
    ...overrides,
  }
}

function invoice(overrides: Partial<BillingInvoiceView> = {}): BillingInvoiceView {
  return {
    id: 'inv1',
    invoiceNo: 'INV202612250001',
    billId: 'bill1',
    subscriptionId: 'sub1',
    title: '测试企业',
    taxNo: '91310000TEST',
    email: 'billing@example.com',
    amount: 110.3595,
    currency: 'CNY',
    status: 'APPLIED',
    appliedAt: '2026-12-25 10:10:00',
    ...overrides,
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listBillingBills.mockResolvedValue({ list: [bill()], total: 1, page: 1, size: 10 })
  mocks.listBillingInvoices.mockResolvedValue({ list: [invoice()], total: 1, page: 1, size: 10 })
  mocks.generateBillingBill.mockResolvedValue(bill({ id: 'bill2', billNo: 'BILL-NEW' }))
  mocks.applyBillingInvoice.mockResolvedValue(invoice({ id: 'inv2' }))
  mocks.createBillingPayment.mockResolvedValue({
    id: 'pay1',
    paymentNo: 'PAY-1',
    status: 'PENDING',
  })
  mocks.issueBillingInvoice.mockResolvedValue(
    invoice({ status: 'ISSUED', issuedAt: '2026-12-25 10:20:00' }),
  )
  mocks.getBillingInvoiceDownloadUrl.mockResolvedValue({
    url: '/api/billing/public/invoice-download?x=1',
    expiresEpochSeconds: 1,
    expiresInSeconds: 300,
    variant: 'invoice',
  })
  mocks.getBillingBillDownloadUrl.mockResolvedValue({
    url: '/api/billing/public/bill-download?x=1',
    expiresEpochSeconds: 1,
    expiresInSeconds: 300,
    variant: 'bill',
  })
  useAuthStore().permissions = [
    'billing:bill:list',
    'billing:bill:generate',
    'billing:bill:download',
    'billing:invoice:list',
    'billing:invoice:apply',
    'billing:invoice:issue',
    'billing:invoice:update',
    'billing:payment:create',
  ]
})

function mountPage() {
  return mount(BillingBillView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

function rowButton(wrapper: ReturnType<typeof mountPage>, testid: string, rowId: string) {
  const found = wrapper
    .findAll(`[data-testid="${testid}"]`)
    .find((item) => item.attributes('data-row-id') === rowId)
  if (!found) throw new Error(`${testid} for ${rowId} not found`)
  return found
}

describe('BillingBillView (账单与发票)', () => {
  it('lists bills with decimal amounts and opens the item detail dialog', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const table = wrapper.find('[data-testid="billing-bill-table"]')
    expect(table.text()).toContain('BILL202612250001')
    expect(table.text()).toContain('110.3595')
    expect(table.text()).toContain('已出账')
    expect(mocks.listBillingBills).toHaveBeenCalledWith({
      page: 1,
      size: 10,
      keyword: undefined,
      status: undefined,
    })

    await rowButton(wrapper, 'billing-bill-detail', 'bill1').trigger('click')
    await nextTick()
    const detail = wrapper.find('[data-testid="billing-bill-detail-dialog"]')
    expect(detail.text()).toContain('BILL202612250001')
    expect(detail.find('[data-testid="billing-bill-detail-items"]').text()).toContain('套餐基础费')
    expect(detail.find('[data-testid="billing-bill-detail-items"]').text()).toContain('API 调用')
    expect(detail.text()).toContain('99.9900')
    expect(detail.text()).toContain('6.6660')
  })

  it('creates a payment order from the bill with its outstanding amount and idempotency key', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await rowButton(wrapper, 'billing-bill-create-payment', 'bill1').trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="billing-payment-create-dialog"]')
    expect(dialog.exists()).toBe(true)
    expect(dialog.find('[data-testid="billing-payment-amount-input"]').element).toHaveProperty(
      'value',
      '110.3595',
    )
    expect(dialog.find('[data-testid="billing-payment-idempotency-input"]').element).toHaveProperty(
      'value',
      'pay-BILL202612250001',
    )
    await dialog.find('[data-testid="billing-payment-create-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.createBillingPayment).toHaveBeenCalledTimes(1)
    expect(mocks.createBillingPayment.mock.calls[0][0]).toEqual({
      billId: 'bill1',
      amount: '110.3595',
      channel: 'MOCK',
      idempotencyKey: 'pay-BILL202612250001',
    })
  })

  it('applies for an invoice from a bill and switches to the invoice tab', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await rowButton(wrapper, 'billing-bill-apply-invoice', 'bill1').trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="billing-invoice-apply-dialog"]')
    await dialog.find('[data-testid="billing-invoice-title-input"]').setValue('测试企业')
    await dialog.find('[data-testid="billing-invoice-taxno-input"]').setValue('91310000TEST')
    await dialog.find('[data-testid="billing-invoice-email-input"]').setValue('billing@example.com')
    await dialog.find('[data-testid="billing-invoice-apply-submit"]').trigger('click')
    await flushPromises()
    await nextTick()

    expect(mocks.applyBillingInvoice).toHaveBeenCalledWith({
      billId: 'bill1',
      title: '测试企业',
      taxNo: '91310000TEST',
      email: 'billing@example.com',
    })
    // The invoice tab becomes active and its table loads soon.
    expect(mocks.listBillingInvoices).toHaveBeenCalled()
  })

  it('issues an applied invoice, downloads it and rejects/cancels via confirmation', async () => {
    mocks.listBillingInvoices.mockResolvedValue({
      list: [
        invoice(),
        invoice({ id: 'inv2', invoiceNo: 'INV2' }),
        invoice({ id: 'inv3', invoiceNo: 'INV3' }),
      ],
      total: 3,
      page: 1,
      size: 10,
    })
    const openSpy = vi.spyOn(window, 'open').mockImplementation(() => null)
    const confirmSpy = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    // switch to invoice tab via tab header click
    const invoiceTab = wrapper.findAll('.el-tabs__item').find((t) => t.text().includes('发票'))
    if (!invoiceTab) throw new Error('invoice tab not found')
    await invoiceTab.trigger('click')
    await flushPromises()
    await nextTick()

    const issue = wrapper
      .findAll('[data-testid="billing-invoice-issue"]')
      .find((b) => b.attributes('data-row-id') === 'inv1')
    if (!issue) throw new Error('issue button for inv1 not found')
    await issue.trigger('click')
    await flushPromises()
    expect(mocks.issueBillingInvoice).toHaveBeenCalledWith('inv1')

    // after issuing (list reloaded still APPLIED rows from mock) reject inv2 and cancel inv3.
    const reject = wrapper
      .findAll('[data-testid="billing-invoice-reject"]')
      .find((b) => b.attributes('data-row-id') === 'inv2')
    if (!reject) throw new Error('reject button for inv2 not found')
    await reject.trigger('click')
    await flushPromises()
    expect(confirmSpy).toHaveBeenCalled()
    expect(mocks.rejectBillingInvoice).toHaveBeenCalledWith('inv2', '管理后台驳回')

    const cancel = wrapper
      .findAll('[data-testid="billing-invoice-cancel"]')
      .find((b) => b.attributes('data-row-id') === 'inv3')
    if (!cancel) throw new Error('cancel button for inv3 not found')
    await cancel.trigger('click')
    await flushPromises()
    expect(mocks.cancelBillingInvoice).toHaveBeenCalledWith('inv3', '申请方撤销')

    // Download uses a short-lived signed URL from the API and opens it in a new window.
    mocks.listBillingInvoices.mockResolvedValue({
      list: [invoice({ status: 'ISSUED', issuedAt: '2026-12-25 10:20:00' })],
      total: 1,
      page: 1,
      size: 10,
    })
    await wrapper.find('[data-testid="billing-invoice-search"]').trigger('click')
    await flushPromises()
    const download = rowButton(wrapper, 'billing-invoice-download', 'inv1')
    await download.trigger('click')
    await flushPromises()
    expect(mocks.getBillingInvoiceDownloadUrl).toHaveBeenCalledWith('inv1')
    expect(openSpy).toHaveBeenCalledWith('/api/billing/public/invoice-download?x=1', '_blank')
    openSpy.mockRestore()
    confirmSpy.mockRestore()
  })
})
