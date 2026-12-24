package com.enterprise.platform.message.ws;

import com.enterprise.platform.iam.security.JwtService;
import com.enterprise.platform.iam.security.JwtService.AccessTokenClaims;
import com.enterprise.platform.iam.store.AuthStore;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Authenticates the WebSocket handshake with the existing access-token parser. The token is read
 * from {@code ?token=} (browsers cannot set Authorization on WebSocket) or an Authorization header;
 * missing/invalid/expired/blacklisted tokens are answered with HTTP 401 and no upgrade.
 */
@Component
public class JwtHandshakeInterceptor implements HandshakeInterceptor {

  public static final String ATTR_USER_ID = "wsUserId";
  public static final String ATTR_TENANT_ID = "wsTenantId";
  public static final String ATTR_USERNAME = "wsUsername";
  public static final String ATTR_TOKEN_ID = "wsTokenId";

  private final JwtService jwtService;
  private final AuthStore authStore;

  public JwtHandshakeInterceptor(JwtService jwtService, AuthStore authStore) {
    this.jwtService = jwtService;
    this.authStore = authStore;
  }

  @Override
  public boolean beforeHandshake(
      ServerHttpRequest request,
      ServerHttpResponse response,
      WebSocketHandler wsHandler,
      Map<String, Object> attributes) {
    String token = extractToken(request);
    if (!StringUtils.hasText(token)) {
      response.setStatusCode(HttpStatus.UNAUTHORIZED);
      return false;
    }
    try {
      AccessTokenClaims claims = jwtService.parseAccessToken(token);
      if (authStore.isAccessTokenBlacklisted(claims.jti())) {
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        return false;
      }
      attributes.put(ATTR_USER_ID, claims.userId());
      attributes.put(ATTR_TENANT_ID, claims.tenantId());
      attributes.put(ATTR_USERNAME, claims.username());
      attributes.put(ATTR_TOKEN_ID, claims.jti());
      return true;
    } catch (RuntimeException ex) {
      response.setStatusCode(HttpStatus.UNAUTHORIZED);
      return false;
    }
  }

  @Override
  public void afterHandshake(
      ServerHttpRequest request,
      ServerHttpResponse response,
      WebSocketHandler wsHandler,
      Exception exception) {
    // Nothing to clean up; attributes are kept by the WebSocketSession.
  }

  private String extractToken(ServerHttpRequest request) {
    String query =
        UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().getFirst("token");
    if (StringUtils.hasText(query)) {
      return query.trim();
    }
    String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
    if (header != null && header.startsWith("Bearer ")) {
      return header.substring(7).trim();
    }
    return null;
  }
}
