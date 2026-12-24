package com.enterprise.platform.common.event;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Business-agnostic domain event published by owning modules after a meaningful write. Listeners
 * (webhooks, automation) consume it after the surrounding transaction commits. It intentionally
 * carries no persistence references, so modules stay decoupled at the event boundary.
 */
public record BusinessEvent(
    long tenantId,
    String eventType,
    String aggregateType,
    String aggregateId,
    String title,
    String summary,
    Map<String, Object> payload,
    Instant occurredAt) {

  public BusinessEvent {
    payload =
        payload == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(payload));
    occurredAt = occurredAt == null ? Instant.now() : occurredAt;
  }

  public static BusinessEvent of(
      long tenantId,
      String eventType,
      String aggregateType,
      String aggregateId,
      String title,
      String summary,
      Map<String, Object> payload) {
    return new BusinessEvent(
        tenantId, eventType, aggregateType, aggregateId, title, summary, payload, Instant.now());
  }
}
