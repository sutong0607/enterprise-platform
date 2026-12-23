package com.enterprise.platform.common.audit;

import java.time.LocalDateTime;

/** Data captured on the request thread and handed to the asynchronous audit writer. */
public record AuditEvent(
    long tenantId,
    long userId,
    String username,
    String traceId,
    String module,
    String resource,
    String action,
    String httpMethod,
    String requestUri,
    String requestParams,
    boolean success,
    String errorMessage,
    String ip,
    String userAgent,
    long durationMs,
    LocalDateTime createdAt) {}
