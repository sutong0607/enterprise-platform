import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type {
  DatasetDetailView,
  DatasetRunResult,
  DatasetRuleView,
  DatasetView,
  ReportOptions,
} from '../../../types/report'

const mocks = vi.hoisted(() => ({
  listDatasets: vi.fn(),
  getDataset: vi.fn(),
  createDataset: vi.fn(),
  updateDataset: vi.fn(),
  deleteDataset: vi.fn(),
  testRunDataset: vi.fn(),
  getDatasetRules: vi.fn(),
  saveDatasetRules: vi.fn(),
  getReportOptions: vi.fn(),
  exportReportExcel: vi.fn(),
  exportReportPdf: vi.fn(),
}))

vi.mock('../../../api/report', () => ({
  listDatasets: mocks.listDatasets,
  getDataset: mocks.getDataset,
  createDataset: mocks.createDataset,
  updateDataset: mocks.updateDataset,
  deleteDataset: mocks.deleteDataset,
  testRunDataset: mocks.testRunDataset,
  getDatasetRules: mocks.getDatasetRules,
  saveDatasetRules: mocks.saveDatasetRules,
  getReportOptions: mocks.getReportOptions,
  exportReportExcel: mocks.exportReportExcel,
  exportReportPdf: mocks.exportReportPdf,
}))

import ReportDatasetView from '../dataset/index.vue'

function dataset(overrides: Partial<DatasetView> = {}): DatasetView {
  return {
    id: 'ds1',
    datasetName: 'S11 客户数据',
    description: '客户明细数据集',
    sqlTemplate:
      'SELECT c.customer_no AS customer_no, c.customer_name AS customer_name FROM crm_customer c WHERE c.deleted = 0 AND c.customer_no >= :minNo',
    params: [
      { name: 'minNo', label: '起始编号', type: 'STRING', defaultValue: null, required: true },
      { name: 'ownerId', label: '负责人', type: 'NUMBER', defaultValue: '1', required: false },
    ],
    fields: [{ name: 'customer_no', label: '客户编号', type: 'STRING' }],
    timeoutSeconds: 15,
    maxRows: 1000,
    cacheSeconds: 30,
    createdBy: '1',
    createdAt: '2026-12-24 22:00:00',
    updatedAt: '2026-12-24 22:00:00',
    ...overrides,
  }
}

function detail(): DatasetDetailView {
  return { dataset: dataset(), rules: [] }
}

function rule(): DatasetRuleView {
  return {
    id: 'rule1',
    roleId: 'r1',
    roleCode: 'S11_SALES',
    roleName: '销售',
    ruleType: 'SELF',
    rowColumn: 'c.owner_id',
    filterExpr: null,
    hiddenColumns: ['remark'],
  }
}

function options(): ReportOptions {
  return {
    roles: [
      { id: '1', code: 'SUPER_ADMIN', name: '超级管理员' },
      { id: 'r1', code: 'S11_SALES', name: '销售' },
    ],
    users: [],
    datasets: [{ id: 'ds1', name: 'S11 客户数据' }],
    dashboards: [],
    dataSource: { active: 'primary', configured: false, url: null, username: null },
  }
}

function runResult(): DatasetRunResult {
  return {
    dataSource: 'report',
    columns: [
      { name: 'customer_no', label: '客户编号', type: 'STRING' },
      { name: 'customer_name', label: '客户名称', type: 'STRING' },
    ],
    rows: [{ customer_no: 'S11-C-001', customer_name: 'S11 甲' }],
    truncated: true,
    rowCount: 1,
    maxRows: 1,
    durationMs: 12,
    cached: false,
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listDatasets.mockResolvedValue({ list: [dataset()], total: 1, page: 1, size: 10 })
  mocks.getDataset.mockResolvedValue(detail())
  mocks.getReportOptions.mockResolvedValue(options())
  mocks.getDatasetRules.mockResolvedValue([rule()])
  mocks.testRunDataset.mockResolvedValue(runResult())
  mocks.saveDatasetRules.mockResolvedValue([rule()])
  mocks.createDataset.mockResolvedValue(dataset({ id: 'ds2', datasetName: 'S11 新数据集' }))
  useAuthStore().permissions = [
    'rpt:dataset:list',
    'rpt:dataset:create',
    'rpt:dataset:update',
    'rpt:dataset:delete',
    'rpt:dataset:execute',
    'rpt:dataset:rule',
    'rpt:export:excel',
    'rpt:export:pdf',
  ]
})

