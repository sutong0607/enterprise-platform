package com.enterprise.platform.message.ws;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Serializes a push envelope and fans it out to local WebSocket sessions of the target user. */
@Component
public class PushDispatcher {

  private static final Logger log = LoggerFactory.getLogger(PushDispatcher.class);

  private final NotificationSessionRegistry registry;
  private final JsonMapper jsonMapper;

  public PushDispatcher(NotificationSessionRegistry registry, JsonMapper jsonMapper) {
    this.registry = registry;
    this.jsonMapper = jsonMapper;
  }

  public void dispatch(PushMessage message) {
    int sent =
        registry.sendToUser(
            message.tenantId(), message.userId(), jsonMapper.writeValueAsString(message));
    log.debug(
        "Pushed {} event to {}/{} ({} sessions)",
        message.type(),
        message.tenantId(),
        message.userId(),
        sent);
  }

  public void dispatchJson(String json) {
    try {
      PushMessage message = jsonMapper.readValue(json, PushMessage.class);
      dispatch(message);
    } catch (RuntimeException ex) {
      log.warn("Ignored malformed notification push payload: {}", ex.getMessage());
    }
  }
}
