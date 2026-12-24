package com.enterprise.platform.report.service;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.report.config.ReportProperties;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Table whitelist for dataset SQL: configured prefixes are allowed, sensitive tables are denied,
 * and every table used in a report query must carry a tenant_id column (tenant predicate is
 * injected by the SQL validator for every referenced table).
 */
@Component
public class ReportTablePolicy {

  private final ReportDataSourceProvider dataSourceProvider;
  private final ReportProperties properties;
  private final ConcurrentHashMap<String, Boolean> tenantColumnCache = new ConcurrentHashMap<>();

  public ReportTablePolicy(
      ReportDataSourceProvider dataSourceProvider, ReportProperties properties) {
    this.dataSourceProvider = dataSourceProvider;
    this.properties = properties;
  }

  public void requireAllowed(String rawTable) {
    String table = normalize(rawTable);
    if (!table.matches("[a-z_][a-z0-9_]*")) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "数据表名不合法：" + rawTable);
    }
    Set<String> denied =
        properties.deniedTables() == null
            ? Set.of()
            : Set.copyOf(
                properties.deniedTables().stream()
                    .map(t -> t == null ? "" : t.trim().toLowerCase(Locale.ROOT))
                    .toList());
    if (denied.contains(table)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "数据表禁止用于报表查询（敏感/系统表白名单外）：" + table);
    }
    boolean prefixOk = false;
    if (properties.allowedTablePrefixes() != null) {
      for (String prefix : properties.allowedTablePrefixes()) {
        if (prefix == null || prefix.isBlank()) {
          continue;
        }
        if (table.startsWith(prefix.trim().toLowerCase(Locale.ROOT))) {
          prefixOk = true;
          break;
        }
      }
    }
    if (!prefixOk) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR,
          "数据表不在允许的表前缀白名单中："
              + table
              + "（允许前缀："
              + String.join(", ", properties.allowedTablePrefixes())
              + "）");
    }
    if (!hasTenantColumn(table)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "数据表缺少 tenant_id 列，禁止用于多租户报表查询：" + table);
    }
  }

  public boolean hasTenantColumn(String table) {
    return tenantColumnCache.computeIfAbsent(table, this::lookupTenantColumn);
  }

  private boolean lookupTenantColumn(String table) {
    try (Connection connection = dataSourceProvider.active().getConnection()) {
      DatabaseMetaData meta = connection.getMetaData();
      String catalog = connection.getCatalog();
      for (String candidate : new String[] {table, table.toUpperCase(Locale.ROOT)}) {
        try (ResultSet columns = meta.getColumns(catalog, null, candidate, "tenant_id")) {
          if (columns.next()) {
            return true;
          }
        }
        try (ResultSet columns = meta.getColumns(catalog, null, candidate, "TENANT_ID")) {
          if (columns.next()) {
            return true;
          }
        }
      }
      return false;
    } catch (SQLException ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "无法校验数据表结构：" + ex.getMessage());
    }
  }

  private String normalize(String raw) {
    String value = raw == null ? "" : raw.trim();
    if (value.startsWith("`") && value.endsWith("`") && value.length() > 1) {
      value = value.substring(1, value.length() - 1);
    }
    return value.toLowerCase(Locale.ROOT);
  }
}
