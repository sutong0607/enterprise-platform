import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { BillingSubscriptionView as BillingSub } from '../../../types/billing'

const mocks = vi.hoisted(() => ({
  listBillingSubscriptions: vi.fn(),
  createBillingSubscription: vi.fn(),
  activateBillingSubscription: vi.fn(),
  renewBillingSubscription: vi.fn(),
  cancelBillingSubscription: vi.fn(),
  changeBillingSubscriptionPlan: vi.fn(),
  listBillingPlans: vi.fn(),
  reportBillingUsage: vi.fn(),
}))

vi.mock('../../../api/billing', () => ({
  listBillingSubscriptions: mocks.listBillingSubscriptions,
  createBillingSubscription: mocks.createBillingSubscription,
  activateBillingSubscription: mocks.activateBillingSubscription,
  renewBillingSubscription: mocks.renewBillingSubscription,
  cancelBillingSubscription: mocks.cancelBillingSubscription,
  changeBillingSubscriptionPlan: mocks.changeBillingSubscriptionPlan,
  listBillingPlans: mocks.listBillingPlans,
  reportBillingUsage: mocks.reportBillingUsage,
}))

import BillingSubscriptionView from '../subscription/index.vue'

function subscription(overrides: Partial<BillingSub> = {}): BillingSub {
  return {
    id: 'sub1',
    subscriptionNo: 'SUB202612250001',
    planId: 'plan1',
    planVersion: 1,
    planName: '基础套餐',
    status: 'ACTIVE',
    startAt: '2026-12-25 10:00:00',
    endAt: '2027-01-25 10:00:00',
    autoRenew: false,
    currency: 'CNY',
    price: 99.99,
    overagePolicy: 'OVERAGE',
    quotas: [
      {
        metricCode: 'api_calls',
        metricName: 'API 调用',
        includedQuota: 100,
        usedQuota: 10,
        overageQuantity: 0,
        overageUnitPrice: 0.5,
        overagePolicy: 'OVERAGE',
      },
    ],
    createdAt: '2026-12-25 10:00:00',
    updatedAt: '2026-12-25 10:00:00',
    ...overrides,
  }
}

const planList = {
  list: [
    {
      id: 'plan1',
      planCode: 'BASIC',
      planName: '基础套餐',
      billingCycle: 'MONTH',
      price: 99.99,
      currency: 'CNY',
      overagePolicy: 'OVERAGE',
      status: 'ENABLED',
      planVersion: 1,
      quotas: [],
    },
    {
      id: 'plan2',
      planCode: 'PRO',
      planName: '专业套餐',
      billingCycle: 'YEAR',
      price: 1099,
      currency: 'CNY',
      overagePolicy: 'OVERAGE',
      status: 'ENABLED',
      planVersion: 2,
      quotas: [],
    },
  ],
  total: 2,
  page: 1,
  size: 100,
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listBillingSubscriptions.mockResolvedValue({
    list: [
      subscription(),
      subscription({ id: 'sub2', subscriptionNo: 'SUB-PENDING', status: 'PENDING' }),
    ],
    total: 2,
    page: 1,
    size: 10,
  })
  mocks.listBillingPlans.mockResolvedValue(planList)
  mocks.createBillingSubscription.mockResolvedValue(subscription({ id: 'sub3', status: 'PENDING' }))
  mocks.activateBillingSubscription.mockResolvedValue(subscription({ status: 'ACTIVE' }))
  mocks.renewBillingSubscription.mockResolvedValue(subscription({ endAt: '2027-02-25 10:00:00' }))
  mocks.cancelBillingSubscription.mockResolvedValue(subscription({ status: 'CANCELLED' }))
  mocks.changeBillingSubscriptionPlan.mockResolvedValue(
    subscription({ planId: 'plan2', planName: '专业套餐', planVersion: 2 }),
  )
  mocks.reportBillingUsage.mockResolvedValue({
    usage: {
      id: 'u1',
      subscriptionId: 'sub1',
      metricCode: 'api_calls',
      metricName: 'API 调用',
      quantity: 2.5,
      periodStart: '2026-12-25 10:00:00',
      periodEnd: '2027-01-25 10:00:00',
      source: 'API',
      dedupeKey: 'ui-dedupe-1',
      occurredAt: '2026-12-25 11:00:00',
    },
    duplicate: false,
  })
  useAuthStore().permissions = [
    'billing:subscription:list',
    'billing:subscription:create',
    'billing:subscription:update',
    'billing:usage:report',
  ]
})

