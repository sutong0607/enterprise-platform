import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { useAuthStore } from '../../../stores/auth'
import type { ImportErrorView, JobView } from '../../../types/crm'

const mocks = vi.hoisted(() => ({
  getCrmJob: vi.fn(),
  listCrmJobs: vi.fn(),
  listCrmJobErrors: vi.fn(),
  downloadCrmJob: vi.fn(),
  saveBlob: vi.fn(),
  getDictOptions: vi.fn(),
}))

vi.mock('../../../api/crm', () => ({
  getCrmJob: mocks.getCrmJob,
  listCrmJobs: mocks.listCrmJobs,
  listCrmJobErrors: mocks.listCrmJobErrors,
  downloadCrmJob: mocks.downloadCrmJob,
}))
vi.mock('../../../api/system', () => ({ getDictOptions: mocks.getDictOptions }))
vi.mock('../../../utils/download', () => ({ saveBlob: mocks.saveBlob }))
vi.mock('vue-router', () => ({ useRoute: () => ({ query: { jobId: 'j1' } }) }))

import CrmJobView from '../job/index.vue'

function job(overrides: Partial<JobView> = {}): JobView {
  return {
    id: 'j1',
    jobType: 'CUSTOMER_IMPORT',
    status: 'RUNNING',
    fileName: 'customers.xlsx',
    resultFileName: null,
    totalRows: 4,
    processedRows: 2,
    successRows: 1,
    failedRows: 1,
    progress: 50,
    errorMessage: null,
    createdBy: '1',
    createdByName: '管理员',
    createdAt: '2026-12-24 20:00:00',
    updatedAt: '2026-12-24 20:00:05',
    ...overrides,
  }
}

function importError(): ImportErrorView {
  return {
    id: 'e1',
    jobId: 'j1',
    rowNo: 5,
    fieldName: '邮箱',
    message: '邮箱格式不正确',
    rawRow: 'S10 非法邮箱 | not-an-email',
    createdAt: '2026-12-24 20:00:05',
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  mocks.getCrmJob.mockReset()
  mocks.listCrmJobs.mockReset()
  mocks.listCrmJobErrors.mockReset()
  mocks.downloadCrmJob.mockReset()
  mocks.saveBlob.mockReset()
  mocks.getDictOptions.mockReset()
  mocks.getDictOptions.mockResolvedValue([])
  mocks.getCrmJob.mockResolvedValue(job())
  mocks.listCrmJobs.mockResolvedValue({
    list: [
      job(),
      job({
        id: 'j2',
        jobType: 'CUSTOMER_EXPORT',
        status: 'SUCCESS',
        fileName: null,
        resultFileName: 'crm-customers-j2.xlsx',
        progress: 100,
      }),
    ],
    total: 2,
    page: 1,
    size: 10,
  })
  mocks.listCrmJobErrors.mockResolvedValue({
    list: [importError()],
    total: 1,
    page: 1,
    size: 20,
  })
  mocks.downloadCrmJob.mockResolvedValue(new Blob(['xlsx']))
  useAuthStore().permissions = ['crm:customer:list', 'crm:customer:import', 'crm:customer:export']
})

function mountPage() {
  return mount(CrmJobView, { global: { plugins: [pinia, ElementPlus] } })
}

describe('CrmJobView (导入导出任务中心)', () => {
  it('shows the current job progress and the job list', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(wrapper.find('[data-testid="crm-current-job"]').text()).toContain('当前任务 j1')
    expect(wrapper.find('[data-testid="crm-current-job"]').text()).toContain('处理 2 / 4')
    expect(wrapper.find('[data-testid="crm-job-table"]').text()).toContain('customers.xlsx')
    expect(wrapper.find('[data-testid="crm-job-table"]').text()).toContain('crm-customers-j2.xlsx')
    wrapper.unmount()
  })

  it('opens the row-level error detail dialog', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await wrapper.find('[data-testid="crm-current-job-errors"]').trigger('click')
    await flushPromises()
    await nextTick()

    expect(mocks.listCrmJobErrors).toHaveBeenCalledWith('j1', 1, 20)
    const dialog = wrapper.find('[data-testid="crm-job-errors-dialog"]')
    expect(dialog.text()).toContain('邮箱格式不正确')
    expect(dialog.text()).toContain('S10 非法邮箱')
    wrapper.unmount()
  })

  it('downloads a successful export job as xlsx', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await wrapper.find('[data-testid="crm-job-download"]').trigger('click')
    await flushPromises()

    expect(mocks.downloadCrmJob).toHaveBeenCalledWith('j2')
    expect(mocks.saveBlob).toHaveBeenCalledWith(expect.any(Blob), 'crm-customers-j2.xlsx')
    wrapper.unmount()
  })
})
