package com.enterprise.platform.message.ws;

import com.enterprise.platform.message.config.MessageProperties;
import com.enterprise.platform.message.service.NotificationService;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Raw WebSocket handler: registers authenticated sessions, answers ping, pushes on connect. */
@Component
public class NotificationWebSocketHandler extends TextWebSocketHandler {

  private final NotificationSessionRegistry registry;
  private final NotificationService notificationService;
  private final MessageProperties properties;

  public NotificationWebSocketHandler(
      NotificationSessionRegistry registry,
      NotificationService notificationService,
      MessageProperties properties) {
    this.registry = registry;
    this.notificationService = notificationService;
    this.properties = properties;
  }

  @Override
  public void afterConnectionEstablished(WebSocketSession session) throws Exception {
    long userId = userId(session);
    long tenantId = tenantId(session);
    registry.add(tenantId, userId, session);
    long unread;
    try {
      unread = notificationService.unreadCountFor(tenantId, userId);
    } catch (RuntimeException ex) {
      unread = -1;
    }
    String connected =
        "{\"type\":\"connected\",\"userId\":"
            + userId
            + ",\"unreadCount\":"
            + unread
            + ",\"heartbeatSeconds\":"
            + properties.heartbeatSeconds()
            + "}";
    synchronized (session) {
      session.sendMessage(new TextMessage(connected));
    }
  }

  @Override
  protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
    String payload = message.getPayload();
    if (payload != null && payload.contains("ping")) {
      synchronized (session) {
        session.sendMessage(new TextMessage("{\"type\":\"pong\"}"));
      }
    }
  }

  @Override
  public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
    registry.remove(tenantId(session), userId(session), session);
  }

  @Override
  public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
    registry.remove(tenantId(session), userId(session), session);
    if (session.isOpen()) {
      session.close(CloseStatus.SERVER_ERROR);
    }
  }

  private long userId(WebSocketSession session) {
    return (Long) session.getAttributes().get(JwtHandshakeInterceptor.ATTR_USER_ID);
  }

  private long tenantId(WebSocketSession session) {
    return (Long) session.getAttributes().get(JwtHandshakeInterceptor.ATTR_TENANT_ID);
  }
}
