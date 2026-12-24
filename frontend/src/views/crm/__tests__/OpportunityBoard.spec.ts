import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { BoardView, OpportunityView } from '../../../types/crm'

const mocks = vi.hoisted(() => ({
  getOpportunityBoard: vi.fn(),
  moveOpportunityStage: vi.fn(),
  getCrmUserDeptOptions: vi.fn(),
  getDictOptions: vi.fn(),
  push: vi.fn(),
}))

vi.mock('../../../api/crm', () => ({
  getOpportunityBoard: mocks.getOpportunityBoard,
  moveOpportunityStage: mocks.moveOpportunityStage,
  getCrmUserDeptOptions: mocks.getCrmUserDeptOptions,
}))
vi.mock('../../../api/system', () => ({ getDictOptions: mocks.getDictOptions }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }) }))

import OpportunityBoardView from '../opportunity/board.vue'

function opp(id: string, stage: string, name: string, amount: number): OpportunityView {
  return {
    id,
    customerId: 'c1',
    customerName: 'S10 客户',
    opportunityNo: `OPP-${id}`,
    opportunityName: name,
    ownerId: '1',
    ownerName: '管理员',
    deptId: '1',
    deptName: '总部',
    stage,
    amount,
    currency: 'CNY',
    winRate: 50,
    expectedCloseAt: '2027-01-01 00:00:00',
    status: stage === 'WON' || stage === 'LOST' ? stage : 'OPEN',
    description: null,
    nextFollowAt: null,
    discountRate: null,
    contractNo: null,
    contractAmount: null,
    approvalStatus: null,
    approvalInstanceId: null,
    createdBy: '1',
    createdAt: '2026-12-24 20:00:00',
    updatedAt: '2026-12-24 20:00:00',
  }
}

function board(): BoardView {
  return {
    stages: [
      {
        stage: 'LEAD',
        count: 1,
        amountSum: 10000,
        items: [opp('o1', 'LEAD', 'S10 看板商机', 10000)],
      },
      { stage: 'QUALIFIED', count: 0, amountSum: 0, items: [] },
      { stage: 'PROPOSAL', count: 0, amountSum: 0, items: [] },
      { stage: 'NEGOTIATION', count: 0, amountSum: 0, items: [] },
      {
        stage: 'WON',
        count: 1,
        amountSum: 5000,
        items: [opp('o2', 'WON', 'S10 已赢单商机', 5000)],
      },
      { stage: 'LOST', count: 0, amountSum: 0, items: [] },
    ],
    totalCount: 2,
    totalAmount: 15000,
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  mocks.getOpportunityBoard.mockReset()
  mocks.moveOpportunityStage.mockReset()
  mocks.getCrmUserDeptOptions.mockReset()
  mocks.getDictOptions.mockReset()
  mocks.push.mockReset()
  mocks.getOpportunityBoard.mockResolvedValue(board())
  mocks.moveOpportunityStage.mockResolvedValue(opp('o1', 'QUALIFIED', 'S10 看板商机', 10000))
  mocks.getCrmUserDeptOptions.mockResolvedValue({
    users: [{ id: '1', name: '管理员', deptId: '1' }],
    depts: [{ id: '1', name: '总部', parentId: '0' }],
  })
  mocks.getDictOptions.mockResolvedValue([])
  const auth = useAuthStore()
  auth.permissions = ['crm:opportunity:list', 'crm:opportunity:stage']
})

function mountPage() {
  return mount(OpportunityBoardView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

function dragData(id: string): DataTransfer {
  return {
    setData: vi.fn(),
    getData: vi.fn(() => id),
    effectAllowed: 'move',
    dropEffect: 'move',
  } as unknown as DataTransfer
}

describe('CrmOpportunityBoardView', () => {
  it('renders stage columns with counts, amount sums and draggable cards', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(wrapper.findAll('.crm-board__column')).toHaveLength(6)
    expect(wrapper.find('[data-testid="crm-board-count-LEAD"]').text()).toContain('1')
    expect(wrapper.text()).toContain('S10 看板商机')
    expect(wrapper.text()).toContain('共 2 个商机')
    const card = wrapper.find('[data-testid="crm-board-card-o1"]')
    expect(card.attributes('draggable')).toBe('true')
    expect(card.attributes('data-stage')).toBe('LEAD')
  })

  it('drops a card on another stage column and calls the stage move API', async () => {
    const wrapper = mountPage()
    await flushPromises()
    const card = wrapper.find('[data-testid="crm-board-card-o1"]')
    const dataTransfer = dragData('o1')
    await card.trigger('dragstart', { dataTransfer })
    const target = wrapper.find('[data-testid="crm-board-column-QUALIFIED"]')
    await target.trigger('dragover', { dataTransfer })
    await target.trigger('drop', { dataTransfer })
    await flushPromises()

    expect(mocks.moveOpportunityStage).toHaveBeenCalledWith('o1', {
      stage: 'QUALIFIED',
      remark: '看板拖拽流转',
    })
    expect(mocks.getOpportunityBoard.mock.calls.length).toBeGreaterThanOrEqual(2)
  })

  it('uses board filters and blocks drag when the stage permission is missing', async () => {
    const auth = useAuthStore()
    auth.permissions = ['crm:opportunity:list']
    const wrapper = mountPage()
    await flushPromises()

    await wrapper.find('[data-testid="crm-board-keyword"]').setValue(' 看板 ')
    await wrapper.find('[data-testid="crm-board-search"]').trigger('click')
    await flushPromises()
    expect(mocks.getOpportunityBoard.mock.calls.at(-1)![0]).toMatchObject({ keyword: '看板' })

    const card = wrapper.find('[data-testid="crm-board-card-o1"]')
    expect(card.attributes('draggable')).toBe('false')
    const dataTransfer = dragData('o1')
    await wrapper
      .find('[data-testid="crm-board-column-QUALIFIED"]')
      .trigger('drop', { dataTransfer })
    await flushPromises()
    expect(mocks.moveOpportunityStage).not.toHaveBeenCalled()
  })
})
