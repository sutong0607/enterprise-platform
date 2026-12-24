package com.enterprise.platform.billing.support;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Callback nonce replay guard. A nonce is bound to its callbackId: replaying the same nonce with a
 * different callbackId is rejected, while an exact retry of the same callback still reaches the
 * database idempotency key (which only counts it once).
 */
@Component
public class BillingReplayStore {

  private static final Logger log = LoggerFactory.getLogger(BillingReplayStore.class);
  private static final String PREFIX = "billing:cb:nonce:";

  private final ObjectProvider<StringRedisTemplate> redisProvider;
  private final ConcurrentHashMap<String, NonceEntry> memory = new ConcurrentHashMap<>();

  public BillingReplayStore(ObjectProvider<StringRedisTemplate> redisProvider) {
    this.redisProvider = redisProvider;
  }

  public NonceState consume(String nonce, String callbackId, long ttlSeconds) {
    String key = PREFIX + nonce;
    StringRedisTemplate redis = redisProvider.getIfAvailable();
    if (redis != null) {
      try {
        Boolean stored =
            redis
                .opsForValue()
                .setIfAbsent(key, callbackId, Duration.ofSeconds(Math.max(60, ttlSeconds)));
        if (Boolean.TRUE.equals(stored)) {
          return NonceState.FRESH;
        }
        String existing = redis.opsForValue().get(key);
        return callbackId.equals(existing) ? NonceState.SAME_CALLBACK : NonceState.REPLAY;
      } catch (RuntimeException ex) {
        log.debug("Redis nonce store unavailable, using in-memory fallback: {}", ex.getMessage());
      }
    }
    long now = System.currentTimeMillis();
    long expiresAt = now + Math.max(60, ttlSeconds) * 1000L;
    memory.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
    AtomicReference<NonceState> state = new AtomicReference<>(NonceState.FRESH);
    memory.compute(
        key,
        (k, existing) -> {
          if (existing == null || existing.expiresAt() <= now) {
            return new NonceEntry(callbackId, expiresAt);
          }
          if (!existing.callbackId().equals(callbackId)) {
            state.set(NonceState.REPLAY);
          } else {
            state.set(NonceState.SAME_CALLBACK);
          }
          return existing;
        });
    return state.get();
  }

  public enum NonceState {
    FRESH,
    SAME_CALLBACK,
    REPLAY
  }

  private record NonceEntry(String callbackId, long expiresAt) {}
}
