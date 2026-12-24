import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { nextTick } from 'vue'

const mocks = vi.hoisted(() => ({
  fetchHealth: vi.fn(),
  getHealthErrorMessage: vi.fn((cause: unknown) => String(cause)),
  getUnreadCount: vi.fn(),
  listNotifications: vi.fn(),
  markNotificationRead: vi.fn(),
  markAllNotificationsRead: vi.fn(),
}))

vi.mock('../../api/health', () => ({
  fetchHealth: mocks.fetchHealth,
  getHealthErrorMessage: mocks.getHealthErrorMessage,
}))
vi.mock('../../api/message', () => ({
  getUnreadCount: mocks.getUnreadCount,
  listNotifications: mocks.listNotifications,
  markNotificationRead: mocks.markNotificationRead,
  markAllNotificationsRead: mocks.markAllNotificationsRead,
}))

import { useAppStore } from '../app'
import { useAuthStore } from '../auth'
import { useHealthStore } from '../health'
import { buildNotificationWsUrl, useNotificationStore } from '../notifications'

const UI_PREFS_KEY = 'ep.ui.prefs'

beforeEach(() => {
  setActivePinia(createPinia())
  localStorage.clear()
  sessionStorage.clear()
  Object.values(mocks).forEach((mock) => mock.mockReset())
  mocks.getHealthErrorMessage.mockImplementation((cause: unknown) => String(cause))
  mocks.getUnreadCount.mockResolvedValue({ count: 3 })
  mocks.listNotifications.mockResolvedValue({ list: [], total: 0 })
  mocks.markNotificationRead.mockResolvedValue({})
  mocks.markAllNotificationsRead.mockResolvedValue({ updated: 0 })
})

describe('app store (UI preferences)', () => {
  it('starts with safe defaults and persists dark mode / sidebar / colour changes', () => {
    const app = useAppStore()
    expect(app.dark).toBe(false)
    expect(app.primaryColor).toBe('#2563eb')
    expect(app.sidebarCollapsed).toBe(false)

    app.toggleDark()
    app.setPrimaryColor('#7c3aed')
    app.setPrimaryColor('not-a-colour')
    app.toggleSidebar()
    expect(app.dark).toBe(true)
    expect(app.primaryColor).toBe('#7c3aed')
    expect(app.sidebarCollapsed).toBe(true)

    const stored = JSON.parse(localStorage.getItem(UI_PREFS_KEY) as string)
    expect(stored).toEqual({ dark: true, primaryColor: '#7c3aed', sidebarCollapsed: true })

    app.setDark(false)
    expect(app.dark).toBe(false)
  })

  it('restores valid stored prefs and sanitises invalid values', () => {
    localStorage.setItem(
      UI_PREFS_KEY,
      JSON.stringify({ dark: true, primaryColor: 'red', sidebarCollapsed: true }),
    )
    setActivePinia(createPinia())
    const app = useAppStore()
    expect(app.dark).toBe(true)
    expect(app.primaryColor).toBe('#2563eb')
    expect(app.sidebarCollapsed).toBe(true)
  })
})

describe('health store', () => {
  it('goes idle -> loading -> success and reports UP', async () => {
    const health = useHealthStore()
    expect(health.state).toBe('idle')
    expect(health.isUp).toBe(false)
    let resolve!: (value: unknown) => void
    mocks.fetchHealth.mockReturnValue(new Promise((r) => (resolve = r)))
    const pending = health.check()
    expect(health.state).toBe('loading')
    resolve({ status: 'UP' })
    await pending
    expect(health.state).toBe('success')
    expect(health.isUp).toBe(true)
    expect(health.error).toBeNull()
    expect(health.checkedAt).toBeInstanceOf(Date)
  })

  it('records the error message when the health call fails and ignores stale responses', async () => {
    const health = useHealthStore()
    let rejectFirst!: (error: unknown) => void
    let resolveSecond!: (value: unknown) => void
    mocks.fetchHealth
      .mockReturnValueOnce(new Promise((_r, rej) => (rejectFirst = rej)))
      .mockReturnValueOnce(new Promise((r) => (resolveSecond = r)))
    const first = health.check()
    const second = health.check()
    resolveSecond({ status: 'DOWN' })
    await second
    rejectFirst(new Error('late failure'))
    await first
    expect(health.state).toBe('success')
    expect(health.error).toBeNull()
    expect(health.isUp).toBe(false)

    mocks.fetchHealth.mockRejectedValueOnce(new Error('网络故障'))
    await health.check()
    expect(health.state).toBe('error')
    expect(health.data).toBeNull()
    expect(health.error).toBe('Error: 网络故障')
  })
})

