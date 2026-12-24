package com.enterprise.platform.report.service;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.report.config.ReportProperties;
import com.enterprise.platform.report.dto.ReportDtos.ColumnDef;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunResult;
import com.enterprise.platform.report.dto.ReportDtos.FieldDef;
import com.enterprise.platform.report.dto.ReportDtos.ParamDef;
import com.enterprise.platform.report.entity.ReportDatasetEntity;
import com.enterprise.platform.report.service.ReportAccessResolver.AccessPolicy;
import com.enterprise.platform.report.sql.ReportSqlValidator;
import com.enterprise.platform.report.sql.ReportSqlValidator.PreparedSql;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Clob;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a dataset query with parameter binding, tenant + row predicate injection, statement timeout,
 * hard row limit, column hiding and optional short-lived result cache.
 */
@Service
public class ReportQueryExecutor {

  private static final Logger log = LoggerFactory.getLogger(ReportQueryExecutor.class);

  private final ReportSqlValidator sqlValidator;
  private final ReportAccessResolver accessResolver;
  private final ReportDataSourceProvider dataSourceProvider;
  private final ReportParamSupport paramSupport;
  private final ReportProperties properties;
  private final ReportCache cache;
  private final UserDirectoryService userDirectoryService;
  private final JsonMapper jsonMapper;

  public ReportQueryExecutor(
      ReportSqlValidator sqlValidator,
      ReportAccessResolver accessResolver,
      ReportDataSourceProvider dataSourceProvider,
      ReportParamSupport paramSupport,
      ReportProperties properties,
      ReportCache cache,
      UserDirectoryService userDirectoryService,
      JsonMapper jsonMapper) {
    this.sqlValidator = sqlValidator;
    this.accessResolver = accessResolver;
    this.dataSourceProvider = dataSourceProvider;
    this.paramSupport = paramSupport;
    this.properties = properties;
    this.cache = cache;
    this.userDirectoryService = userDirectoryService;
    this.jsonMapper = jsonMapper;
  }

