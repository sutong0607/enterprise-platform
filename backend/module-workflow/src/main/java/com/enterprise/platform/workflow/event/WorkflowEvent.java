package com.enterprise.platform.workflow.event;

import java.time.LocalDateTime;

/**
 * Domain event published on every workflow state change (instance/node/task). Subscribers use
 * Spring {@code @EventListener} (or {@code @TransactionalEventListener}); delivery is in-process
 * and synchronous, so listeners must stay lightweight.
 */
public record WorkflowEvent(
    String type,
    long tenantId,
    Long instanceId,
    String defKey,
    String businessKey,
    Long taskId,
    String nodeKey,
    String action,
    String status,
    Long actorId,
    String detail,
    LocalDateTime occurredAt) {}
