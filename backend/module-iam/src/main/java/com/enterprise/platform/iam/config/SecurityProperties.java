package com.enterprise.platform.iam.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Stage 3 auth settings: JWT TTLs, captcha, failure lock and permission cache. */
@ConfigurationProperties(prefix = "platform.security")
public record SecurityProperties(
    Jwt jwt,
    String defaultTenantCode,
    long captchaTtlSeconds,
    int loginMaxFailures,
    long loginFailureWindowSeconds,
    long loginLockSeconds,
    long permissionCacheSeconds) {

  public record Jwt(String secret, long accessTokenSeconds, long refreshTokenSeconds) {}
}
