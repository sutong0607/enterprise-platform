package com.enterprise.platform.iam.admin.dto;

import java.time.LocalDateTime;

/** Read-only views for audit and login log queries. */
public final class LogDtos {

  private LogDtos() {}

  public record AuditLogView(
      Long id,
      String traceId,
      Long userId,
      String username,
      String module,
      String resource,
      String action,
      String httpMethod,
      String requestUri,
      String requestParams,
      Integer success,
      String errorMsg,
      String ip,
      String userAgent,
      Long durationMs,
      LocalDateTime createdAt) {}

  public record LoginLogView(
      Long id,
      Long userId,
      String username,
      String loginType,
      Integer success,
      String ip,
      String userAgent,
      String message,
      LocalDateTime createdAt) {}
}