describe('notifications store', () => {
  it('builds an authenticated websocket URL using ws/wss', () => {
    expect(buildNotificationWsUrl('a b')).toBe(
      `ws://${window.location.host}/ws/notifications?token=a%20b`,
    )
  })

  it('reduces push envelopes and ignores malformed frames', () => {
    const store = useNotificationStore()
    store.handlePushMessage('not json')
    store.handlePushMessage(
      JSON.stringify({ type: 'connected', unreadCount: '7', heartbeatSeconds: 15 }),
    )
    expect(store.unread).toBe(7)
    expect(store.unreadText).toBe('7')
    expect(store.heartbeatSeconds).toBe(15)

    store.applyUnread(120)
    expect(store.unreadText).toBe('99+')
    store.applyUnread('')
    store.applyUnread('abc')
    expect(store.unread).toBe(120)

    store.handlePushMessage(JSON.stringify({ type: 'unread', unreadCount: 2 }))
    expect(store.unread).toBe(2)
    expect(store.recent).toEqual([])

    const notif = { id: 'n1', title: 'Hello', isRead: 0 }
    store.handlePushMessage(JSON.stringify({ type: 'notification', data: notif, unreadCount: 3 }))
    expect(store.recent.map((item) => item.id)).toEqual(['n1'])
    expect(store.unread).toBe(3)
    // A duplicate notification id is not prepended twice.
    store.handlePushMessage(JSON.stringify({ type: 'notification', data: notif, unreadCount: 4 }))
    expect(store.recent).toHaveLength(1)
    store.handlePushMessage(JSON.stringify({ type: 'pong' }))
    store.handlePushMessage(JSON.stringify({ type: 'notification', data: null }))
    expect(store.unread).toBe(4)
  })

  it('loads counts/recent list and marks items read', async () => {
    const store = useNotificationStore()
    mocks.listNotifications.mockResolvedValue({
      list: [
        { id: 'a', title: 'A', isRead: 0 },
        { id: 'b', title: 'B', isRead: 0 },
      ],
      total: 2,
    })
    await store.refreshUnread()
    await store.refreshRecent()
    expect(store.unread).toBe(3)
    expect(store.recentLoaded).toBe(true)
    expect(store.recent).toHaveLength(2)

    await store.markRead('a')
    expect(mocks.markNotificationRead).toHaveBeenCalledWith('a')
    expect(store.recent.find((item) => item.id === 'a')?.isRead).toBe(1)
    expect(store.unread).toBe(2)

    await store.markAllRead()
    expect(mocks.markAllNotificationsRead).toHaveBeenCalled()
    expect(store.recent.every((item) => item.isRead === 1)).toBe(true)
    expect(store.unread).toBe(0)
  })

  it('connects, heartbeats, reconnects and resets the socket lifecycle', async () => {
    vi.useFakeTimers()
    class FakeSocket {
      static instances: FakeSocket[] = []
      url: string
      readyState = 0
      sent: string[] = []
      onopen: (() => void) | null = null
      onmessage: ((event: { data: unknown }) => void) | null = null
      onclose: (() => void) | null = null
      onerror: (() => void) | null = null
      constructor(url: string) {
        this.url = url
        FakeSocket.instances.push(this)
      }
      send(payload: string): void {
        this.sent.push(payload)
      }
      close(): void {
        this.readyState = 3
      }
    }
    vi.stubGlobal('WebSocket', FakeSocket)
    const auth = useAuthStore()
    auth.accessToken = 'token-1'
    const store = useNotificationStore()
    store.start()
    await nextTick()
    await Promise.resolve()
    expect(mocks.getUnreadCount).toHaveBeenCalled()
    const socket = FakeSocket.instances[0]
    expect(socket.url).toContain('/ws/notifications?token=token-1')
    expect(store.socketState).toBe('connecting')

    socket.readyState = 1
    socket.onopen?.()
    expect(store.socketState).toBe('open')
    vi.advanceTimersByTime(25_000)
    expect(socket.sent).toEqual([JSON.stringify({ type: 'ping' })])
    socket.onmessage?.({ data: JSON.stringify({ type: 'unread', unreadCount: 9 }) })
    expect(store.unread).toBe(9)

    socket.readyState = 3
    socket.onclose?.()
    expect(store.socketState).toBe('reconnecting')
    vi.advanceTimersByTime(5000)
    expect(FakeSocket.instances).toHaveLength(2)

    store.stop()
    expect(store.socketState).toBe('disconnected')
    store.reset()
    expect(store.unread).toBe(0)
    expect(store.recent).toEqual([])
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })
})
