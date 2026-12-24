package com.enterprise.platform.iam.security;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Stage 14 fixed-window rate limit counter for auth abuse protection.
 *
 * <p>Redis is the shared store across instances (INCR + expire, 60s window). When Redis is
 * unavailable, or in the H2 test profile, it fails open to a per-instance in-memory window so a
 * Redis outage never blocks login outright. The returned decision carries Retry-After seconds.
 */
public class RateLimitCounter {

  private static final Logger log = LoggerFactory.getLogger(RateLimitCounter.class);
  private static final long WINDOW_MS = 60_000L;
  private static final String KEY_PREFIX = "rl:";

  public record Decision(boolean allowed, long retryAfterSeconds, long limit) {}

  private static final class Window {
    long startMillis;
    long count;
  }

  private final StringRedisTemplate redis;
  private final Clock clock;
  private final ConcurrentHashMap<String, Window> fallback = new ConcurrentHashMap<>();

  public RateLimitCounter(StringRedisTemplate redis) {
    this(redis, Clock.systemUTC());
  }

  public RateLimitCounter(StringRedisTemplate redis, Clock clock) {
    this.redis = redis;
    this.clock = clock;
  }

  public Decision tryAcquire(String bucket, String subject, int limit) {
    int safeLimit = Math.max(1, limit);
    if (redis != null) {
      try {
        return redisAcquire(bucket, subject, safeLimit);
      } catch (RuntimeException ex) {
        log.debug("Rate limit Redis unavailable, using local window: {}", ex.getMessage());
      }
    }
    return memoryAcquire(bucket, subject, safeLimit);
  }

  private Decision redisAcquire(String bucket, String subject, int limit) {
    String key = KEY_PREFIX + bucket + ":" + subject + ":" + (clock.millis() / WINDOW_MS);
    Long count = redis.opsForValue().increment(key);
    if (count != null && count == 1L) {
      redis.expire(key, Duration.ofSeconds(60));
    }
    long current = count == null ? 0L : count;
    if (current > limit) {
      Long ttl = redis.getExpire(key);
      return new Decision(false, ttl == null || ttl <= 0 ? 60L : ttl, limit);
    }
    return new Decision(true, 0L, limit);
  }

  private Decision memoryAcquire(String bucket, String subject, int limit) {
    String key = bucket + ":" + subject;
    Window window = fallback.computeIfAbsent(key, k -> new Window());
    synchronized (window) {
      long now = clock.millis();
      if (now - window.startMillis >= WINDOW_MS) {
        window.startMillis = now;
        window.count = 0;
      }
      window.count++;
      if (window.count > limit) {
        long retryAfter = Math.max(1L, (window.startMillis + WINDOW_MS - now) / 1000L + 1L);
        return new Decision(false, retryAfter, limit);
      }
      return new Decision(true, 0L, limit);
    }
  }

  /** Test helper: clears the in-memory windows. */
  public void resetLocal() {
    fallback.clear();
  }
}
