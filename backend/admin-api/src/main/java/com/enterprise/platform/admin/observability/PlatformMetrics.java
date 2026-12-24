package com.enterprise.platform.admin.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Stage 13 operational gauges backed by the platform database (queried lazily on scrape).
 *
 * <p>Covers scheduler backlog/failures and recent billing callback failures so Prometheus alert
 * rules can fire without changing any business module.
 */
@Component
public class PlatformMetrics {

  private static final Logger log = LoggerFactory.getLogger(PlatformMetrics.class);

  private final JdbcTemplate jdbcTemplate;

  public PlatformMetrics(JdbcTemplate jdbcTemplate, MeterRegistry registry) {
    this.jdbcTemplate = jdbcTemplate;
    gauge(
        registry,
        "platform.jobs.enabled",
        "Enabled sys_job rows",
        "SELECT COUNT(*) FROM sys_job WHERE status = 1 AND deleted = 0");
    gauge(
        registry,
        "platform.jobs.backlog",
        "Enabled scheduled jobs whose next_run_at is in the past",
        "SELECT COUNT(*) FROM sys_job WHERE status = 1 AND deleted = 0 "
            + "AND next_run_at IS NOT NULL AND next_run_at <= NOW()");
    gauge(
        registry,
        "platform.jobs.failures.recent",
        "Failed sys_job_log rows in the last hour",
        "SELECT COUNT(*) FROM sys_job_log WHERE success = 0 "
            + "AND start_at >= DATE_SUB(NOW(), INTERVAL 1 HOUR)");
    gauge(
        registry,
        "platform.billing.callback.failures",
        "Rejected or failed billing payment callbacks in the last hour",
        "SELECT COUNT(*) FROM billing_payment_callback_log WHERE deleted = 0 "
            + "AND process_status IN ('FAILED', 'REJECTED') "
            + "AND created_at >= DATE_SUB(NOW(), INTERVAL 1 HOUR)");
  }

  private void gauge(MeterRegistry registry, String name, String description, String sql) {
    Gauge.builder(name, safeCount(sql)).description(description).register(registry);
  }

  private Supplier<Number> safeCount(String sql) {
    return () -> {
      try {
        Number value = jdbcTemplate.queryForObject(sql, Number.class);
        return value == null ? 0 : value;
      } catch (RuntimeException ex) {
        log.debug("platform metric query failed ({}): {}", sql, ex.getMessage());
        return 0;
      }
    };
  }
}
