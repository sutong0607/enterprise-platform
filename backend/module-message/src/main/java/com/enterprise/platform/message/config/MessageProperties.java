package com.enterprise.platform.message.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Stage 7 message/websocket/job settings. */
@ConfigurationProperties(prefix = "platform.message")
public record MessageProperties(
    String redisChannel,
    int heartbeatSeconds,
    int reconnectSeconds,
    boolean schedulerEnabled,
    long pollIntervalMs,
    int maxMessageLength) {}
