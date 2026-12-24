package com.enterprise.platform.open.filter;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.common.web.TraceContext;
import com.enterprise.platform.open.config.OpenProperties;
import com.enterprise.platform.open.service.OpenAuthLookup;
import com.enterprise.platform.open.service.OpenAuthLookup.AuthApp;
import com.enterprise.platform.open.service.OpenCryptoService;
import com.enterprise.platform.open.service.OpenRateLimiter;
import com.enterprise.platform.open.service.OpenReplayStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Authenticates {@code /open/api/**} requests with HMAC-SHA256 over a canonical string:
 *
 * <pre>
 * appKey \n timestamp \n nonce \n METHOD \n path?query \n sha256hex(rawBody)
 * </pre>
 *
 * The secret is the decrypted AppSecret. X-Timestamp (epoch seconds) must be within the configured
 * tolerance and the nonce is stored once (Redis SET NX) to reject replays. After authentication a
 * fixed-window rate limit keyed by AppKey is applied.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class OpenApiSignatureFilter extends OncePerRequestFilter {

  private static final String API_PREFIX = "/open/api/";

  private final OpenAuthLookup lookup;
  private final OpenCryptoService crypto;
  private final OpenReplayStore replayStore;
  private final OpenRateLimiter rateLimiter;
  private final OpenProperties properties;
  private final JsonMapper jsonMapper;

  public OpenApiSignatureFilter(
      OpenAuthLookup lookup,
      OpenCryptoService crypto,
      OpenReplayStore replayStore,
      OpenRateLimiter rateLimiter,
      OpenProperties properties,
      JsonMapper jsonMapper) {
    this.lookup = lookup;
    this.crypto = crypto;
    this.replayStore = replayStore;
    this.rateLimiter = rateLimiter;
    this.properties = properties;
    this.jsonMapper = jsonMapper;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI();
    return path == null || !path.startsWith(API_PREFIX);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    CurrentUser previous = TenantContext.get();
    try {
      String appKey = header(request, "X-App-Key");
      String timestamp = header(request, "X-Timestamp");
      String nonce = header(request, "X-Nonce");
      String signature = header(request, "X-Signature");
      if (appKey == null || timestamp == null || nonce == null || signature == null) {
        reject(response, 401, "缺少签名请求头：X-App-Key / X-Timestamp / X-Nonce / X-Signature");
        return;
      }
      AuthApp app = lookup.findByKey(appKey);
      if (app == null || !"ENABLED".equals(app.status())) {
        reject(response, 401, "AppKey 不存在或已禁用");
        return;
      }
      long epochSeconds;
      try {
        epochSeconds = Long.parseLong(timestamp.trim());
      } catch (NumberFormatException ex) {
        reject(response, 401, "X-Timestamp 必须是 epoch 秒");
        return;
      }
      long nowSeconds = System.currentTimeMillis() / 1000L;
      if (Math.abs(nowSeconds - epochSeconds) > properties.getTimestampToleranceSeconds()) {
        reject(response, 401, "请求时间戳超出允许范围");
        return;
      }
      if (nonce.length() < 8 || nonce.length() > 128) {
        reject(response, 401, "X-Nonce 长度必须在 8-128 之间");
        return;
      }
      byte[] body = request.getInputStream().readAllBytes();
      String pathWithQuery = request.getRequestURI();
      if (request.getQueryString() != null) pathWithQuery += "?" + request.getQueryString();
      String canonical =
          appKey
              + "\n"
              + timestamp.trim()
              + "\n"
              + nonce
              + "\n"
              + request.getMethod().toUpperCase(java.util.Locale.ROOT)
              + "\n"
              + pathWithQuery
              + "\n"
              + crypto.sha256Hex(body);
      String secret;
      try {
        secret = crypto.decrypt(app.secretCipher());
      } catch (RuntimeException ex) {
        reject(response, 401, "应用凭证不可用");
        return;
      }
      String expected = crypto.hmacSha256Hex(secret, canonical);
      if (!crypto.constantTimeEquals(expected, signature.trim())) {
        reject(response, 401, "签名校验失败");
        return;
      }
      if (!replayStore.consume(appKey, nonce, properties.getNonceTtlSeconds())) {
        reject(response, 401, "Nonce 已使用，重放请求被拒绝");
        return;
      }
      OpenRateLimiter.Decision decision =
          rateLimiter.acquire(app.tenantId(), app.appKey(), app.rateLimitPerMinute());
      response.setHeader("X-RateLimit-Limit", String.valueOf(decision.limit()));
      response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
      if (!decision.allowed()) {
        response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
        reject(response, 429, "请求过于频繁，请稍后重试");
        return;
      }
      TenantContext.set(
          new CurrentUser(
              app.ownerId() == null ? 0L : app.ownerId(), app.tenantId(), "open:" + app.appKey()));
      request.setAttribute("open.appId", app.id());
      request.setAttribute("open.appKey", app.appKey());
      request.setAttribute("open.appName", app.appName());
      request.setAttribute("open.tenantId", app.tenantId());
      request.setAttribute("open.ownerId", app.ownerId());
      request.setAttribute("open.scopes", app.scopes());
      filterChain.doFilter(new CachedBodyRequestWrapper(request, body), response);
    } finally {
      TenantContext.set(previous);
    }
  }

  private String header(HttpServletRequest request, String name) {
    String value = request.getHeader(name);
    return value == null || value.isBlank() ? null : value.trim();
  }

  private void reject(HttpServletResponse response, int status, String message) throws IOException {
    response.setStatus(status);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setContentType("application/json;charset=UTF-8");
    Result<Void> body = new Result<>(status, message, null, TraceContext.currentTraceId());
    response.getWriter().write(jsonMapper.writeValueAsString(body));
  }
}
