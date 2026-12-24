package com.enterprise.platform.message.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Mock e-mail channel: logs the delivery instead of talking to an SMTP server. */
@Component
public class EmailNotifier implements Notifier {

  private static final Logger log = LoggerFactory.getLogger(EmailNotifier.class);

  @Override
  public String channel() {
    return "EMAIL";
  }

  @Override
  public void send(NotificationMessage message) {
    log.info(
        "[MOCK EMAIL] tenant={} receiver={} title={} content={}",
        message.tenantId(),
        message.receiverId(),
        message.title(),
        message.content());
  }
}
