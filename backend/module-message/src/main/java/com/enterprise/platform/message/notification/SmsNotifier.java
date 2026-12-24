package com.enterprise.platform.message.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Mock SMS channel: logs the delivery instead of calling a carrier gateway. */
@Component
public class SmsNotifier implements Notifier {

  private static final Logger log = LoggerFactory.getLogger(SmsNotifier.class);

  @Override
  public String channel() {
    return "SMS";
  }

  @Override
  public void send(NotificationMessage message) {
    log.info(
        "[MOCK SMS] tenant={} receiver={} title={} content={}",
        message.tenantId(),
        message.receiverId(),
        message.title(),
        message.content());
  }
}
