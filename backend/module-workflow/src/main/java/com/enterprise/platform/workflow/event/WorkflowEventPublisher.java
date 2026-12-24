package com.enterprise.platform.workflow.event;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Thin wrapper around Spring's application event publisher for workflow state changes. */
@Component
public class WorkflowEventPublisher {

  private final ApplicationEventPublisher publisher;

  public WorkflowEventPublisher(ApplicationEventPublisher publisher) {
    this.publisher = publisher;
  }

  public void publish(WorkflowEvent event) {
    publisher.publishEvent(event);
  }
}
