package com.enterprise.platform.message.ws;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Raw WebSocket endpoint /ws/notifications; HTTP security permits it and the interceptor checks
 * JWT.
 */
@Configuration
@EnableWebSocket
public class NotificationWebSocketConfig implements WebSocketConfigurer {

  private final NotificationWebSocketHandler handler;
  private final JwtHandshakeInterceptor interceptor;

  public NotificationWebSocketConfig(
      NotificationWebSocketHandler handler, JwtHandshakeInterceptor interceptor) {
    this.handler = handler;
    this.interceptor = interceptor;
  }

  @Override
  public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
    registry
        .addHandler(handler, "/ws/notifications")
        .addInterceptors(interceptor)
        .setAllowedOriginPatterns("*");
  }
}
