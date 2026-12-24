import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import type { PreferenceItem } from '../../../../types/ops'

const mocks = vi.hoisted(() => ({
  getPreferences: vi.fn(),
  updatePreferences: vi.fn(),
  getDictOptions: vi.fn(),
}))

vi.mock('../../../../api/message', () => ({
  getPreferences: mocks.getPreferences,
  updatePreferences: mocks.updatePreferences,
}))
vi.mock('../../../../api/system', () => ({ getDictOptions: mocks.getDictOptions }))

import NotificationSettingsView from '../index.vue'

const types = ['SYSTEM', 'TODO']
const channels = ['SITE', 'EMAIL', 'SMS']

function matrix(): PreferenceItem[] {
  return types.flatMap((type) =>
    channels.map((channel) => ({ notificationType: type, channel, enabled: true })),
  )
}

function dictRows(dictType: string, entries: Array<[string, string]>) {
  return entries.map(([dictValue, dictLabel], index) => ({
    id: `${dictType}-${index}`,
    dictType,
    dictLabel,
    dictValue,
    cssClass: null,
    listClass: null,
    isDefault: 0,
    sortNo: index * 10,
    status: 1,
    remark: null,
    createdAt: null,
    updatedAt: null,
  }))
}

beforeEach(() => {
  setActivePinia(createPinia())
  mocks.getPreferences.mockReset().mockResolvedValue(matrix())
  mocks.updatePreferences.mockReset().mockImplementation(async (items: PreferenceItem[]) => items)
  mocks.getDictOptions.mockReset().mockImplementation(async (dictType: string) => {
    if (dictType === 'notification_type') {
      return dictRows(dictType, [
        ['SYSTEM', '系统通知'],
        ['TODO', '待办提醒'],
      ])
    }
    return dictRows(dictType, [
      ['SITE', '站内信'],
      ['EMAIL', '邮件'],
      ['SMS', '短信'],
    ])
  })
})

describe('NotificationSettings page (通知设置)', () => {
  it('renders the type x channel matrix from the dictionary API and preferences API', async () => {
    const wrapper = mount(NotificationSettingsView, {
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()
    await nextTick()

    expect(mocks.getDictOptions).toHaveBeenCalledWith('notification_type')
    expect(mocks.getDictOptions).toHaveBeenCalledWith('notification_channel')
    expect(mocks.getPreferences).toHaveBeenCalledTimes(1)
    expect(wrapper.find('[data-testid="notif-settings-table"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('系统通知')
    expect(wrapper.text()).toContain('站内信')
    expect(wrapper.findAll('[data-testid^="notif-pref-"]').length).toBe(6)
  })

  it('toggles a switch and submits the full matrix via updatePreferences', async () => {
    const wrapper = mount(NotificationSettingsView, {
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()
    await nextTick()

    const target = wrapper.find('[data-testid="notif-pref-SYSTEM-SITE"]')
    await target.trigger('click')
    await nextTick()
    await wrapper.find('[data-testid="notif-settings-save"]').trigger('click')
    await flushPromises()

    expect(mocks.updatePreferences).toHaveBeenCalledTimes(1)
    const payload = mocks.updatePreferences.mock.calls[0][0] as PreferenceItem[]
    expect(payload).toHaveLength(6)
    expect(
      payload.find((item) => item.notificationType === 'SYSTEM' && item.channel === 'SITE')
        ?.enabled,
    ).toBe(false)
    expect(
      payload.find((item) => item.notificationType === 'TODO' && item.channel === 'SMS')?.enabled,
    ).toBe(true)
  })

  it('shows an error with a working retry button when preferences fail to load', async () => {
    mocks.getPreferences.mockRejectedValueOnce(new Error('偏好加载失败'))
    const wrapper = mount(NotificationSettingsView, {
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()
    await nextTick()

    expect(wrapper.text()).toContain('偏好加载失败')
    expect(wrapper.find('[data-testid="notif-settings-retry"]').exists()).toBe(true)
    await wrapper.find('[data-testid="notif-settings-retry"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="notif-settings-table"]').exists()).toBe(true)
  })
})
