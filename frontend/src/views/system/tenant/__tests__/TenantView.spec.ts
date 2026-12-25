import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { DOMWrapper, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../../directives/auth'
import { useAuthStore } from '../../../../stores/auth'
import DictSelect from '../../../../components/DictSelect.vue'
import type { TenantView } from '../../../../types/system'

const mocks = vi.hoisted(() => ({
  listTenants: vi.fn(),
  getTenant: vi.fn(),
  createTenant: vi.fn(),
  updateTenant: vi.fn(),
  updateTenantStatus: vi.fn(),
  purgeTenant: vi.fn(),
  getDictOptions: vi.fn(),
}))

vi.mock('../../../../api/system', () => ({
  listTenants: mocks.listTenants,
  getTenant: mocks.getTenant,
  createTenant: mocks.createTenant,
  updateTenant: mocks.updateTenant,
  updateTenantStatus: mocks.updateTenantStatus,
  purgeTenant: mocks.purgeTenant,
  getDictOptions: mocks.getDictOptions,
}))

import TenantViewPage from '../index.vue'

function tenant(overrides: Partial<TenantView> = {}): TenantView {
  return {
    id: '2',
    tenantCode: 'acme',
    tenantName: 'Acme 租户',
    contactName: '张三',
    contactPhone: '13800000000',
    contactEmail: 'acme@example.com',
    status: 1,
    expireAt: '2099-12-31 23:59:59.000',
    maxUserCount: 50,
    packageCode: 'STANDARD',
    remark: null,
    userCount: 3,
    createdAt: '2026-12-25 10:00:00.000',
    updatedAt: '2026-12-25 10:00:00.000',
    ...overrides,
  }
}

const defaultTenant = tenant({
  id: '1',
  tenantCode: 'default',
  tenantName: '默认租户',
  maxUserCount: 0,
  userCount: 1,
})

let pinia: ReturnType<typeof createPinia>

function dictOptions(dictType: string) {
  if (dictType === 'tenant_status') {
    return [
      { dictValue: '1', dictLabel: '启用' },
      { dictValue: '0', dictLabel: '停用' },
    ]
  }
  if (dictType === 'tenant_package') {
    return [
      { dictValue: 'BASIC', dictLabel: '基础版' },
      { dictValue: 'STANDARD', dictLabel: '标准版' },
      { dictValue: 'ENTERPRISE', dictLabel: '企业版' },
    ]
  }
  return []
}

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listTenants.mockResolvedValue({
    list: [defaultTenant, tenant()],
    total: 2,
    page: 1,
    size: 10,
  })
  mocks.getTenant.mockResolvedValue(tenant())
  mocks.getDictOptions.mockImplementation(async (dictType: string) => dictOptions(dictType))
  mocks.updateTenant.mockResolvedValue(tenant({ tenantName: 'Acme 新名称' }))
  mocks.updateTenantStatus.mockResolvedValue(tenant({ status: 0 }))
  mocks.purgeTenant.mockResolvedValue({
    tenantId: '2',
    tenantCode: 'acme',
    archiveId: 'a1',
    tableCounts: {},
    totalArchivedRows: 1,
    deletedRows: 1,
    purgedAt: '2026-12-25 20:00:00',
  })
  useAuthStore().permissions = [
    'system:tenant:list',
    'system:tenant:create',
    'system:tenant:update',
    'system:tenant:delete',
  ]
})

let mountedWrapper: VueWrapper | undefined

afterEach(() => {
  mountedWrapper?.unmount()
  mountedWrapper = undefined
  document.body.innerHTML = ''
})

function mountPage() {
  mountedWrapper = mount(TenantViewPage, {
    attachTo: document.body,
    global: {
      plugins: [pinia, ElementPlus],
      directives: { auth: vAuth },
    },
  })
  return mountedWrapper
}

function byTestId<T extends Element = HTMLElement>(testId: string): DOMWrapper<T> {
  const found = document.querySelector(`[data-testid="${testId}"]`)
  if (!found) throw new Error(`missing test id: ${testId}`)
  return new DOMWrapper<T>(found as T)
}

