package com.enterprise.platform.message.ws;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/** Holds open WebSocket sessions per tenant/user on this instance and pushes text frames. */
@Component
public class NotificationSessionRegistry {

  private static final Logger log = LoggerFactory.getLogger(NotificationSessionRegistry.class);

  private final ConcurrentHashMap<String, Set<WebSocketSession>> sessions =
      new ConcurrentHashMap<>();

  public void add(long tenantId, long userId, WebSocketSession session) {
    sessions
        .computeIfAbsent(key(tenantId, userId), k -> ConcurrentHashMap.newKeySet())
        .add(session);
  }

  public void remove(long tenantId, long userId, WebSocketSession session) {
    String key = key(tenantId, userId);
    Set<WebSocketSession> set = sessions.get(key);
    if (set != null) {
      set.remove(session);
      if (set.isEmpty()) {
        sessions.remove(key, set);
      }
    }
  }

  public int sendToUser(long tenantId, long userId, String json) {
    Set<WebSocketSession> set = sessions.get(key(tenantId, userId));
    if (set == null) {
      return 0;
    }
    int sent = 0;
    for (WebSocketSession session : set) {
      if (!session.isOpen()) {
        set.remove(session);
        continue;
      }
      try {
        synchronized (session) {
          if (session.isOpen()) {
            session.sendMessage(new TextMessage(json));
            sent++;
          }
        }
      } catch (IOException | RuntimeException ex) {
        log.debug(
            "Failed to push notification to session {}: {}", session.getId(), ex.getMessage());
        set.remove(session);
      }
    }
    return sent;
  }

  public int sessionCount(long tenantId, long userId) {
    Set<WebSocketSession> set = sessions.get(key(tenantId, userId));
    return set == null ? 0 : set.size();
  }

  public int totalSessions() {
    return sessions.values().stream().mapToInt(Set::size).sum();
  }

  private String key(long tenantId, long userId) {
    return tenantId + ":" + userId;
  }
}
