import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'

const mocks = vi.hoisted(() => ({
  getUnreadCount: vi.fn(),
  listNotifications: vi.fn(),
  markNotificationRead: vi.fn(),
  markAllNotificationsRead: vi.fn(),
  push: vi.fn(),
}))

vi.mock('../../api/message', () => ({
  getUnreadCount: mocks.getUnreadCount,
  listNotifications: mocks.listNotifications,
  markNotificationRead: mocks.markNotificationRead,
  markAllNotificationsRead: mocks.markAllNotificationsRead,
}))
vi.mock('vue-router', async (importOriginal) => {
  const actual = await importOriginal<typeof import('vue-router')>()
  return { ...actual, useRouter: () => ({ push: mocks.push }) }
})

import NotificationBell from '../NotificationBell.vue'
import { useNotificationStore } from '../../stores/notifications'

function notification(id: string, isRead = 0) {
  return {
    id,
    receiverId: '1',
    senderId: '1',
    notificationType: 'SYSTEM',
    channel: 'SITE',
    title: `消息 ${id}`,
    content: '内容',
    isRead,
    readAt: null,
    bizType: null,
    bizId: '0',
    linkUrl: '/ops/notification',
    createdAt: '2026-12-24 13:00:00',
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  mocks.getUnreadCount.mockReset().mockResolvedValue({ count: 3 })
  mocks.listNotifications.mockReset().mockResolvedValue({
    list: [notification('n-1'), notification('n-2', 1)],
    total: 2,
    page: 1,
    size: 10,
  })
  mocks.markAllNotificationsRead.mockReset().mockResolvedValue({ updated: 3 })
  mocks.push.mockReset()
})

describe('NotificationBell', () => {
  it('shows the unread badge from the API and updates it from push envelopes', async () => {
    const store = useNotificationStore()
    await store.refreshUnread()
    const wrapper = mount(NotificationBell, {
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()
    await nextTick()

    const badge = wrapper.find('[data-testid="notification-badge"] .el-badge__content')
    expect(badge.exists()).toBe(true)
    expect(badge.text()).toBe('3')
    expect(wrapper.find('[data-testid="notification-bell"]').attributes('aria-label')).toContain(
      '3',
    )

    store.handlePushMessage(
      JSON.stringify({
        type: 'notification',
        data: notification('n-3'),
        unreadCount: 4,
      }),
    )
    await nextTick()
    expect(store.unread).toBe(4)
    expect(wrapper.find('[data-testid="notification-badge"] .el-badge__content').text()).toBe('4')

    store.handlePushMessage(JSON.stringify({ type: 'unread', unreadCount: '0' }))
    await nextTick()
    expect(store.unread).toBe(0)
    expect(wrapper.find('[data-testid="notification-badge"] .el-badge__content').exists()).toBe(
      false,
    )
  })

  it('marks all notifications read and clears the badge', async () => {
    const store = useNotificationStore()
    store.applyUnread(3)
    const wrapper = mount(NotificationBell, {
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()
    await store.markAllRead()
    await flushPromises()
    await nextTick()

    expect(mocks.markAllNotificationsRead).toHaveBeenCalledTimes(1)
    expect(store.unread).toBe(0)
    expect(wrapper.find('[data-testid="notification-badge"] .el-badge__content').exists()).toBe(
      false,
    )
  })
})
