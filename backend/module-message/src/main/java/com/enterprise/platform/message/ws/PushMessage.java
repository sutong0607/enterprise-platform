package com.enterprise.platform.message.ws;

/**
 * JSON envelope pushed over the notification WebSocket (also transported through Redis Pub/Sub).
 */
public record PushMessage(
    long tenantId, long userId, String type, NotificationData data, long unreadCount) {

  public record NotificationData(
      Long id,
      String title,
      String content,
      String notificationType,
      String linkUrl,
      String createdAt) {}
}
