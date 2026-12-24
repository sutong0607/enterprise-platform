package com.enterprise.platform.message.ws;

import com.enterprise.platform.message.config.MessageProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Production publisher: broadcasts every push through Redis Pub/Sub for multi-instance delivery.
 */
@Component
@Profile("!test")
public class RedisPushPublisher implements MessagePushPublisher {

  private final StringRedisTemplate redisTemplate;
  private final MessageProperties properties;
  private final JsonMapper jsonMapper;

  public RedisPushPublisher(
      StringRedisTemplate redisTemplate, MessageProperties properties, JsonMapper jsonMapper) {
    this.redisTemplate = redisTemplate;
    this.properties = properties;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public void publish(PushMessage message) {
    redisTemplate.convertAndSend(properties.redisChannel(), jsonMapper.writeValueAsString(message));
  }
}
