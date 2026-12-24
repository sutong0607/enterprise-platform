package com.enterprise.platform.message.ws;

/** Broadcast hook: local delivery in tests, Redis Pub/Sub in the running application. */
public interface MessagePushPublisher {

  void publish(PushMessage message);
}