describe('SystemTenantView (租户管理)', () => {
  it('renders the tenant page with ProTable, status/package DictSelect filters and dialogs', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(wrapper.find('[data-testid="tenant-page"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="tenant-table"]').text()).toContain('Acme 租户')
    expect(wrapper.find('[data-testid="tenant-table"]').text()).toContain('default')
    expect(mocks.listTenants).toHaveBeenCalledWith({
      page: 1,
      size: 10,
      keyword: undefined,
      status: undefined,
      packageCode: undefined,
    })
    const dictTypes = wrapper.findAllComponents(DictSelect).map((item) => item.props('dictType'))
    expect(dictTypes).toContain('tenant_status')
    expect(dictTypes).toContain('tenant_package')
  })

  it('creates a tenant with the initial admin account fields', async () => {
    mocks.createTenant.mockResolvedValue(tenant({ id: '3', tenantCode: 'acme2' }))
    const wrapper = mountPage()
    await flushPromises()

    await wrapper.find('[data-testid="tenant-create"]').trigger('click')
    await nextTick()
    await byTestId<HTMLInputElement>('tenant-form-code').setValue('acme2')
    await byTestId<HTMLInputElement>('tenant-form-name').setValue('Acme 二租户')
    await byTestId<HTMLInputElement>('tenant-form-admin-password').setValue('Tenant@12345')
    await byTestId('tenant-form-max-users').find('input').setValue('50')
    await byTestId('edit-dialog-confirm').trigger('click')
    await flushPromises()
    await flushPromises()

    expect(mocks.createTenant).toHaveBeenCalledTimes(1)
    const payload = mocks.createTenant.mock.calls[0][0]
    expect(payload.tenantCode).toBe('acme2')
    expect(payload.tenantName).toBe('Acme 二租户')
    expect(payload.adminUsername).toBe('admin')
    expect(payload.adminPassword).toBe('Tenant@12345')
    expect(payload.packageCode).toBe('STANDARD')
    expect(payload.status).toBe(1)
    expect(payload.maxUserCount).toBe(50)
    expect(mocks.listTenants.mock.calls.length).toBeGreaterThanOrEqual(2)
  })

  it('edits a tenant with the detail snapshot and keeps tenantCode read-only', async () => {
    const wrapper = mountPage()
    await flushPromises()

    await wrapper.find('[data-testid="tenant-edit-2"]').trigger('click')
    await flushPromises()
    await nextTick()
    expect(mocks.getTenant).toHaveBeenCalledWith('2')
    const codeInput = byTestId('tenant-form-code')
    expect(codeInput.attributes('disabled')).toBeDefined()

    await byTestId<HTMLInputElement>('tenant-form-name').setValue('Acme 新名称')
    await byTestId('edit-dialog-confirm').trigger('click')
    await flushPromises()
    await flushPromises()

    expect(mocks.updateTenant).toHaveBeenCalledTimes(1)
    expect(mocks.updateTenant.mock.calls[0][0]).toBe('2')
    expect(mocks.updateTenant.mock.calls[0][1]).toMatchObject({
      tenantName: 'Acme 新名称',
      tenantCode: 'acme',
      status: 1,
      maxUserCount: 50,
    })
  })

  it('toggles a tenant status and purges a non-default tenant with a reason', async () => {
    const wrapper = mountPage()
    await flushPromises()

    await wrapper.find('[data-testid="tenant-toggle-2"]').trigger('click')
    await flushPromises()
    expect(mocks.updateTenantStatus).toHaveBeenCalledWith('2', 0)

    // The default tenant has no purge / cannot be disabled in the table UI.
    expect(wrapper.find('[data-testid="tenant-toggle-1"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-testid="tenant-purge-1"]').exists()).toBe(false)

    await wrapper.find('[data-testid="tenant-purge-2"]').trigger('click')
    await nextTick()
    await byTestId<HTMLTextAreaElement>('tenant-purge-reason').setValue('合同到期清理')
    await byTestId('tenant-purge-confirm').trigger('click')
    await flushPromises()
    expect(mocks.purgeTenant).toHaveBeenCalledWith('2', '合同到期清理')
  })
})
