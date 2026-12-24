import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  getUnreadCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
} from '../api/message'
import type { NotificationView } from '../types/ops'
import { useAuthStore } from './auth'

export function buildNotificationWsUrl(token: string): string {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${window.location.host}/ws/notifications?token=${encodeURIComponent(token)}`
}

interface PushEnvelope {
  type?: string
  data?: Partial<NotificationView> | null
  unreadCount?: number | string | null
  heartbeatSeconds?: number
}

export const useNotificationStore = defineStore('notifications', () => {
  const unread = ref(0)
  const recent = ref<NotificationView[]>([])
  const recentLoaded = ref(false)
  const socketState = ref<'disconnected' | 'connecting' | 'open' | 'reconnecting'>('disconnected')
  const heartbeatSeconds = ref(25)
  const reconnectDelay = ref(5000)

  let socket: WebSocket | null = null
  let heartbeatTimer: ReturnType<typeof setInterval> | null = null
  let reconnectTimer: ReturnType<typeof setTimeout> | null = null
  let reconnectAttempts = 0
  let started = false
  let stoppedByUser = false

  const unreadText = computed(() => (unread.value > 99 ? '99+' : String(unread.value)))

  function applyUnread(value: number | string | null | undefined): void {
    if (value === null || value === undefined || value === '') return
    const numeric = Number(value)
    if (Number.isFinite(numeric) && numeric >= 0) unread.value = numeric
  }

  async function refreshUnread(): Promise<void> {
    const result = await getUnreadCount()
    applyUnread(result.count)
  }

  async function refreshRecent(): Promise<void> {
    const result = await listNotifications({ page: 1, size: 10 })
    recent.value = result.list ?? []
    recentLoaded.value = true
  }

  async function markRead(id: string): Promise<void> {
    await markNotificationRead(id)
    recent.value = recent.value.map((item) => (item.id === id ? { ...item, isRead: 1 } : item))
    applyUnread(Math.max(0, unread.value - 1))
  }

  async function markAllRead(): Promise<void> {
    await markAllNotificationsRead()
    recent.value = recent.value.map((item) => ({ ...item, isRead: 1 }))
    unread.value = 0
  }

  /** Pure reducer for WebSocket frames; also used by unit tests without a socket. */
  function handlePushMessage(raw: string): void {
    let envelope: PushEnvelope
    try {
      envelope = JSON.parse(raw) as PushEnvelope
    } catch {
      return
    }
    if (!envelope || typeof envelope !== 'object') return
    if (envelope.type === 'connected') {
      applyUnread(envelope.unreadCount)
      if (typeof envelope.heartbeatSeconds === 'number' && envelope.heartbeatSeconds > 0) {
        heartbeatSeconds.value = envelope.heartbeatSeconds
      }
      return
    }
    if (envelope.type === 'unread') {
      applyUnread(envelope.unreadCount)
      return
    }
    if (envelope.type === 'notification' && envelope.data) {
      const data = envelope.data as NotificationView
      if (data.id && !recent.value.some((item) => item.id === data.id)) {
        recent.value = [data, ...recent.value].slice(0, 10)
      }
      applyUnread(envelope.unreadCount)
      return
    }
    if (envelope.type === 'pong') return
  }

  function clearTimers(): void {
    if (heartbeatTimer) {
      clearInterval(heartbeatTimer)
      heartbeatTimer = null
    }
    if (reconnectTimer) {
      clearTimeout(reconnectTimer)
      reconnectTimer = null
    }
  }

  function openSocket(): void {
    if (stoppedByUser || socket) return
    if (typeof WebSocket === 'undefined') return
    const auth = useAuthStore()
    if (!auth.accessToken) return
    socketState.value = reconnectAttempts > 0 ? 'reconnecting' : 'connecting'
    let ws: WebSocket
    try {
      ws = new WebSocket(buildNotificationWsUrl(auth.accessToken))
    } catch {
      scheduleReconnect()
      return
    }
    socket = ws
    ws.onopen = () => {
      if (socket !== ws) return
      socketState.value = 'open'
      reconnectAttempts = 0
      startHeartbeat()
    }
    ws.onmessage = (event) => {
      if (socket !== ws) return
      if (typeof event.data === 'string') handlePushMessage(event.data)
    }
    ws.onclose = () => {
      if (socket !== ws) return
      socket = null
      stopHeartbeat()
      if (!stoppedByUser) scheduleReconnect()
    }
    ws.onerror = () => {
      if (socket === ws) ws.close()
    }
  }

  function startHeartbeat(): void {
    stopHeartbeat()
    heartbeatTimer = setInterval(() => {
      if (socket && socket.readyState === 1) {
        socket.send(JSON.stringify({ type: 'ping' }))
      }
    }, heartbeatSeconds.value * 1000)
  }

  function stopHeartbeat(): void {
    if (heartbeatTimer) {
      clearInterval(heartbeatTimer)
      heartbeatTimer = null
    }
  }

  function scheduleReconnect(): void {
    socketState.value = 'reconnecting'
    if (stoppedByUser || !started || reconnectTimer) return
    const delay = Math.min(30000, reconnectDelay.value * 2 ** Math.min(reconnectAttempts, 3))
    reconnectAttempts += 1
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null
      openSocket()
    }, delay)
  }

  /** Called after login: fetch counters/recent list, then open the authenticated socket. */
  function start(): void {
    stoppedByUser = false
    started = true
    void refreshUnread().catch(() => undefined)
    void refreshRecent().catch(() => undefined)
    openSocket()
  }

  function stop(): void {
    stoppedByUser = true
    started = false
    clearTimers()
    const ws = socket
    socket = null
    if (ws) ws.close()
    socketState.value = 'disconnected'
    reconnectAttempts = 0
  }

  function reset(): void {
    stop()
    unread.value = 0
    recent.value = []
    recentLoaded.value = false
  }

  return {
    unread,
    recent,
    recentLoaded,
    socketState,
    heartbeatSeconds,
    unreadText,
    applyUnread,
    refreshUnread,
    refreshRecent,
    markRead,
    markAllRead,
    handlePushMessage,
    start,
    stop,
    reset,
  }
})