function mountPage() {
  return mount(ReportDatasetView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

function rowButton(wrapper: ReturnType<typeof mountPage>, testid: string, rowId: string) {
  const match = wrapper
    .findAll(`[data-testid="${testid}"]`)
    .find((item) => item.attributes('data-row-id') === rowId)
  if (!match) throw new Error(`row button ${testid} not found for ${rowId}`)
  return match
}

describe('ReportDatasetView (数据集管理)', () => {
  it('test-runs a dataset with bound parameters and shows dataSource / limits / rows', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(wrapper.find('[data-testid="report-dataset-table"]').text()).toContain('S11 客户数据')
    expect(wrapper.text()).toContain('15s / 1000 行 / 30s')

    await rowButton(wrapper, 'dataset-run', 'ds1').trigger('click')
    await flushPromises()
    expect(mocks.getDataset).toHaveBeenCalledWith('ds1')

    // default value is prefilled for ownerId; the required minNo input is filled by the user
    const ownerInput = wrapper.find('[data-testid="run-param-ownerId"]')
    expect((ownerInput.element as HTMLInputElement).value).toBe('1')
    await wrapper.find('[data-testid="run-param-minNo"]').setValue('S11-C-000')
    await wrapper.find('[data-testid="run-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.testRunDataset).toHaveBeenCalledWith('ds1', {
      minNo: 'S11-C-000',
      ownerId: '1',
    })
    const result = wrapper.find('[data-testid="run-result"]')
    expect(result.text()).toContain('数据源：report')
    expect(result.text()).toContain('返回 1 / 上限 1 行')
    expect(result.text()).toContain('已截断')
    expect(result.text()).toContain('客户编号')
    expect(result.text()).toContain('S11-C-001')
    expect(wrapper.find('[data-testid="run-cached"]').text()).toContain('实时查询')
    wrapper.unmount()
  })

  it('loads and saves per-role row/column rules (hidden columns comma list)', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await rowButton(wrapper, 'dataset-rules', 'ds1').trigger('click')
    await flushPromises()
    await nextTick()

    expect(mocks.getDatasetRules).toHaveBeenCalledWith('ds1')
    expect(mocks.getReportOptions).toHaveBeenCalled()
    const dialog = wrapper.find('[data-testid="dataset-rules-dialog"]')
    expect(dialog.text()).toContain('销售')
    expect(dialog.find('[data-testid="rule-hidden-0"]').exists()).toBe(true)
    expect(dialog.text()).toContain('SELF')

    await dialog.find('[data-testid="rule-hidden-0"]').setValue('remark, owner_id')
    await dialog.find('[data-testid="rules-save"]').trigger('click')
    await flushPromises()

    expect(mocks.saveDatasetRules).toHaveBeenCalledWith('ds1', [
      {
        roleId: 'r1',
        ruleType: 'SELF',
        rowColumn: 'c.owner_id',
        filterExpr: null,
        hiddenColumns: ['remark', 'owner_id'],
      },
    ])
    wrapper.unmount()
  })

  it('creates a dataset from the SQL/params/fields editor', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await wrapper.find('[data-testid="dataset-create"]').trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="dataset-edit-dialog"]')
    expect(dialog.exists()).toBe(true)
    await dialog.find('[data-testid="dataset-name-input"]').setValue('S11 新数据集')
    await dialog
      .find('[data-testid="dataset-sql-input"]')
      .setValue('SELECT c.customer_no AS customer_no FROM crm_customer c')

    await dialog.find('[data-testid="dataset-add-param"]').trigger('click')
    await dialog.find('[data-testid="dataset-add-field"]').trigger('click')
    await nextTick()
    const textInputs = dialog.findAll('input')
    const paramName = textInputs.find((input) => input.attributes('placeholder') === '参数名')
    const fieldName = textInputs.find(
      (input) => input.attributes('placeholder') === '列名（结果列别名，小写）',
    )
    expect(paramName).toBeTruthy()
    expect(fieldName).toBeTruthy()
    await paramName!.setValue('minNo')
    await fieldName!.setValue('customer_no')

    await dialog.find('[data-testid="dataset-save"]').trigger('click')
    await flushPromises()

    expect(mocks.createDataset).toHaveBeenCalledTimes(1)
    const payload = mocks.createDataset.mock.calls[0][0]
    expect(payload.datasetName).toBe('S11 新数据集')
    expect(payload.sqlTemplate).toContain('SELECT c.customer_no')
    expect(payload.params).toEqual([
      expect.objectContaining({ name: 'minNo', type: 'STRING', required: false }),
    ])
    expect(payload.fields).toEqual([
      expect.objectContaining({ name: 'customer_no', label: 'customer_no', type: 'STRING' }),
    ])
    expect(payload.timeoutSeconds).toBe(15)
    expect(payload.maxRows).toBe(1000)
    wrapper.unmount()
  })
})
