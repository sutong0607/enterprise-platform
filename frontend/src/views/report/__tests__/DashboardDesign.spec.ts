import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type {
  DashboardPreviewView,
  DashboardSavePayload,
  DashboardView,
  ReportOptions,
  WidgetView,
} from '../../../types/report'

const state = vi.hoisted(() => ({ query: {} as Record<string, string> }))

const mocks = vi.hoisted(() => ({
  getReportOptions: vi.fn(),
  getDashboard: vi.fn(),
  createDashboard: vi.fn(),
  updateDashboard: vi.fn(),
  previewAdhoc: vi.fn(),
  publishDashboard: vi.fn(),
  shareDashboard: vi.fn(),
}))

vi.mock('../../../api/report', () => ({
  getReportOptions: mocks.getReportOptions,
  getDashboard: mocks.getDashboard,
  createDashboard: mocks.createDashboard,
  updateDashboard: mocks.updateDashboard,
  previewAdhoc: mocks.previewAdhoc,
  publishDashboard: mocks.publishDashboard,
  shareDashboard: mocks.shareDashboard,
}))

vi.mock('vue-router', () => ({ useRoute: () => ({ query: state.query }) }))

import DesignerView from '../dashboard/design.vue'

function options(): ReportOptions {
  return {
    roles: [{ id: '1', code: 'SUPER_ADMIN', name: '超级管理员' }],
    users: [],
    datasets: [
      { id: 'ds1', name: 'S11 客户数据' },
      { id: 'ds2', name: 'S11 指标数据' },
    ],
    dashboards: [],
    dataSource: { active: 'primary', configured: false, url: null, username: null },
  }
}

function widgetView(overrides: Partial<WidgetView> = {}): WidgetView {
  return {
    id: 'w1',
    title: '客户总数',
    widgetType: 'METRIC',
    datasetId: 'ds1',
    datasetName: 'S11 客户数据',
    params: { ownerId: '1' },
    fieldMap: { valueField: 'total' },
    options: { showLegend: true, smooth: true },
    x: 0,
    y: 0,
    w: 3,
    h: 2,
    ...overrides,
  }
}

function dashboardFromPayload(id: string, payload: DashboardSavePayload): DashboardView {
  return {
    id,
    dashboardName: payload.dashboardName,
    description: payload.description ?? null,
    gridCols: payload.gridCols ?? 12,
    status: 'DRAFT',
    visibleRoleIds: payload.visibleRoleIds ?? [],
    refreshSeconds: payload.refreshSeconds ?? 0,
    cacheSeconds: payload.cacheSeconds ?? 60,
    shareEnabled: false,
    shareToken: null,
    publishedAt: null,
    createdAt: '2026-12-24 22:00:00',
    updatedAt: '2026-12-24 22:00:00',
    widgets: (payload.widgets ?? []).map((widget, index) => ({
      id: `w${index + 1}`,
      title: widget.title,
      widgetType: widget.widgetType,
      datasetId: widget.datasetId,
      datasetName: 'S11 客户数据',
      params: widget.params,
      fieldMap: widget.fieldMap,
      options: widget.options,
      x: widget.x,
      y: widget.y,
      w: widget.w,
      h: widget.h,
    })),
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  state.query = {}
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.getReportOptions.mockResolvedValue(options())
  mocks.createDashboard.mockImplementation(async (payload: DashboardSavePayload) =>
    dashboardFromPayload('d-new', payload),
  )
  mocks.updateDashboard.mockImplementation(async (id: string, payload: DashboardSavePayload) =>
    dashboardFromPayload(id, payload),
  )
  useAuthStore().permissions = [
    'rpt:dashboard:list',
    'rpt:dashboard:create',
    'rpt:dashboard:update',
    'rpt:dashboard:publish',
    'rpt:dashboard:share',
    'rpt:dataset:execute',
  ]
})

