package com.enterprise.platform.message.notification;

/** Channel abstraction for outbound notifications. Email/SMS are mock implementations. */
public interface Notifier {

  String channel();

  void send(NotificationMessage message);

  record NotificationMessage(
      long tenantId, long receiverId, String title, String content, String channel) {}
}
