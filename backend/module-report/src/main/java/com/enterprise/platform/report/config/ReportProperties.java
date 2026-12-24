package com.enterprise.platform.report.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Stage 11 report settings: SQL guardrails, query limits, cache and the optional read-only source.
 */
@ConfigurationProperties(prefix = "platform.report")
public record ReportProperties(
    int defaultTimeoutSeconds,
    int minTimeoutSeconds,
    int maxTimeoutSeconds,
    int defaultMaxRows,
    int maxMaxRows,
    int maxTables,
    int maxCacheSeconds,
    int maxSnapshotRows,
    int pdfMaxRows,
    boolean cacheEnabled,
    String cacheProvider,
    List<String> allowedTablePrefixes,
    List<String> deniedTables,
    ReadOnlyDataSource readOnlyDatasource) {

  /**
   * Optional independent read-only database (REPORT_DB_* env vars); blank url + host => primary.
   */
  public record ReadOnlyDataSource(
      String url,
      String host,
      int port,
      String database,
      String username,
      String password,
      String driverClassName,
      int maxPoolSize) {}
}
