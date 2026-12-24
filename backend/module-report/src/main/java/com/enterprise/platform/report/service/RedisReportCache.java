package com.enterprise.platform.report.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Stage 14 two-level report cache: L1 Caffeine (max 5k entries, per-entry TTL capped at 15s) in
 * front of Redis (L2, caller-provided TTL). Failures are logged and degrade to a cache miss (never
 * fail a query). L2 waits only on miss; writes populate both layers. The short L1 cap bounds stale
 * data across nodes because report results are invalidated only by TTL.
 */
@Component
@ConditionalOnProperty(
    name = "platform.report.cache-provider",
    havingValue = "redis",
    matchIfMissing = true)
public class RedisReportCache implements ReportCache {

  private static final Logger log = LoggerFactory.getLogger(RedisReportCache.class);

  private static final long L1_MAX_TTL_SECONDS = 15L;

  private record LocalEntry(String value, long expiresAtMillis) {}

  private final StringRedisTemplate redisTemplate;
  private final Cache<String, LocalEntry> local =
      Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofSeconds(30)).build();

  public RedisReportCache(StringRedisTemplate redisTemplate) {
    this.redisTemplate = redisTemplate;
  }

  @Override
  public String get(String key) {
    LocalEntry entry = local.getIfPresent(key);
    if (entry != null) {
      if (entry.expiresAtMillis() > System.currentTimeMillis()) {
        return entry.value();
      }
      local.invalidate(key);
    }
    try {
      String value = redisTemplate.opsForValue().get(key);
      if (value != null) {
        long expiresAt = System.currentTimeMillis() + Math.min(L1_MAX_TTL_SECONDS, 5L) * 1000L;
        local.put(key, new LocalEntry(value, expiresAt));
      }
      return value;
    } catch (RuntimeException ex) {
      log.debug("Report cache read failed for {}: {}", key, ex.getMessage());
      return null;
    }
  }

  @Override
  public void put(String key, String value, int ttlSeconds) {
    long ttl = Math.max(ttlSeconds, 1);
    local.put(
        key,
        new LocalEntry(
            value, System.currentTimeMillis() + Math.min(ttl, L1_MAX_TTL_SECONDS) * 1000L));
    try {
      redisTemplate.opsForValue().set(key, value, Duration.ofSeconds(ttl));
    } catch (RuntimeException ex) {
      log.debug("Report cache write failed for {}: {}", key, ex.getMessage());
    }
  }

  @Override
  public String provider() {
    return "redis+caffeine";
  }
}
