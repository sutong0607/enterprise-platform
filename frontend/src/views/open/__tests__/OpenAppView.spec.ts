import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { OpenAppView as OpenApp } from '../../../types/open'

const mocks = vi.hoisted(() => ({
  listOpenApps: vi.fn(),
  createOpenApp: vi.fn(),
  updateOpenApp: vi.fn(),
  deleteOpenApp: vi.fn(),
  disableOpenApp: vi.fn(),
  enableOpenApp: vi.fn(),
  rotateOpenAppSecret: vi.fn(),
}))

vi.mock('../../../api/open', () => ({
  listOpenApps: mocks.listOpenApps,
  createOpenApp: mocks.createOpenApp,
  updateOpenApp: mocks.updateOpenApp,
  deleteOpenApp: mocks.deleteOpenApp,
  disableOpenApp: mocks.disableOpenApp,
  enableOpenApp: mocks.enableOpenApp,
  rotateOpenAppSecret: mocks.rotateOpenAppSecret,
}))

import OpenAppView from '../app/index.vue'

function app(overrides: Partial<OpenApp> = {}): OpenApp {
  return {
    id: 'app1',
    appName: 'S12 签名应用',
    appKey: 'ak_live_1234567890',
    secretPrefix: 'sk_live_',
    description: '开放平台应用',
    redirectUris: ['https://partner.example.com/callback'],
    scopes: ['profile', 'crm.read'],
    rateLimitPerMinute: 60,
    status: 'ENABLED',
    ownerId: '1',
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
  mocks.listOpenApps.mockResolvedValue({ list: [app()], total: 1, page: 1, size: 10 })
  useAuthStore().permissions = [
    'open:app:list',
    'open:app:create',
    'open:app:update',
    'open:app:delete',
  ]
})

function mountPage() {
  return mount(OpenAppView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

describe('OpenAppView (开放平台应用管理)', () => {
  it('lists apps, creates one and reveals the one-time AppSecret', async () => {
    mocks.createOpenApp.mockResolvedValue({
      app: app({ id: 'app2', appName: 'S12 新应用', appKey: 'ak_new_key' }),
      appSecret: 'sk_only_shown_once_abcdef',
    })
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(wrapper.find('[data-testid="open-app-table"]').text()).toContain('S12 签名应用')
    expect(wrapper.find('[data-testid="open-app-key"]').text()).toBe('ak_live_1234567890')
    expect(wrapper.text()).not.toContain('sk_only_shown_once_abcdef')
    expect(mocks.listOpenApps).toHaveBeenCalledWith({
      page: 1,
      size: 10,
      keyword: undefined,
      status: undefined,
    })

    await wrapper.find('[data-testid="open-app-create"]').trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="open-app-dialog"]')
    expect(dialog.exists()).toBe(true)
    await dialog.find('[data-testid="open-app-name-input"]').setValue('S12 新应用')
    await dialog
      .find('[data-testid="open-app-redirects-input"]')
      .setValue('https://partner.example.com/callback\nhttps://partner.example.com/alt')
    await dialog.find('[data-testid="open-app-description-input"]').setValue(' 新应用说明 ')
    await dialog.find('[data-testid="open-app-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.createOpenApp).toHaveBeenCalledTimes(1)
    const payload = mocks.createOpenApp.mock.calls[0][0]
    expect(payload.appName).toBe('S12 新应用')
    expect(payload.description).toBe('新应用说明')
    expect(payload.redirectUris).toEqual([
      'https://partner.example.com/callback',
      'https://partner.example.com/alt',
    ])
    expect(payload.scopes).toEqual(['profile'])
    expect(payload.rateLimitPerMinute).toBe(60)

    expect(wrapper.find('[data-testid="open-app-secret"]').text()).toBe('sk_only_shown_once_abcdef')
    expect(wrapper.find('[data-testid="open-app-secret-dialog"]').text()).toContain(
      '只在此刻显示一次',
    )
    expect(mocks.listOpenApps.mock.calls.length).toBeGreaterThanOrEqual(2)
  })

  it('edits an app with its callback whitelist and does not expose any secret field', async () => {
    mocks.updateOpenApp.mockResolvedValue(app({ appName: 'S12 改名应用', rateLimitPerMinute: 120 }))
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    const editButton = wrapper
      .findAll('[data-testid="open-app-edit"]')
      .find((item) => item.attributes('data-row-id') === 'app1')
    if (!editButton) throw new Error('edit button for app1 not found')
    await editButton.trigger('click')
    await nextTick()
    const dialog = wrapper.find('[data-testid="open-app-dialog"]')
    expect(
      (dialog.find('[data-testid="open-app-name-input"]').element as HTMLInputElement).value,
    ).toBe('S12 签名应用')
    expect(dialog.find('[data-testid="open-app-redirects-input"]').element).toHaveProperty(
      'value',
      'https://partner.example.com/callback',
    )

    await dialog.find('[data-testid="open-app-name-input"]').setValue('S12 改名应用')
    await dialog.find('[data-testid="open-app-ratelimit-input"] input').setValue('120')
    await dialog.find('[data-testid="open-app-submit"]').trigger('click')
    await flushPromises()

    expect(mocks.updateOpenApp).toHaveBeenCalledTimes(1)
    expect(mocks.updateOpenApp.mock.calls[0][0]).toBe('app1')
    expect(mocks.updateOpenApp.mock.calls[0][1]).toMatchObject({
      appName: 'S12 改名应用',
      redirectUris: ['https://partner.example.com/callback'],
      scopes: ['profile', 'crm.read'],
      rateLimitPerMinute: 120,
    })
    expect(wrapper.find('[data-testid="open-app-secret-dialog"]').exists()).toBe(false)
  })
})
