import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { CustomerView as CustomerRow, JobView } from '../../../types/crm'

const mocks = vi.hoisted(() => ({
  listCustomers: vi.fn(),
  getCustomer: vi.fn(),
  createCustomer: vi.fn(),
  updateCustomer: vi.fn(),
  deleteCustomer: vi.fn(),
  assignCustomer: vi.fn(),
  transferCustomer: vi.fn(),
  batchAssignCustomers: vi.fn(),
  batchTransferCustomers: vi.fn(),
  batchDeleteCustomers: vi.fn(),
  downloadImportTemplate: vi.fn(),
  importCustomers: vi.fn(),
  exportCustomers: vi.fn(),
  createFollowUp: vi.fn(),
  getCrmUserDeptOptions: vi.fn(),
  getDictOptions: vi.fn(),
  push: vi.fn(),
}))

vi.mock('../../../api/crm', () => ({
  listCustomers: mocks.listCustomers,
  getCustomer: mocks.getCustomer,
  createCustomer: mocks.createCustomer,
  updateCustomer: mocks.updateCustomer,
  deleteCustomer: mocks.deleteCustomer,
  assignCustomer: mocks.assignCustomer,
  transferCustomer: mocks.transferCustomer,
  batchAssignCustomers: mocks.batchAssignCustomers,
  batchTransferCustomers: mocks.batchTransferCustomers,
  batchDeleteCustomers: mocks.batchDeleteCustomers,
  downloadImportTemplate: mocks.downloadImportTemplate,
  importCustomers: mocks.importCustomers,
  exportCustomers: mocks.exportCustomers,
  createFollowUp: mocks.createFollowUp,
  getCrmUserDeptOptions: mocks.getCrmUserDeptOptions,
}))
vi.mock('../../../api/system', () => ({ getDictOptions: mocks.getDictOptions }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }) }))

import CustomerListView from '../customer/index.vue'

function customer(overrides: Partial<CustomerRow> = {}): CustomerRow {
  return {
    id: 'c1',
    customerNo: 'CUS-1',
    customerName: 'S10 客户甲',
    shortName: null,
    customerType: 1,
    industry: '软件',
    customerLevel: 'A',
    customerSource: 'WEB',
    phone: '13800000000',
    email: null,
    website: null,
    address: null,
    ownerId: '1',
    ownerName: '管理员',
    deptId: '1',
    deptName: '总部',
    status: 1,
    lastContactAt: null,
    remark: null,
    createdBy: '1',
    createdAt: '2026-12-24 20:00:00',
    updatedAt: '2026-12-24 20:00:00',
    ...overrides,
  }
}

function job(): JobView {
  return {
    id: 'j1',
    jobType: 'CUSTOMER_IMPORT',
    status: 'PENDING',
    fileName: 'customers.xlsx',
    resultFileName: null,
    totalRows: 0,
    processedRows: 0,
    successRows: 0,
    failedRows: 0,
    progress: 0,
    errorMessage: null,
    createdBy: '1',
    createdByName: '管理员',
    createdAt: '2026-12-24 20:00:00',
    updatedAt: '2026-12-24 20:00:00',
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  mocks.listCustomers.mockReset()
  mocks.getCustomer.mockReset()
  mocks.createCustomer.mockReset()
  mocks.importCustomers.mockReset()
  mocks.push.mockReset()
  mocks.getCrmUserDeptOptions.mockReset()
  mocks.getDictOptions.mockReset()
  mocks.listCustomers.mockResolvedValue({ list: [customer()], total: 1, page: 1, size: 10 })
  mocks.getCustomer.mockResolvedValue({
    customer: customer(),
    contacts: [],
    followUps: [],
    opportunities: [],
    transfers: [],
  })
  mocks.createCustomer.mockResolvedValue(customer({ id: 'c2', customerName: '新客户' }))
  mocks.importCustomers.mockResolvedValue(job())
  mocks.getCrmUserDeptOptions.mockResolvedValue({
    users: [{ id: '1', name: '管理员', deptId: '1' }],
    depts: [{ id: '1', name: '总部', parentId: '0' }],
  })
  mocks.getDictOptions.mockResolvedValue([])
  mocks.push.mockResolvedValue(undefined)

  const auth = useAuthStore()
  auth.permissions = [
    'crm:customer:list',
    'crm:customer:create',
    'crm:customer:import',
    'crm:customer:export',
    'crm:customer:assign',
    'crm:followup:create',
  ]
})

function mountPage() {
  return mount(CustomerListView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

describe('CrmCustomerView', () => {
  it('loads customers and sends keyword filter via SearchForm', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(mocks.listCustomers).toHaveBeenCalled()
    expect(mocks.listCustomers.mock.calls[0]![0]).toMatchObject({ page: 1, size: 10 })
    expect(wrapper.text()).toContain('S10 客户甲')

    await wrapper.find('[data-testid="crm-customer-keyword"]').setValue('客户甲')
    await wrapper.find('form.search-form').trigger('submit')
    await flushPromises()

    const lastCall = mocks.listCustomers.mock.calls.at(-1)![0]
    expect(lastCall).toMatchObject({ keyword: '客户甲', page: 1, size: 10 })
  })

  it('opens the create dialog and submits a trimmed customer payload', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await wrapper.find('[data-testid="crm-customer-create"]').trigger('click')
    await nextTick()
    const nameInput = wrapper.find('[data-testid="crm-customer-name"]')
    await nameInput.setValue('  新客户  ')
    await wrapper.find('[data-testid="crm-customer-save"]').trigger('click')
    await flushPromises()

    expect(mocks.createCustomer).toHaveBeenCalledTimes(1)
    const payload = mocks.createCustomer.mock.calls[0]![0]
    expect(payload).toMatchObject({ customerName: '新客户', customerType: 1, status: 1 })
  })

  it('uploads an xlsx import file and navigates to the job center', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await wrapper.find('[data-testid="crm-customer-import"]').trigger('click')
    await nextTick()
    const input = wrapper.find('[data-testid="crm-import-file"]').element as HTMLInputElement
    const file = new File(['dummy'], 'customers.xlsx', {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    })
    Object.defineProperty(input, 'files', { value: [file], configurable: true })
    await wrapper.find('[data-testid="crm-import-file"]').trigger('change')
    await nextTick()
    await wrapper.find('[data-testid="crm-import-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.importCustomers).toHaveBeenCalledTimes(1)
    expect(mocks.importCustomers.mock.calls[0]![0]).toBeInstanceOf(File)
    expect(mocks.push).toHaveBeenCalledWith({ path: '/crm/job', query: { jobId: 'j1' } })
  })
})
