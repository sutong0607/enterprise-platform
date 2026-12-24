package com.enterprise.platform.workflow.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Built-in example subscriber: logs workflow events after the surrounding transaction commits.
 * Business modules can add their own {@code @EventListener} beans without touching the engine.
 */
@Component
public class WorkflowEventLogger {

  private static final Logger log = LoggerFactory.getLogger(WorkflowEventLogger.class);

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onWorkflowEvent(WorkflowEvent event) {
    log.info(
        "[WORKFLOW_EVENT] type={} tenant={} instance={} task={} node={} action={} status={} actor={} defKey={}",
        event.type(),
        event.tenantId(),
        event.instanceId(),
        event.taskId(),
        event.nodeKey(),
        event.action(),
        event.status(),
        event.actorId(),
        event.defKey());
  }
}
