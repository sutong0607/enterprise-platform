package com.enterprise.platform.iam.security;

import com.enterprise.platform.common.web.TraceContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Stage 14 rate limiting for abuse-prone anonymous endpoints: captcha issuance, login attempts and
 * the public billing payment callback. Fixed window per client IP, limit + 60s window in Redis
 * (shared across instances) with local fallback. Returns the unified Result envelope with HTTP 429
 * + Retry-After. Disabled by default in H2 tests and enabled in dev/prod via {@code
 * platform.security.rate-limit.enabled}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class AbuseRateLimitFilter extends OncePerRequestFilter {

  private static final String CAPTCHA_PATH = "/auth/captcha";
  private static final String LOGIN_PATH = "/auth/login";
  private static final String CALLBACK_PATH = "/billing/public/payment-callback";

  private final boolean enabled;
  private final int captchaPerMinute;
  private final int loginPerMinute;
  private final int callbackPerMinute;
  private final RateLimitCounter counter;

  public AbuseRateLimitFilter(
      StringRedisTemplate redis,
      @Value("${platform.security.rate-limit.enabled:false}") boolean enabled,
      @Value("${platform.security.rate-limit.captcha-per-minute:120}") int captchaPerMinute,
      @Value("${platform.security.rate-limit.login-per-minute:60}") int loginPerMinute,
      @Value("${platform.security.rate-limit.callback-per-minute:120}") int callbackPerMinute) {
    this.enabled = enabled;
    this.captchaPerMinute = captchaPerMinute;
    this.loginPerMinute = loginPerMinute;
    this.callbackPerMinute = callbackPerMinute;
    this.counter = new RateLimitCounter(redis);
  }

  RateLimitCounter counter() {
    return counter;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    if (!enabled) {
      return true;
    }
    String uri = request.getRequestURI();
    return !(CAPTCHA_PATH.equals(uri) || LOGIN_PATH.equals(uri) || CALLBACK_PATH.equals(uri));
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String uri = request.getRequestURI();
    String bucket;
    int limit;
    if (CAPTCHA_PATH.equals(uri)) {
      bucket = "captcha";
      limit = captchaPerMinute;
    } else if (LOGIN_PATH.equals(uri)) {
      bucket = "login";
      limit = loginPerMinute;
    } else {
      bucket = "payment-callback";
      limit = callbackPerMinute;
    }
    RateLimitCounter.Decision decision = counter.tryAcquire(bucket, clientIp(request), limit);
    response.setHeader("X-RateLimit-Limit", String.valueOf(decision.limit()));
    if (!decision.allowed()) {
      response.setStatus(429);
      response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
      response.setContentType("application/json;charset=UTF-8");
      String traceId = TraceContext.currentTraceId();
      String body =
          "{\"code\":429,\"message\":\"请求过于频繁，请稍后重试\",\"data\":null,\"traceId\":\""
              + traceId
              + "\"}";
      response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
      return;
    }
    filterChain.doFilter(request, response);
  }

  private String clientIp(HttpServletRequest request) {
    // Nginx sets X-Real-IP to the TLS/HTTP client address (overwrites client supplied values).
    String realIp = request.getHeader("X-Real-IP");
    if (realIp != null && !realIp.isBlank() && realIp.length() <= 64) {
      return realIp.trim();
    }
    return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
  }
}
