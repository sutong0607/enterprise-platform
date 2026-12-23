package com.enterprise.platform.iam.store;

import java.time.Duration;
import java.util.List;

/** Authentication state storage abstraction: Redis in production, in-memory in tests. */
public interface AuthStore {

  void storeCaptcha(String uuid, String code, Duration ttl);

  String getCaptchaValue(String uuid);

  String consumeCaptcha(String uuid);

  int incrementLoginFailure(String normalizedUsername, Duration ttl);

  void clearLoginFailures(String normalizedUsername);

  void lockLogin(String normalizedUsername, Duration duration);

  boolean isLoginLocked(String normalizedUsername);

  void saveRefreshSession(String tokenHash, RefreshSession session, Duration ttl);

  RefreshSession consumeRefreshSession(String tokenHash);

  void blacklistAccessToken(String jti, Duration ttl);

  boolean isAccessTokenBlacklisted(String jti);

  List<String> getCachedPermissions(long tenantId, long userId);

  void cachePermissions(long tenantId, long userId, List<String> permissions, Duration ttl);

  void evictPermissions(long tenantId, long userId);
}
