package com.enterprise.platform.iam.store;

/** Redis key conventions for the Stage 3 authentication state. */
public final class AuthRedisKeys {

  public static final String CAPTCHA_PREFIX = "auth:captcha:";
  public static final String LOGIN_FAIL_PREFIX = "auth:login:fail:";
  public static final String LOGIN_LOCK_PREFIX = "auth:login:lock:";
  public static final String REFRESH_PREFIX = "auth:refresh:";
  public static final String BLACKLIST_PREFIX = "auth:blacklist:";
  public static final String PERMISSION_PREFIX = "auth:perm:";

  private AuthRedisKeys() {}

  public static String captcha(String uuid) {
    return CAPTCHA_PREFIX + uuid;
  }

  public static String loginFailure(String normalizedUsername) {
    return LOGIN_FAIL_PREFIX + normalizedUsername;
  }

  public static String loginLock(String normalizedUsername) {
    return LOGIN_LOCK_PREFIX + normalizedUsername;
  }

  public static String refresh(String tokenHash) {
    return REFRESH_PREFIX + tokenHash;
  }

  public static String blacklist(String jti) {
    return BLACKLIST_PREFIX + jti;
  }

  public static String permissions(long tenantId, long userId) {
    return PERMISSION_PREFIX + tenantId + ":" + userId;
  }
}
