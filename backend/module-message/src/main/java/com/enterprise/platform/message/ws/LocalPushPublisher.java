package com.enterprise.platform.message.ws;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Test-profile publisher: fan out in-process without a Redis connection. */
@Component
@Profile("test")
public class LocalPushPublisher implements MessagePushPublisher {

  private final PushDispatcher dispatcher;

  public LocalPushPublisher(PushDispatcher dispatcher) {
    this.dispatcher = dispatcher;
  }

  @Override
  public void publish(PushMessage message) {
    dispatcher.dispatch(message);
  }
}
