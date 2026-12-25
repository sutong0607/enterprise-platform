import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { DOMWrapper, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../../directives/auth'
import { useAuthStore } from '../../../../stores/auth'
import type { PermissionView } from '../../../../types/system'

const mocks = vi.hoisted(() => ({
  listPermissions: vi.fn(),
  createPermission: vi.fn(),
  updatePermission: vi.fn(),
  deletePermission: vi.fn(),
  getDictOptions: vi.fn(),
  confirmAction: vi.fn(),
}))

vi.mock('../../../../api/system', () => ({
  listPermissions: mocks.listPermissions,
  createPermission: mocks.createPermission,
  updatePermission: mocks.updatePermission,
  deletePermission: mocks.deletePermission,
  getDictOptions: mocks.getDictOptions,
}))

vi.mock('../../../../utils/confirm', () => ({ confirmAction: mocks.confirmAction }))

import PermissionViewPage from '../index.vue'

function permission(overrides: Partial<PermissionView> = {}): PermissionView {
  return {
    id: 'p1',
    permissionCode: 'system:demo:list',
    permissionName: '演示查看',
    module: 'system',
    resource: 'demo',
    action: 'list',
    description: '系统演示权限',
    status: 1,
    ...overrides,
  }
}

const permissions = [
  permission(),
  permission({
    id: 'p2',
    permissionCode: 'system:demo:delete',
    permissionName: '演示删除',
    resource: 'demo',
    action: 'delete',
  }),
  permission({
    id: 'p3',
    permissionCode: 'crm:customer:export',
    permissionName: '客户导出',
    module: 'crm',
    resource: 'customer',
    action: 'export',
  }),
]

beforeEach(() => {
  setActivePinia(createPinia())
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listPermissions.mockResolvedValue(permissions)
  mocks.getDictOptions.mockResolvedValue([
    { dictValue: '1', dictLabel: '启用' },
    { dictValue: '0', dictLabel: '停用' },
  ])
  mocks.confirmAction.mockResolvedValue(true)
  useAuthStore().permissions = [
    'system:permission:list',
    'system:permission:create',
    'system:permission:update',
    'system:permission:delete',
  ]
})

let mountedWrapper: VueWrapper | undefined

afterEach(() => {
  mountedWrapper?.unmount()
  mountedWrapper = undefined
  document.body.innerHTML = ''
})

function mountPage() {
  mountedWrapper = mount(PermissionViewPage, {
    attachTo: document.body,
    global: {
      plugins: [ElementPlus],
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

describe('SystemPermissionView (权限点管理)', () => {
  it('loads and groups permission points by module', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(wrapper.find('[data-testid="permission-page"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="permission-summary"]').text()).toContain('3 个权限点')
    expect(wrapper.find('[data-testid="permission-group-system"]').text()).toContain(
      'system:demo:list',
    )
    expect(wrapper.find('[data-testid="permission-group-crm"]').text()).toContain(
      'crm:customer:export',
    )
    expect(mocks.listPermissions).toHaveBeenCalledTimes(1)
  })

  it('creates a permission point with the three-part code', async () => {
    mocks.createPermission.mockResolvedValue(
      permission({
        id: 'p4',
        permissionCode: 's15b:demo:view',
        permissionName: 'S15B 查看',
        module: 's15b',
        resource: 'demo',
        action: 'view',
      }),
    )
    const wrapper = mountPage()
    await flushPromises()

    await wrapper.find('[data-testid="permission-create"]').trigger('click')
    await nextTick()
    await byTestId<HTMLInputElement>('permission-form-code').setValue('s15b:demo:view')
    await byTestId<HTMLInputElement>('permission-form-name').setValue('S15B 查看')
    await byTestId<HTMLTextAreaElement>('permission-form-description').setValue('新增权限点')
    await byTestId('edit-dialog-confirm').trigger('click')
    await flushPromises()
    await flushPromises()

    expect(mocks.createPermission).toHaveBeenCalledTimes(1)
    expect(mocks.createPermission.mock.calls[0][0]).toMatchObject({
      permissionCode: 's15b:demo:view',
      permissionName: 'S15B 查看',
      description: '新增权限点',
      status: 1,
    })
    expect(mocks.listPermissions.mock.calls.length).toBeGreaterThanOrEqual(2)
  })

  it('edits name/description/status only (permissionCode is disabled) and deletes after confirm', async () => {
    mocks.updatePermission.mockResolvedValue(permission({ permissionName: '演示查看-改' }))
    mocks.deletePermission.mockResolvedValue(undefined)
    const wrapper = mountPage()
    await flushPromises()

    await wrapper.find('[data-testid="permission-edit-p1"]').trigger('click')
    await nextTick()
    const codeInput = byTestId('permission-form-code')
    expect(codeInput.attributes('disabled')).toBeDefined()
    await byTestId<HTMLInputElement>('permission-form-name').setValue('演示查看-改')
    await byTestId('edit-dialog-confirm').trigger('click')
    await flushPromises()
    await flushPromises()

    expect(mocks.updatePermission).toHaveBeenCalledTimes(1)
    expect(mocks.updatePermission.mock.calls[0][0]).toBe('p1')
    expect(mocks.updatePermission.mock.calls[0][1]).toEqual({
      permissionName: '演示查看-改',
      description: '系统演示权限',
      status: 1,
    })

    await wrapper.find('[data-testid="permission-delete-p2"]').trigger('click')
    await flushPromises()
    expect(mocks.confirmAction).toHaveBeenCalledTimes(1)
    expect(mocks.deletePermission).toHaveBeenCalledWith('p2')
  })
})
