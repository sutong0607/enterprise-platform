package com.enterprise.platform.open.service;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Fixed-window per-AppKey/user rate limit (Redis INCR/EXPIRE, in-memory fallback). */
@Component
public class OpenRateLimiter {

  private static final Logger log = LoggerFactory.getLogger(OpenRateLimiter.class);

  private final ObjectProvider<StringRedisTemplate> redisProvider;
  private final ConcurrentHashMap<String, Window> memory = new ConcurrentHashMap<>();

  public OpenRateLimiter(ObjectProvider<StringRedisTemplate> redisProvider) {
    this.redisProvider = redisProvider;
  }

  public record Decision(boolean allowed, int limit, int remaining, long retryAfterSeconds) {}

  private record Window(long window, AtomicInteger count) {}

  /**
   * Counts one request for {@code subject} in the current 60-second window. Returns whether the
   * request is allowed under {@code limit}. The Redis key is kept for offline inspection and proof
   * of distributed counting.
   */
  public Decision acquire(long tenantId, String subject, int limit) {
    long window = System.currentTimeMillis() / 60000L;
    String key = "open:rl:" + tenantId + ":" + subject + ":" + window;
    long count;
    StringRedisTemplate redis = redisProvider.getIfAvailable();
    count = -1;
    if (redis != null) {
      try {
        Long value = redis.opsForValue().increment(key);
        count = value == null ? 0 : value;
        if (count == 1) {
          redis.expire(key, Duration.ofSeconds(120));
        }
      } catch (RuntimeException ex) {
        log.debug("Redis rate limiter unavailable, using in-memory fallback: {}", ex.getMessage());
      }
    }
    if (count < 0) {
      long currentWindow = window;
      String memoryKey = tenantId + ":" + subject;
      Window bucket =
          memory.compute(
              memoryKey,
              (k, existing) ->
                  existing == null || existing.window() != currentWindow
                      ? new Window(currentWindow, new AtomicInteger(0))
                      : existing);
      count = bucket.count().incrementAndGet();
      if ((memory.size() > 10000 && count % 1000 == 1)) {
        memory.entrySet().removeIf(entry -> entry.getValue().window() != currentWindow);
      }
    }
    boolean allowed = count <= limit;
    int remaining = (int) Math.max(0, limit - count);
    long retryAfter = Math.max(1, 60 - (System.currentTimeMillis() % 60000L) / 1000L);
    return new Decision(allowed, limit, remaining, retryAfter);
  }
}
