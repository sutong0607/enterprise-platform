package com.enterprise.platform.iam.store;

import java.time.Duration;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Production auth state storage backed by StringRedisTemplate. */
@Component
@Profile("!test")
public class RedisAuthStore implements AuthStore {

  private final StringRedisTemplate redis;
  private final JsonMapper jsonMapper;

  public RedisAuthStore(StringRedisTemplate redis, JsonMapper jsonMapper) {
    this.redis = redis;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public void storeCaptcha(String uuid, String code, Duration ttl) {
    redis.opsForValue().set(AuthRedisKeys.captcha(uuid), code, ttl);
  }

  @Override
  public String getCaptchaValue(String uuid) {
    return redis.opsForValue().get(AuthRedisKeys.captcha(uuid));
  }

  @Override
  public String consumeCaptcha(String uuid) {
    return redis.opsForValue().getAndDelete(AuthRedisKeys.captcha(uuid));
  }

  @Override
  public int incrementLoginFailure(String normalizedUsername, Duration ttl) {
    String key = AuthRedisKeys.loginFailure(normalizedUsername);
    Long count = redis.opsForValue().increment(key);
    if (count != null && count == 1L) {
      redis.expire(key, ttl);
    }
    return count == null ? 0 : count.intValue();
  }

  @Override
  public void clearLoginFailures(String normalizedUsername) {
    redis.delete(AuthRedisKeys.loginFailure(normalizedUsername));
  }

  @Override
  public void lockLogin(String normalizedUsername, Duration duration) {
    redis.opsForValue().set(AuthRedisKeys.loginLock(normalizedUsername), "1", duration);
  }

  @Override
  public boolean isLoginLocked(String normalizedUsername) {
    return Boolean.TRUE.equals(redis.hasKey(AuthRedisKeys.loginLock(normalizedUsername)));
  }

  @Override
  public void saveRefreshSession(String tokenHash, RefreshSession session, Duration ttl) {
    redis
        .opsForValue()
        .set(AuthRedisKeys.refresh(tokenHash), jsonMapper.writeValueAsString(session), ttl);
  }

  @Override
  public RefreshSession consumeRefreshSession(String tokenHash) {
    String raw = redis.opsForValue().getAndDelete(AuthRedisKeys.refresh(tokenHash));
    if (raw == null) {
      return null;
    }
    try {
      return jsonMapper.readValue(raw, RefreshSession.class);
    } catch (RuntimeException ex) {
      return null;
    }
  }

  @Override
  public void blacklistAccessToken(String jti, Duration ttl) {
    if (ttl.isZero() || ttl.isNegative()) {
      return;
    }
    redis.opsForValue().set(AuthRedisKeys.blacklist(jti), "1", ttl);
  }

  @Override
  public boolean isAccessTokenBlacklisted(String jti) {
    return Boolean.TRUE.equals(redis.hasKey(AuthRedisKeys.blacklist(jti)));
  }

  @Override
  public List<String> getCachedPermissions(long tenantId, long userId) {
    String raw = redis.opsForValue().get(AuthRedisKeys.permissions(tenantId, userId));
    if (raw == null) {
      return null;
    }
    return raw.isEmpty() ? List.of() : List.of(raw.split("\n"));
  }

  @Override
  public void cachePermissions(long tenantId, long userId, List<String> permissions, Duration ttl) {
    redis
        .opsForValue()
        .set(AuthRedisKeys.permissions(tenantId, userId), String.join("\n", permissions), ttl);
  }

  @Override
  public void evictPermissions(long tenantId, long userId) {
    redis.delete(AuthRedisKeys.permissions(tenantId, userId));
  }
}
