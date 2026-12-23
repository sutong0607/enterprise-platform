package com.enterprise.platform.common.tenant;

/** Minimal current-user value; injected by the authentication layer in Stage 3. */
public record CurrentUser(long userId, long tenantId, String username) {}
