package com.enterprise.platform.report.service;

import com.enterprise.platform.report.config.ReportProperties;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Chooses the datasource used by report queries. When REPORT_DB_* is configured an independent
 * Hikari pool is built and every query runs on it; otherwise the primary application datasource is
 * used. The active source is exposed for query results/logs (dataSource = report|primary).
 */
@Component
public class ReportDataSourceProvider {

  private static final Logger log = LoggerFactory.getLogger(ReportDataSourceProvider.class);

  private final DataSource primary;
  private final ReportProperties properties;
  private final HikariDataSource reportDataSource;
  private final String reportUrl;

  public ReportDataSourceProvider(DataSource primary, ReportProperties properties) {
    this.primary = primary;
    this.properties = properties;
    ReportProperties.ReadOnlyDataSource cfg = properties.readOnlyDatasource();
    String url = resolveUrl(cfg);
    this.reportUrl = url;
    if (url != null && !url.isBlank()) {
      HikariConfig hikari = new HikariConfig();
      hikari.setPoolName("report-readonly-pool");
      hikari.setJdbcUrl(url);
      if (cfg != null && cfg.username() != null) {
        hikari.setUsername(cfg.username());
      }
      if (cfg != null && cfg.password() != null) {
        hikari.setPassword(cfg.password());
      }
      String driver = cfg == null ? null : cfg.driverClassName();
      if (driver == null || driver.isBlank()) {
        driver = url.startsWith("jdbc:mysql:") ? "com.mysql.cj.jdbc.Driver" : null;
      }
      if (driver != null) {
        hikari.setDriverClassName(driver);
      }
      int pool = cfg == null || cfg.maxPoolSize() <= 0 ? 5 : Math.min(cfg.maxPoolSize(), 20);
      hikari.setMaximumPoolSize(pool);
      hikari.setMinimumIdle(1);
      hikari.setReadOnly(true);
      if (url.startsWith("jdbc:mysql:")) {
        // Belt-and-braces: even the report session itself is read-only (SELECT-only validator
        // already rejects any DML/DDL, this also protects against driver-level mistakes).
        hikari.setConnectionInitSql("SET SESSION TRANSACTION READ ONLY");
      }
      hikari.setConnectionTimeout(10_000L);
      hikari.setInitializationFailTimeout(-1L);
      this.reportDataSource = new HikariDataSource(hikari);
      log.info(
          "Report datasource: report (separate read-only pool, url={}, user={})",
          reportUrl,
          cfg == null ? "" : maskUser(cfg.username()));
    } else {
      this.reportDataSource = null;
      log.info("Report datasource: primary (REPORT_DB_* not configured, falling back to primary)");
    }
  }

  private static String resolveUrl(ReportProperties.ReadOnlyDataSource cfg) {
    if (cfg == null) {
      return null;
    }
    if (cfg.url() != null && !cfg.url().isBlank()) {
      return cfg.url().trim();
    }
    if (cfg.host() == null || cfg.host().isBlank()) {
      return null;
    }
    String database = cfg.database() == null ? "" : cfg.database().trim();
    return "jdbc:mysql://"
        + cfg.host().trim()
        + ":"
        + (cfg.port() <= 0 ? 3306 : cfg.port())
        + "/"
        + database
        + "?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai"
        + "&useSSL=false&allowPublicKeyRetrieval=true";
  }

  private static String maskUser(String user) {
    if (user == null) {
      return "";
    }
    return user.length() <= 2 ? "**" : user.charAt(0) + "***";
  }

  /**
   * DataSource used for report queries: the read-only report pool when configured, else primary.
   */
  public DataSource active() {
    return reportDataSource != null ? reportDataSource : primary;
  }

  /** "report" when an independent read-only datasource is active, otherwise "primary". */
  public String activeName() {
    return reportDataSource != null ? "report" : "primary";
  }

  public boolean configured() {
    return reportDataSource != null;
  }

  public ReportDataSourceInfo info() {
    ReportProperties.ReadOnlyDataSource cfg = properties.readOnlyDatasource();
    return new ReportDataSourceInfo(
        activeName(),
        configured(),
        reportDataSource != null ? reportUrl : null,
        reportDataSource != null && cfg != null ? cfg.username() : null);
  }

  /** Validate a connection from the active report datasource (used by diagnostics). */
  public String activeUser() {
    try (Connection connection = active().getConnection()) {
      return connection.getMetaData().getUserName();
    } catch (SQLException ex) {
      return "unknown";
    }
  }

  @PreDestroy
  public void close() {
    if (reportDataSource != null) {
      reportDataSource.close();
    }
  }

  public record ReportDataSourceInfo(
      String active, boolean configured, String url, String username) {
    public String label() {
      return active == null ? "primary" : active.toLowerCase(Locale.ROOT);
    }
  }
}