function mountPage() {
  return mount(DesignerView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

async function clickPalette(wrapper: ReturnType<typeof mountPage>, type: string) {
  await wrapper.find(`[data-testid="palette-${type}"]`).trigger('click')
  await nextTick()
}

describe('ReportDashboardDesignView (看板设计器)', () => {
  it('adds widgets from the palette, edits attributes and saves a new dashboard with widgets', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()
    expect(mocks.getReportOptions).toHaveBeenCalled()

    await wrapper.find('[data-testid="designer-name"]').setValue('S11 销售看板')
    await clickPalette(wrapper, 'TABLE')
    expect(wrapper.findAll('[data-testid="designer-widget"]')).toHaveLength(1)
    await wrapper.find('[data-testid="prop-title"]').setValue('客户明细')

    await clickPalette(wrapper, 'METRIC')
    expect(wrapper.findAll('[data-testid="designer-widget"]')).toHaveLength(2)
    await wrapper.find('[data-testid="prop-title"]').setValue('客户总数')
    await wrapper.find('[data-testid="prop-value"]').setValue('total')
    await wrapper.find('[data-testid="prop-params"]').setValue('{"ownerId":"1"}')
    await wrapper.find('[data-testid="designer-visible-roles"]').exists()

    await wrapper.find('[data-testid="designer-save"]').trigger('click')
    await flushPromises()

    expect(mocks.createDashboard).toHaveBeenCalledTimes(1)
    const payload = mocks.createDashboard.mock.calls[0][0] as DashboardSavePayload
    expect(payload.dashboardName).toBe('S11 销售看板')
    expect(payload.gridCols).toBe(12)
    expect(payload.visibleRoleIds).toEqual([])
    expect(payload.widgets).toHaveLength(2)
    expect(payload.widgets?.[0]).toMatchObject({
      title: '客户明细',
      widgetType: 'TABLE',
      datasetId: 'ds1',
      params: {},
      x: 0,
      w: 12,
      h: 4,
    })
    expect(payload.widgets?.[1]).toMatchObject({
      title: '客户总数',
      widgetType: 'METRIC',
      datasetId: 'ds1',
      params: { ownerId: '1' },
      fieldMap: { valueField: 'total' },
      options: { showLegend: true, smooth: true },
    })
    // the created dashboard id is kept: a second save updates the same dashboard
    await wrapper.find('[data-testid="designer-name"]').setValue('S11 销售看板 v2')
    await wrapper.find('[data-testid="designer-save"]').trigger('click')
    await flushPromises()
    expect(mocks.updateDashboard).toHaveBeenCalledTimes(1)
    expect(mocks.updateDashboard.mock.calls[0][0]).toBe('d-new')
    expect((mocks.updateDashboard.mock.calls[0][1] as DashboardSavePayload).dashboardName).toBe(
      'S11 销售看板 v2',
    )
    wrapper.unmount()
  })

  it('loads an existing dashboard, lets the property panel edit a widget and saves via update', async () => {
    state.query = { id: 'd1' }
    mocks.getDashboard.mockResolvedValue({
      id: 'd1',
      dashboardName: 'S11 已有看板',
      description: '已有看板',
      gridCols: 12,
      status: 'DRAFT',
      visibleRoleIds: ['1'],
      refreshSeconds: 30,
      cacheSeconds: 60,
      shareEnabled: false,
      shareToken: null,
      publishedAt: null,
      createdAt: '2026-12-24 22:00:00',
      updatedAt: '2026-12-24 22:00:00',
      widgets: [widgetView()],
    })

    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(mocks.getDashboard).toHaveBeenCalledWith('d1')
    expect((wrapper.find('[data-testid="designer-name"]').element as HTMLInputElement).value).toBe(
      'S11 已有看板',
    )
    expect(wrapper.findAll('[data-testid="designer-widget"]')).toHaveLength(1)
    expect((wrapper.find('[data-testid="prop-title"]').element as HTMLInputElement).value).toBe(
      '客户总数',
    )

    await wrapper.find('[data-testid="prop-title"]').setValue('客户总数（改）')
    await wrapper.find('[data-testid="prop-params"]').setValue('{"ownerId":"2"}')
    await wrapper.find('[data-testid="designer-save"]').trigger('click')
    await flushPromises()

    expect(mocks.updateDashboard).toHaveBeenCalledTimes(1)
    expect(mocks.updateDashboard.mock.calls[0][0]).toBe('d1')
    const payload = mocks.updateDashboard.mock.calls[0][1] as DashboardSavePayload
    expect(payload.dashboardName).toBe('S11 已有看板')
    expect(payload.visibleRoleIds).toEqual(['1'])
    expect(payload.refreshSeconds).toBe(30)
    expect(payload.cacheSeconds).toBe(60)
    expect(payload.widgets).toHaveLength(1)
    expect(payload.widgets?.[0]).toMatchObject({
      title: '客户总数（改）',
      widgetType: 'METRIC',
      datasetId: 'ds1',
      params: { ownerId: '2' },
      fieldMap: { valueField: 'total' },
    })
    expect(mocks.createDashboard).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('previews unsaved widgets through the ad-hoc preview endpoint', async () => {
    const preview: DashboardPreviewView = {
      dashboardId: null,
      dashboardName: '未保存预览',
      gridCols: 12,
      refreshSeconds: 0,
      cacheSeconds: 60,
      widgets: [widgetView({ id: null, title: '表格', widgetType: 'TABLE', params: {} })],
      results: [
        {
          widgetId: null,
          title: '表格',
          widgetType: 'TABLE',
          fieldMap: {},
          options: {},
          data: {
            dataSource: 'primary',
            columns: [{ name: 'customer_no', label: '客户编号', type: 'STRING' }],
            rows: [{ customer_no: 'S11-C-009' }],
            truncated: false,
            rowCount: 1,
            maxRows: 1000,
            durationMs: 3,
            cached: false,
          },
          error: null,
        },
      ],
    }
    mocks.previewAdhoc.mockResolvedValue(preview)

    const wrapper = mountPage()
    await flushPromises()
    await wrapper.find('[data-testid="designer-name"]').setValue('草稿看板')
    await clickPalette(wrapper, 'TABLE')
    await wrapper.find('[data-testid="designer-preview"]').trigger('click')
    await flushPromises()
    await nextTick()

    expect(mocks.previewAdhoc).toHaveBeenCalledTimes(1)
    const arg = mocks.previewAdhoc.mock.calls[0][0]
    expect(arg.gridCols).toBe(12)
    expect(arg.widgets).toHaveLength(1)
    expect(arg.widgets[0]).toMatchObject({ widgetType: 'TABLE', datasetId: 'ds1' })
    const dialog = wrapper.find('[data-testid="designer-preview-dialog"]')
    expect(dialog.text()).toContain('表格')
    expect(dialog.text()).toContain('S11-C-009')
    wrapper.unmount()
  })
})
