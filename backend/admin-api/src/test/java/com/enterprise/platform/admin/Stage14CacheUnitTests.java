package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.enterprise.platform.iam.admin.dto.DictDtos.DictDataView;
import com.enterprise.platform.iam.admin.service.DictOptionCache;
import com.enterprise.platform.report.service.RedisReportCache;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

/** Stage 14 cache layer unit tests: L1 hit avoids loader/Redis, eviction reloads, TTL cap. */
class Stage14CacheUnitTests {

  @Test
  void dictOptionCacheServesFromL1AndReloadsAfterEviction() {
    JsonMapper mapper = JsonMapper.builder().build();
    // Redis L2 disabled in unit test -> pure Caffeine L1 behaviour.
    DictOptionCache cache = new DictOptionCache(null, mapper, false);
    AtomicInteger loads = new AtomicInteger();
    DictDataView view =
        new DictDataView(1L, "demo", "标签1", "1", null, null, 0, 10, 1, null, null, null);
    java.util.function.Supplier<List<DictDataView>> loader =
        () -> {
          loads.incrementAndGet();
          return List.of(view);
        };
    assertThat(cache.get(1L, "demo", loader)).hasSize(1);
    assertThat(cache.get(1L, "demo", loader)).hasSize(1);
    assertThat(loads.get()).isEqualTo(1);
    cache.evict(1L, "demo");
    assertThat(cache.get(1L, "demo", loader)).hasSize(1);
    assertThat(loads.get()).isEqualTo(2);
    // Different tenant is a different key.
    cache.get(2L, "demo", loader);
    assertThat(loads.get()).isEqualTo(3);
  }

  @Test
  @SuppressWarnings("unchecked")
  void reportCacheL1HitAvoidsSecondRedisGetAndKeepsProviderLabel() {
    StringRedisTemplate redis = mock(StringRedisTemplate.class);
    ValueOperations<String, String> ops = mock(ValueOperations.class);
    when(redis.opsForValue()).thenReturn(ops);
    when(ops.get("report:key")).thenReturn("serialized-result");
    RedisReportCache cache = new RedisReportCache(redis);
    assertThat(cache.provider()).isEqualTo("redis+caffeine");
    assertThat(cache.get("report:key")).isEqualTo("serialized-result");
    assertThat(cache.get("report:key")).isEqualTo("serialized-result");
    verify(ops, times(1)).get("report:key");

    cache.put("report:key2", "v2", 120);
    verify(ops).set(anyString(), anyString(), any(java.time.Duration.class));
    assertThat(cache.get("report:key2")).isEqualTo("v2");
  }

  @Test
  void concurrentMissesCollapseToASingleLoaderCallAndEmptyResultIsNegativelyCached()
      throws Exception {
    JsonMapper mapper = JsonMapper.builder().build();
    DictOptionCache cache = new DictOptionCache(null, mapper, false);
    java.util.concurrent.atomic.AtomicInteger loads =
        new java.util.concurrent.atomic.AtomicInteger();
    java.util.function.Supplier<List<DictDataView>> slowLoader =
        () -> {
          loads.incrementAndGet();
          try {
            Thread.sleep(80);
          } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
          }
          return List.of();
        };
    var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
    try {
      var start = new java.util.concurrent.CountDownLatch(1);
      var futures = new java.util.ArrayList<java.util.concurrent.Future<List<DictDataView>>>();
      for (int i = 0; i < 8; i++) {
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  return cache.get(1L, "hot-key", slowLoader);
                }));
      }
      start.countDown();
      for (var future : futures) {
        assertThat(future.get(5, java.util.concurrent.TimeUnit.SECONDS)).isEmpty();
      }
      // 8 concurrent misses -> exactly one loader call (击穿 protection), empty result cached too.
      assertThat(loads.get()).isEqualTo(1);
      cache.get(1L, "hot-key", slowLoader);
      assertThat(loads.get()).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }
  }
}
