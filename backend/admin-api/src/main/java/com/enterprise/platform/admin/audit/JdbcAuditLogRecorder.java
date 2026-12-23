package com.enterprise.platform.admin.audit;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.common.audit.AuditEvent;
import com.enterprise.platform.common.audit.AuditLogRecorder;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Writes prepared audit events to sys_audit_log; executes on the virtual-thread audit executor. */
@Repository
public class JdbcAuditLogRecorder implements AuditLogRecorder {

  private static final String INSERT_SQL =
      "INSERT INTO sys_audit_log "
          + "(id, tenant_id, trace_id, user_id, username, module, resource, action, "
          + "http_method, request_uri, request_params, success, error_msg, ip, user_agent, "
          + "duration_ms, created_by, created_at, updated_by, updated_at, deleted, version) "
          + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

  private final JdbcTemplate jdbcTemplate;

  public JdbcAuditLogRecorder(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  @Override
  public void record(AuditEvent event) {
    LocalDateTime createdAt = event.createdAt() == null ? LocalDateTime.now() : event.createdAt();
    Timestamp timestamp = Timestamp.valueOf(createdAt);
    jdbcTemplate.update(
        INSERT_SQL,
        IdWorker.getId(),
        event.tenantId(),
        event.traceId(),
        event.userId(),
        event.username(),
        event.module(),
        event.resource(),
        event.action(),
        event.httpMethod(),
        event.requestUri(),
        event.requestParams(),
        event.success() ? 1 : 0,
        event.errorMessage(),
        event.ip(),
        event.userAgent(),
        event.durationMs(),
        event.userId(),
        timestamp,
        event.userId(),
        timestamp,
        0,
        0);
  }
}
