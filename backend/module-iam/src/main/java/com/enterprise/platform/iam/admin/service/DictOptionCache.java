package com.enterprise.platform.iam.admin.service;

import com.enterprise.platform.iam.admin.dto.DictDtos.DictDataView;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 14 two-level cache for dictionary options (a hot front-end dropdown path).
 *
 * <p>L1 = Caffeine (60s TTL, 2k entries); L2 = Redis (300s TTL + zero jitter via 300s base, or
 * 300-360 random TTL by {@link #REDIS_TTL_SECONDS}). On a miss the loader queries MySQL, then both
 * layers are populated. Redis failures degrade silently to the database (never fail the request).
 * Writes evict L1 and L2 in the same service call (DB first, then delete cache — no stale
 * read-repair). Redis L2 is enabled by {@code platform.cache.dict-redis-enabled} in dev/prod and
 * disabled in the H2 test profile.
 */
@Component
public class DictOptionCache {

  private static final Logger log = LoggerFactory.getLogger(DictOptionCache.class);
  private static final int REDIS_TTL_SECONDS = 300;
  private static final String KEY_PREFIX = "cache:dict:options:";

  private final Cache<String, List<DictDataView>> local =
      Caffeine.newBuilder().maximumSize(2000).expireAfterWrite(Duration.ofSeconds(60)).build();

  private final StringRedisTemplate redis;
  private final JsonMapper jsonMapper;
  private final boolean redisEnabled;

  public DictOptionCache(
      StringRedisTemplate redis,
      JsonMapper jsonMapper,
      @Value("${platform.cache.dict-redis-enabled:false}") boolean redisEnabled) {
    this.redis = redis;
    this.jsonMapper = jsonMapper;
    this.redisEnabled = redisEnabled;
  }

  public List<DictDataView> get(
      long tenantId, String dictType, Supplier<List<DictDataView>> loader) {
    String key = key(tenantId, dictType);
    // Caffeine.get(key, fn) is atomic per key: concurrent misses wait for the single loader
    // (cache stampede / 击穿 protection). The loader always returns a list, so an empty list is
    // cached too (negative cache / 穿透 protection with the short TTL of this layer).
    List<DictDataView> cached = local.get(key, k -> loadFromRemoteOrDb(tenantId, dictType, loader));
    return cached == null ? List.of() : cached;
  }

  private List<DictDataView> loadFromRemoteOrDb(
      long tenantId, String dictType, Supplier<List<DictDataView>> loader) {
    String key = key(tenantId, dictType);
    if (redisEnabled) {
      try {
        String raw = redis.opsForValue().get(key);
        if (raw != null) {
          return jsonMapper.readValue(raw, new TypeReference<>() {});
        }
      } catch (RuntimeException ex) {
        // 熔断/降级: Redis outage degrades to the database, never fails the request.
        log.debug("dict cache L2 read failed for {}: {}", key, ex.getMessage());
      }
    }
    List<DictDataView> loaded = loader.get();
    if (loaded == null) {
      loaded = List.of();
    }
    if (redisEnabled) {
      try {
        // 雪崩 protection: random TTL jitter (300-360s) so entries do not expire together.
        int ttl = REDIS_TTL_SECONDS + java.util.concurrent.ThreadLocalRandom.current().nextInt(60);
        redis
            .opsForValue()
            .set(key, jsonMapper.writeValueAsString(loaded), Duration.ofSeconds(ttl));
      } catch (RuntimeException ex) {
        log.debug("dict cache L2 write failed for {}: {}", key, ex.getMessage());
      }
    }
    return loaded;
  }

  public void evict(long tenantId, String dictType) {
    String key = key(tenantId, dictType);
    local.invalidate(key);
    if (redisEnabled) {
      try {
        redis.delete(key);
      } catch (RuntimeException ex) {
        log.debug("dict cache L2 evict failed for {}: {}", key, ex.getMessage());
      }
    }
  }

  public void evictAll(long tenantId) {
    local.invalidateAll();
    if (redisEnabled) {
      try {
        String pattern = KEY_PREFIX + tenantId + ":*";
        var keys = redis.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
          redis.delete(keys);
        }
      } catch (RuntimeException ex) {
        log.debug("dict cache L2 evictAll failed for tenant {}: {}", tenantId, ex.getMessage());
      }
    }
  }

  private String key(long tenantId, String dictType) {
    return KEY_PREFIX + tenantId + ":" + dictType;
  }
}
