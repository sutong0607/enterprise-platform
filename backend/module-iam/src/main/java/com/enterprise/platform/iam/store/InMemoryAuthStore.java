package com.enterprise.platform.iam.store;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Test-profile Redis substitute. Uses the same key conventions and lazy TTL expiry. */
@Component
@Profile("test")
public class InMemoryAuthStore implements AuthStore {

  private record Entry(String value, long expiresAtMillis) {}

  private final Map<String, Entry> entries = new ConcurrentHashMap<>();
  private final JsonMapper jsonMapper;

  public InMemoryAuthStore(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  @Override
  public synchronized void storeCaptcha(String uuid, String code, Duration ttl) {
    put(AuthRedisKeys.captcha(uuid), code, ttl);
  }

  @Override
  public synchronized String getCaptchaValue(String uuid) {
    return getLive(AuthRedisKeys.captcha(uuid));
  }

  @Override
  public synchronized String consumeCaptcha(String uuid) {
    String key = AuthRedisKeys.captcha(uuid);
    String value = getLive(key);
    entries.remove(key);
    return value;
  }

  @Override
  public synchronized int incrementLoginFailure(String normalizedUsername, Duration ttl) {
    String key = AuthRedisKeys.loginFailure(normalizedUsername);
    Entry current = liveEntry(key);
    if (current == null) {
      put(key, "1", ttl);
      return 1;
    }
    int next = Integer.parseInt(current.value()) + 1;
    entries.put(key, new Entry(Integer.toString(next), current.expiresAtMillis()));
    return next;
  }

  @Override
  public synchronized void clearLoginFailures(String normalizedUsername) {
    entries.remove(AuthRedisKeys.loginFailure(normalizedUsername));
  }

  @Override
  public synchronized void lockLogin(String normalizedUsername, Duration duration) {
    put(AuthRedisKeys.loginLock(normalizedUsername), "1", duration);
  }

  @Override
  public synchronized boolean isLoginLocked(String normalizedUsername) {
    return getLive(AuthRedisKeys.loginLock(normalizedUsername)) != null;
  }

  @Override
  public synchronized void saveRefreshSession(
      String tokenHash, RefreshSession session, Duration ttl) {
    put(AuthRedisKeys.refresh(tokenHash), jsonMapper.writeValueAsString(session), ttl);
  }

  @Override
  public synchronized RefreshSession consumeRefreshSession(String tokenHash) {
    String key = AuthRedisKeys.refresh(tokenHash);
    String raw = getLive(key);
    entries.remove(key);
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
  public synchronized void blacklistAccessToken(String jti, Duration ttl) {
    if (ttl.isZero() || ttl.isNegative()) {
      return;
    }
    put(AuthRedisKeys.blacklist(jti), "1", ttl);
  }

  @Override
  public synchronized boolean isAccessTokenBlacklisted(String jti) {
    return getLive(AuthRedisKeys.blacklist(jti)) != null;
  }

  @Override
  public synchronized List<String> getCachedPermissions(long tenantId, long userId) {
    String raw = getLive(AuthRedisKeys.permissions(tenantId, userId));
    if (raw == null) {
      return null;
    }
    return raw.isEmpty() ? List.of() : List.of(raw.split("\n"));
  }

  @Override
  public synchronized void cachePermissions(
      long tenantId, long userId, List<String> permissions, Duration ttl) {
    put(AuthRedisKeys.permissions(tenantId, userId), String.join("\n", permissions), ttl);
  }

  @Override
  public synchronized void evictPermissions(long tenantId, long userId) {
    entries.remove(AuthRedisKeys.permissions(tenantId, userId));
  }

  /** Test-only reset hook. */
  public synchronized void clear() {
    entries.clear();
  }

  private void put(String key, String value, Duration ttl) {
    entries.put(key, new Entry(value, System.currentTimeMillis() + ttl.toMillis()));
  }

  private String getLive(String key) {
    Entry entry = liveEntry(key);
    return entry == null ? null : entry.value();
  }

  private Entry liveEntry(String key) {
    Entry entry = entries.get(key);
    if (entry == null) {
      return null;
    }
    if (entry.expiresAtMillis() <= System.currentTimeMillis()) {
      entries.remove(key);
      return null;
    }
    return entry;
  }
}
