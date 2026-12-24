import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { BillingPlanView as BillingPlan } from '../../../types/billing'

const mocks = vi.hoisted(() => ({
  listBillingPlans: vi.fn(),
  createBillingPlan: vi.fn(),
  updateBillingPlan: vi.fn(),
  deleteBillingPlan: vi.fn(),
}))

vi.mock('../../../api/billing', () => ({
  listBillingPlans: mocks.listBillingPlans,
  createBillingPlan: mocks.createBillingPlan,
  updateBillingPlan: mocks.updateBillingPlan,
  deleteBillingPlan: mocks.deleteBillingPlan,
}))

import BillingPlanView from '../plan/index.vue'

function plan(overrides: Partial<BillingPlan> = {}): BillingPlan {
  return {
    id: 'plan1',
    planCode: 'BASIC',
    planName: '基础套餐',
    description: '测试套餐',
    billingCycle: 'MONTH',
    price: 99.99,
    currency: 'CNY',
    overagePolicy: 'OVERAGE',
    status: 'ENABLED',
    planVersion: 1,
    quotas: [
      {
        metricCode: 'api_calls',
        metricName: 'API 调用',
        includedQuota: 100,
        overageUnitPrice: 0.5,
        sortNo: 0,
      },
    ],
    createdAt: '2026-12-25 10:00:00',
    updatedAt: '2026-12-25 10:00:00',
    ...overrides,
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listBillingPlans.mockResolvedValue({ list: [plan()], total: 1, page: 1, size: 10 })
  mocks.createBillingPlan.mockResolvedValue(
    plan({ id: 'plan2', planCode: 'PRO', planName: '专业套餐' }),
  )
  mocks.updateBillingPlan.mockResolvedValue(plan({ planName: '基础套餐 v2', planVersion: 2 }))
  mocks.deleteBillingPlan.mockResolvedValue(undefined)
  useAuthStore().permissions = [
    'billing:plan:list',
    'billing:plan:create',
    'billing:plan:update',
    'billing:plan:delete',
  ]
})

function mountPage() {
  return mount(BillingPlanView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

describe('BillingPlanView (计费套餐管理)', () => {
  it('lists plans with decimal price and quota policy', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const table = wrapper.find('[data-testid="billing-plan-table"]')
    expect(table.text()).toContain('BASIC')
    expect(table.text()).toContain('基础套餐')
    expect(table.text()).toContain('99.9900')
    expect(table.text()).toContain('超额计费')
    expect(table.text()).toContain('启用')
    expect(mocks.listBillingPlans).toHaveBeenCalledWith({
      page: 1,
      size: 10,
      keyword: undefined,
      status: undefined,
    })
  })

  it('creates a plan with quota items and a decimal price payload', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await wrapper.find('[data-testid="billing-plan-create"]').trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="billing-plan-dialog"]')
    expect(dialog.exists()).toBe(true)

    await dialog.find('[data-testid="billing-plan-code-input"]').setValue('PRO')
    await dialog.find('[data-testid="billing-plan-name-input"]').setValue('专业套餐')
    await dialog.find('[data-testid="billing-plan-price-input"]').setValue('199.9900')
    await dialog.find('[data-testid="billing-plan-quota-code"]').setValue('api_calls')
    await dialog.find('[data-testid="billing-plan-quota-name"]').setValue('API 调用')
    await dialog.find('[data-testid="billing-plan-quota-included"]').setValue('500')
    await dialog.find('[data-testid="billing-plan-quota-unit"]').setValue('0.25')
    await dialog.find('[data-testid="billing-plan-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.createBillingPlan).toHaveBeenCalledTimes(1)
    const payload = mocks.createBillingPlan.mock.calls[0][0]
    expect(payload).toMatchObject({
      planCode: 'PRO',
      planName: '专业套餐',
      price: '199.9900',
      currency: 'CNY',
      billingCycle: 'MONTH',
      overagePolicy: 'REJECT',
      status: 'ENABLED',
    })
    expect(payload.quotas).toEqual([
      {
        metricCode: 'api_calls',
        metricName: 'API 调用',
        includedQuota: '500',
        overageUnitPrice: '0.25',
        sortNo: 0,
      },
    ])
    expect(mocks.listBillingPlans.mock.calls.length).toBeGreaterThanOrEqual(2)
  })

  it('edits an existing plan and keeps its quota snapshot fields', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const edit = wrapper
      .findAll('[data-testid="billing-plan-edit"]')
      .find((item) => item.attributes('data-row-id') === 'plan1')
    if (!edit) throw new Error('edit button for plan1 not found')
    await edit.trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="billing-plan-dialog"]')
    const nameInput = dialog.find('[data-testid="billing-plan-name-input"]')
    expect((nameInput.element as HTMLInputElement).value).toBe('基础套餐')
    expect(dialog.find('[data-testid="billing-plan-quota-code"]').element).toHaveProperty(
      'value',
      'api_calls',
    )

    await nameInput.setValue('基础套餐 v2')
    await dialog.find('[data-testid="billing-plan-price-input"]').setValue('109.9900')
    await dialog.find('[data-testid="billing-plan-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.updateBillingPlan).toHaveBeenCalledTimes(1)
    expect(mocks.updateBillingPlan.mock.calls[0][0]).toBe('plan1')
    expect(mocks.updateBillingPlan.mock.calls[0][1]).toMatchObject({
      planName: '基础套餐 v2',
      price: '109.9900',
      overagePolicy: 'OVERAGE',
    })
  })

  it('deletes a plan after confirmation', async () => {
    const confirmSpy = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()
    const del = wrapper
      .findAll('[data-testid="billing-plan-delete"]')
      .find((item) => item.attributes('data-row-id') === 'plan1')
    if (!del) throw new Error('delete button for plan1 not found')
    await del.trigger('click')
    await flushPromises()
    expect(confirmSpy).toHaveBeenCalled()
    expect(mocks.deleteBillingPlan).toHaveBeenCalledWith('plan1')
    confirmSpy.mockRestore()
  })
})