  /**
   * Executes the dataset as the current TenantContext user. cacheTtlSeconds > 0 enables the cache
   * (capped by configuration); 0 disables caching for this run.
   */
  public DatasetRunResult execute(
      ReportDatasetEntity dataset, Map<String, Object> suppliedParams, int cacheTtlSeconds) {
    Long tenantId = TenantContext.getTenantId();
    Long userId = TenantContext.getUserId();
    if (tenantId == null || userId == null) {
      throw new UnauthenticatedException();
    }
    List<Long> roleIds = userDirectoryService.findRoleIds(userId);
    List<ParamDef> defs = paramSupport.parseParams(dataset.getParamsJson());
    List<FieldDef> fieldDefs = paramSupport.parseFields(dataset.getFieldsJson());
    Map<String, Object> bind = paramSupport.coerceParams(defs, suppliedParams);

    AccessPolicy policy = accessResolver.resolve(dataset.getId(), roleIds);
    if (!policy.allowed()) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "当前角色未配置该数据集的行级权限，无法查询");
    }
    bind.put("tenantId", tenantId);
    if (policy.rowFilter() != null) {
      bind.put("currentUserId", userId);
      if (policy.needsDeptScope()) {
        bind.put("userDeptIds", accessResolver.userDeptScope(userId));
      }
    }
    PreparedSql prepared = sqlValidator.prepare(dataset.getSqlTemplate(), policy.rowFilter());
    for (String used : prepared.namedParams()) {
      if (!bind.containsKey(used)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "SQL 使用了未定义参数：" + used);
      }
    }

    int ttl = Math.min(Math.max(cacheTtlSeconds, 0), properties.maxCacheSeconds());
    boolean cacheOn = ttl > 0 && properties.cacheEnabled();
    String cacheKey = cacheOn ? cacheKey(dataset, tenantId, userId, roleIds, bind) : null;
    if (cacheOn) {
      String hit = cache.get(cacheKey);
      if (hit != null) {
        try {
          DatasetRunResult cached = jsonMapper.readValue(hit, DatasetRunResult.class);
          if (cached != null) {
            log.info(
                "report-query datasetId={} datasource={} cached=true rows={} ttlSeconds={}",
                dataset.getId(),
                dataSourceProvider.activeName(),
                cached.rowCount(),
                ttl);
            return new DatasetRunResult(
                dataSourceProvider.activeName(),
                cached.columns(),
                cached.rows(),
                cached.truncated(),
                cached.rowCount(),
                cached.maxRows(),
                cached.durationMs(),
                true);
          }
        } catch (Exception ex) {
          log.debug("Report cache payload unreadable, recomputing: {}", ex.getMessage());
        }
      }
    }

    int timeout =
        Math.max(1, dataset.getTimeoutSeconds() == null ? 15 : dataset.getTimeoutSeconds());
    int maxRows =
        Math.max(
            1, dataset.getMaxRows() == null ? properties.defaultMaxRows() : dataset.getMaxRows());
    int hardMax = Math.max(1, properties.maxMaxRows());
    maxRows = Math.min(maxRows, hardMax);
    long startedNanos = System.nanoTime();
    QueryResult queryResult;
    try {
      JdbcTemplate jdbc = new JdbcTemplate(dataSourceProvider.active());
      jdbc.setQueryTimeout(timeout);
      jdbc.setMaxRows(maxRows + 1);
      NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
      int rowsLimit = maxRows;
      ResultSetExtractor<QueryResult> extractor =
          rs -> extract(rs, rowsLimit, fieldDefs, policy.hiddenColumns());
      queryResult = named.query(prepared.sql(), bind, extractor);
    } catch (DataAccessException ex) {
      throw translate(ex, timeout);
    }
    int durationMs = (int) Math.max(0, (System.nanoTime() - startedNanos) / 1_000_000L);
    DatasetRunResult result =
        new DatasetRunResult(
            dataSourceProvider.activeName(),
            queryResult.columns(),
            queryResult.rows(),
            queryResult.truncated(),
            queryResult.rows().size(),
            maxRows,
            durationMs,
            false);
    log.info(
        "report-query datasetId={} name={} datasource={} cached=false rows={} truncated={} durationMs={} timeoutSeconds={}",
        dataset.getId(),
        dataset.getDatasetName(),
        result.dataSource(),
        result.rowCount(),
        result.truncated(),
        durationMs,
        timeout);
    if (cacheOn && cacheKey != null) {
      try {
        cache.put(cacheKey, jsonMapper.writeValueAsString(result), ttl);
      } catch (Exception ex) {
        log.debug("Report cache write skipped: {}", ex.getMessage());
      }
    }
    return result;
  }

  private QueryResult extract(
      ResultSet rs, int maxRows, List<FieldDef> fieldDefs, Set<String> hiddenColumns)
      throws SQLException {
    ResultSetMetaData meta = rs.getMetaData();
    int count = meta.getColumnCount();
    Map<String, FieldDef> fieldByName = new HashMap<>();
    for (FieldDef def : fieldDefs) {
      if (def.name() != null) {
        fieldByName.put(def.name().toLowerCase(Locale.ROOT), def);
      }
    }
    List<ColumnDef> allColumns = new ArrayList<>();
    String[] names = new String[count];
    Set<String> used = new HashSet<>();
    for (int i = 1; i <= count; i++) {
      String label = meta.getColumnLabel(i);
      if (label == null || label.isBlank()) {
        label = meta.getColumnName(i);
      }
      String name = label == null ? "col_" + i : label.trim().toLowerCase(Locale.ROOT);
      if (!used.add(name)) {
        int suffix = 2;
        while (!used.add(name + "_" + suffix)) {
          suffix++;
        }
        name = name + "_" + suffix;
      }
      names[i - 1] = name;
      FieldDef def = fieldByName.get(name);
      String type = def != null ? def.type() : jdbcType(meta.getColumnType(i));
      String display =
          def != null && def.label() != null && !def.label().isBlank() ? def.label() : name;
      allColumns.add(new ColumnDef(name, display, type));
    }
    List<Map<String, Object>> rows = new ArrayList<>();
    boolean truncated = false;
    while (rows.size() < maxRows && rs.next()) {
      Map<String, Object> row = new LinkedHashMap<>();
      for (int i = 1; i <= count; i++) {
        row.put(names[i - 1], normalizeValue(rs.getObject(i)));
      }
      rows.add(row);
    }
    if (rows.size() >= maxRows && rs.next()) {
      truncated = true;
    }
    Set<String> hidden = new HashSet<>();
    for (String h : hiddenColumns) {
      hidden.add(h.trim().toLowerCase(Locale.ROOT));
    }
    List<ColumnDef> columns = new ArrayList<>();
    for (ColumnDef column : allColumns) {
      if (!hidden.contains(column.name())) {
        columns.add(column);
      }
    }
    if (!hidden.isEmpty()) {
      List<Map<String, Object>> filtered = new ArrayList<>(rows.size());
      for (Map<String, Object> row : rows) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
          if (!hidden.contains(entry.getKey())) {
            copy.put(entry.getKey(), entry.getValue());
          }
        }
        filtered.add(copy);
      }
      rows = filtered;
    }
    return new QueryResult(columns, rows, truncated);
  }

  private String jdbcType(int sqlType) {
    return switch (sqlType) {
      case Types.NUMERIC,
          Types.DECIMAL,
          Types.INTEGER,
          Types.BIGINT,
          Types.SMALLINT,
          Types.TINYINT,
          Types.FLOAT,
          Types.DOUBLE,
          Types.REAL ->
          "NUMBER";
      case Types.DATE -> "DATE";
      case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> "DATETIME";
      case Types.BOOLEAN, Types.BIT -> "BOOLEAN";
      default -> "STRING";
    };
  }

  private Object normalizeValue(Object value) throws SQLException {
    if (value == null) {
      return null;
    }
    if (value instanceof Long number) {
      return BigDecimal.valueOf(number);
    }
    if (value instanceof BigInteger big) {
      return new BigDecimal(big);
    }
    if (value instanceof Float number) {
      return new BigDecimal(number.toString());
    }
    if (value instanceof Double number) {
      return new BigDecimal(number.toString());
    }
    if (value instanceof java.sql.Date date) {
      return date.toLocalDate();
    }
    if (value instanceof Timestamp timestamp) {
      return timestamp.toLocalDateTime();
    }
    if (value instanceof LocalDate || value instanceof LocalDateTime) {
      return value;
    }
    if (value instanceof Clob clob) {
      return clob.getSubString(1, (int) Math.min(clob.length(), 10_000));
    }
    if (value instanceof byte[]) {
      return "<binary>";
    }
    return value;
  }

  private String cacheKey(
      ReportDatasetEntity dataset,
      long tenantId,
      long userId,
      List<Long> roleIds,
      Map<String, Object> bind) {
    Map<String, Object> canonical = new TreeMap<>();
    canonical.putAll(bind);
    String paramJson;
    try {
      paramJson = jsonMapper.writeValueAsString(canonical);
    } catch (Exception ex) {
      paramJson = String.valueOf(canonical);
    }
    String roleHash = sha256(roleIds.stream().sorted().toList().toString()).substring(0, 10);
    String stamp =
        dataset.getUpdatedAt() == null
            ? String.valueOf(dataset.getId())
            : dataset.getUpdatedAt().toString();
    return "rpt:ds:"
        + tenantId
        + ":"
        + dataset.getId()
        + ":u"
        + userId
        + ":r"
        + roleHash
        + ":"
        + sha256(stamp + "|" + paramJson).substring(0, 24);
  }

  private String sha256(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder();
      for (byte b : hash) {
        sb.append(String.format("%02x", b));
      }
      return sb.toString();
    } catch (Exception ex) {
      return Integer.toHexString(value.hashCode());
    }
  }

  private BusinessException translate(DataAccessException ex, int timeoutSeconds) {
    if (isTimeout(ex)) {
      return new BusinessException(
          ErrorCode.BUSINESS_ERROR, "查询超时（超过 " + timeoutSeconds + " 秒），请优化 SQL 或增加过滤条件");
    }
    Throwable root = ex;
    while (root.getCause() != null && root.getCause() != root) {
      root = root.getCause();
    }
    if (ex instanceof BadSqlGrammarException || ex.getClass().getSimpleName().contains("Grammar")) {
      return new BusinessException(ErrorCode.PARAM_ERROR, "SQL 执行失败：" + rootMessage(root));
    }
    if (ex.getClass().getSimpleName().contains("CannotGetJdbcConnection")) {
      return new BusinessException(ErrorCode.BUSINESS_ERROR, "报表数据源不可用：" + rootMessage(root));
    }
    return new BusinessException(ErrorCode.BUSINESS_ERROR, "查询执行失败：" + rootMessage(root));
  }

  private boolean isTimeout(Throwable ex) {
    if (ex instanceof QueryTimeoutException) {
      return true;
    }
    Throwable cursor = ex;
    while (cursor != null) {
      String simple = cursor.getClass().getSimpleName().toLowerCase(Locale.ROOT);
      if (simple.contains("timeout")) {
        return true;
      }
      String message = cursor.getMessage();
      if (message != null) {
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("timeout")
            || lower.contains("timed out")
            || message.contains("超时")
            || lower.contains("statement was canceled")
            || lower.contains("statement was cancelled")) {
          return true;
        }
      }
      cursor = cursor.getCause();
    }
    return false;
  }

  private String rootMessage(Throwable root) {
    String message = root.getMessage();
    if (message == null) {
      return root.getClass().getSimpleName();
    }
    String line = message.lines().findFirst().orElse(message);
    return line.length() > 300 ? line.substring(0, 300) : line;
  }

  private record QueryResult(
      List<ColumnDef> columns, List<Map<String, Object>> rows, boolean truncated) {}
}
