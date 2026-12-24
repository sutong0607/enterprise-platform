package com.enterprise.platform.message.ws;

import com.enterprise.platform.message.config.MessageProperties;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Subscribes this instance to the notification Pub/Sub channel and dispatches to local sockets. */
@Configuration
@Profile("!test")
public class RedisPushConfig {

  @Bean
  public RedisMessageListenerContainer notificationRedisListenerContainer(
      RedisConnectionFactory connectionFactory,
      PushDispatcher pushDispatcher,
      MessageProperties properties) {
    RedisMessageListenerContainer container = new RedisMessageListenerContainer();
    container.setConnectionFactory(connectionFactory);
    container.addMessageListener(
        (message, pattern) ->
            pushDispatcher.dispatchJson(new String(message.getBody(), StandardCharsets.UTF_8)),
        new ChannelTopic(properties.redisChannel()));
    return container;
  }
}
