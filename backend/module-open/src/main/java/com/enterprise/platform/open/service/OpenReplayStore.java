package com.enterprise.platform.open.service;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Nonce store: Redis SET NX with TTL, with an in-process fallback when Redis is unreachable. */
@Component
public class OpenReplayStore {

  private static final Logger log = LoggerFactory.getLogger(OpenReplayStore.class);

  private final ObjectProvider<StringRedisTemplate> redisProvider;
  private final ConcurrentHashMap<String, Long> memory = new ConcurrentHashMap<>();

  public OpenReplayStore(ObjectProvider<StringRedisTemplate> redisProvider) {
    this.redisProvider = redisProvider;
  }

  /** Returns true when the nonce was fresh and is now recorded; false means a replay. */
  public boolean consume(String appKey, String nonce, long ttlSeconds) {
    String key = "open:nonce:" + appKey + ":" + nonce;
    StringRedisTemplate redis = redisProvider.getIfAvailable();
    if (redis != null) {
      try {
        Boolean stored = redis.opsForValue().setIfAbsent(key, "1", Duration.ofSeconds(ttlSeconds));
        return Boolean.TRUE.equals(stored);
      } catch (RuntimeException ex) {
        log.debug("Redis nonce store unavailable, using in-memory fallback: {}", ex.getMessage());
      }
    }
    long now = System.currentTimeMillis();
    long expiresAt = now + ttlSeconds * 1000L;
    memory.entrySet().removeIf(entry -> entry.getValue() <= now);
    AtomicBoolean accepted = new AtomicBoolean(false);
    memory.compute(
        key,
        (k, existing) -> {
          if (existing == null || existing <= now) {
            accepted.set(true);
            return expiresAt;
          }
          return existing;
        });
    return accepted.get();
  }
}