function mountPage() {
  return mount(BillingSubscriptionView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

function buttonFor(wrapper: ReturnType<typeof mountPage>, testid: string, rowId: string) {
  const found = wrapper
    .findAll(`[data-testid="${testid}"]`)
    .find((item) => item.attributes('data-row-id') === rowId)
  if (!found) throw new Error(`${testid} for ${rowId} not found`)
  return found
}

describe('BillingSubscriptionView (计费订阅管理)', () => {
  it('lists subscriptions with status, quota usage and state-specific actions', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const table = wrapper.find('[data-testid="billing-subscription-table"]')
    expect(table.text()).toContain('SUB202612250001')
    expect(table.text()).toContain('生效')
    expect(table.text()).toContain('待生效')
    expect(table.text()).toContain('基础套餐')
    expect(table.text()).toContain('API 调用 10/100')

    // ACTIVE row offers renew/usage, PENDING row only activate.
    expect(buttonFor(wrapper, 'billing-subscription-renew', 'sub1').exists()).toBe(true)
    expect(buttonFor(wrapper, 'billing-subscription-usage', 'sub1').exists()).toBe(true)
    expect(
      wrapper
        .findAll('[data-testid="billing-subscription-renew"]')
        .some((b) => b.attributes('data-row-id') === 'sub2'),
    ).toBe(false)
    expect(buttonFor(wrapper, 'billing-subscription-activate', 'sub2').exists()).toBe(true)
    expect(mocks.listBillingSubscriptions).toHaveBeenCalledWith({
      page: 1,
      size: 10,
      keyword: undefined,
      status: undefined,
    })
  })

  it('activates a pending subscription and renews an active one', async () => {
    const confirmSpy = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await buttonFor(wrapper, 'billing-subscription-activate', 'sub2').trigger('click')
    await flushPromises()
    expect(mocks.activateBillingSubscription).toHaveBeenCalledWith('sub2')

    await buttonFor(wrapper, 'billing-subscription-renew', 'sub1').trigger('click')
    await flushPromises()
    expect(confirmSpy).toHaveBeenCalled()
    expect(mocks.renewBillingSubscription).toHaveBeenCalledWith('sub1')
    confirmSpy.mockRestore()
  })

  it('reports usage with an idempotency key through the usage dialog', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await buttonFor(wrapper, 'billing-subscription-usage', 'sub1').trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="billing-usage-dialog"]')
    expect(dialog.exists()).toBe(true)
    await dialog.find('[data-testid="billing-usage-quantity-input"]').setValue('2.5')
    await dialog.find('[data-testid="billing-usage-dedupe-input"]').setValue('ui-dedupe-1')
    await dialog.find('[data-testid="billing-usage-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.reportBillingUsage).toHaveBeenCalledTimes(1)
    expect(mocks.reportBillingUsage.mock.calls[0][0]).toEqual({
      subscriptionId: 'sub1',
      metricCode: 'api_calls',
      quantity: '2.5',
      source: 'API',
      dedupeKey: 'ui-dedupe-1',
    })
  })

  it('creates a subscription from a selected plan and future start time', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await wrapper.find('[data-testid="billing-subscription-create"]').trigger('click')
    await flushPromises()
    await nextTick()
    const dialog = wrapper.find('[data-testid="billing-subscription-dialog"]')
    expect(dialog.exists()).toBe(true)
    expect(mocks.listBillingPlans).toHaveBeenCalled()

    const select = dialog.findComponent({ name: 'ElSelect' })
    await select.vm.$emit('update:modelValue', 'plan1')
    await nextTick()
    await dialog
      .find('[data-testid="billing-subscription-start-input"]')
      .setValue('2026-12-26T10:00:00')
    await dialog.find('[data-testid="billing-subscription-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.createBillingSubscription).toHaveBeenCalledTimes(1)
    expect(mocks.createBillingSubscription.mock.calls[0][0]).toEqual({
      planId: 'plan1',
      startAt: '2026-12-26T10:00:00',
      autoRenew: false,
      remark: undefined,
    })
  })
})
