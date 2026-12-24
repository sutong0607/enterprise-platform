package com.enterprise.platform.open.service;

import com.enterprise.platform.common.event.BusinessEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Turns committed business events into webhook deliveries for every matching subscription. */
@Component
public class OpenWebhookEventListener {

  private static final Logger log = LoggerFactory.getLogger(OpenWebhookEventListener.class);

  private final WebhookDispatchService dispatchService;

  public OpenWebhookEventListener(WebhookDispatchService dispatchService) {
    this.dispatchService = dispatchService;
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  public void onBusinessEvent(BusinessEvent event) {
    try {
      dispatchService.onBusinessEvent(event);
    } catch (RuntimeException ex) {
      log.error("Webhook dispatch failed for {}: {}", event.eventType(), ex.getMessage());
    }
  }
}
