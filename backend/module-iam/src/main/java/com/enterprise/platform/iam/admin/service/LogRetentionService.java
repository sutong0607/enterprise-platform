package com.enterprise.platform.iam.admin.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Stage 14 log retention: removes audit and login-log rows older than the configured window.
 *
 * <p>Runs daily (03:30 by default) when enabled; a manual run is exposed to tests through {@link
 * #cleanup()}. Deletes in bounded batches by id so a large backlog never holds a huge transaction.
 * Retention defaults: 180 days for audit logs, 90 days for login logs. Disabled by default in the
 * H2 test profile, enabled in dev/prod via configuration.
 */
@Service
public class LogRetentionService {

  private static final Logger log = LoggerFactory.getLogger(LogRetentionService.class);

  private final JdbcTemplate jdbcTemplate;
  private final boolean enabled;
  private final int auditDays;
  private final int loginDays;
  private final int batchSize;

  public LogRetentionService(
      JdbcTemplate jdbcTemplate,
      @Value("${platform.security.log-retention.enabled:false}") boolean enabled,
      @Value("${platform.security.log-retention.audit-days:180}") int auditDays,
      @Value("${platform.security.log-retention.login-days:90}") int loginDays,
      @Value("${platform.security.log-retention.batch-size:5000}") int batchSize) {
    this.jdbcTemplate = jdbcTemplate;
    this.enabled = enabled;
    this.auditDays = Math.max(1, auditDays);
    this.loginDays = Math.max(1, loginDays);
    this.batchSize = Math.max(1, batchSize);
  }

  @Scheduled(cron = "${platform.security.log-retention.cron:0 30 3 * * *}")
  public void scheduledCleanup() {
    if (!enabled) {
      return;
    }
    try {
      Map<String, Integer> result = cleanup();
      log.info("log retention cleanup finished: {}", result);
    } catch (RuntimeException ex) {
      log.warn("log retention cleanup failed: {}", ex.getMessage());
    }
  }

  /** Deletes expired audit/login log rows in batches; returns per-table deleted row counts. */
  public Map<String, Integer> cleanup() {
    LocalDateTime now = LocalDateTime.now();
    Map<String, Integer> deleted = new LinkedHashMap<>();
    deleted.put("sys_audit_log", deleteOlderThan("sys_audit_log", now.minusDays(auditDays)));
    deleted.put("sys_login_log", deleteOlderThan("sys_login_log", now.minusDays(loginDays)));
    return deleted;
  }

  private int deleteOlderThan(String table, LocalDateTime cutoff) {
    int total = 0;
    while (true) {
      List<Long> ids =
          jdbcTemplate.queryForList(
              "SELECT id FROM " + table + " WHERE created_at < ? ORDER BY id LIMIT ?",
              Long.class,
              cutoff,
              batchSize);
      if (ids.isEmpty()) {
        break;
      }
      String placeholders = String.join(",", ids.stream().map(id -> "?").toList());
      List<Object> args = new ArrayList<>(ids);
      total +=
          jdbcTemplate.update(
              "DELETE FROM " + table + " WHERE id IN (" + placeholders + ")", args.toArray());
      if (ids.size() < batchSize) {
        break;
      }
    }
    return total;
  }
}
