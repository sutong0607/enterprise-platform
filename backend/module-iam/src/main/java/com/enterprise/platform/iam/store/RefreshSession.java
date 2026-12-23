package com.enterprise.platform.iam.store;

/** Value stored under auth:refresh:{sha256(rawRefreshToken)}. */
public record RefreshSession(long userId, long tenantId, String username) {}
