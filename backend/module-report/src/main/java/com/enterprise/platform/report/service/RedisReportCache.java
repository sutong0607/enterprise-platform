package com.enterprise.platform.report.service;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis-backed report cache. Failures are logged and degrade to a cache miss (never fail a query).
 */
@Component
@ConditionalOnProperty(
    name = "platform.report.cache-provider",
    havingValue = "redis",
    matchIfMissing = true)
public class RedisReportCache implements ReportCache {

  private static final Logger log = LoggerFactory.getLogger(RedisReportCache.class);

  private final StringRedisTemplate redisTemplate;

  public RedisReportCache(StringRedisTemplate redisTemplate) {
    this.redisTemplate = redisTemplate;
  }

  @Override
  public String get(String key) {
    try {
      return redisTemplate.opsForValue().get(key);
    } catch (RuntimeException ex) {
      log.debug("Report cache read failed for {}: {}", key, ex.getMessage());
      return null;
    }
  }

  @Override
  public void put(String key, String value, int ttlSeconds) {
    try {
      redisTemplate.opsForValue().set(key, value, Duration.ofSeconds(Math.max(ttlSeconds, 1)));
    } catch (RuntimeException ex) {
      log.debug("Report cache write failed for {}: {}", key, ex.getMessage());
    }
  }

  @Override
  public String provider() {
    return "redis";
  }
}
