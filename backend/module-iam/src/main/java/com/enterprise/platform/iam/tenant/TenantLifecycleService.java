package com.enterprise.platform.iam.tenant;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.web.TraceContext;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 14 data protection: the tenant destruction flow (soft delete → archive → physical purge).
 *
 * <p>Steps in one transaction after the guard checks:
 *
 * <ol>
 *   <li>read every tenant-scoped row from all tables whose {@code tenant_id} matches;
 *   <li>write a full JSON archive + per-table row counts into {@code sys_tenant_archive};
 *   <li>soft delete the tenant ({@code deleted=1, status=0});
 *   <li>physically DELETE every tenant-scoped row (including the tenant itself).
 * </ol>
 *
 * The archive row survives (it is excluded from the purge loop) and records {@code created_by}.
 * Guard: the default tenant (id=1) cannot be destroyed; unknown tenants are 404. Only callers
 * holding {@code system:tenant:delete} (SUPER_ADMIN by default) can reach the service.
 */
@Service
public class TenantLifecycleService {

  private static final Logger log = LoggerFactory.getLogger(TenantLifecycleService.class);
  private static final long DEFAULT_TENANT_ID = 1L;
  private static final String ARCHIVE_TABLE = "sys_tenant_archive";

  private final JdbcTemplate jdbcTemplate;
  private final JsonMapper jsonMapper;

  public TenantLifecycleService(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
    this.jdbcTemplate = jdbcTemplate;
    this.jsonMapper = jsonMapper;
  }

  @Transactional
  public TenantPurgeResult purge(long tenantId, String reason) {
    if (tenantId == DEFAULT_TENANT_ID) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "默认租户不可销毁");
    }
    List<Map<String, Object>> tenants =
        jdbcTemplate.queryForList(
            "SELECT id, tenant_code, tenant_name FROM sys_tenant WHERE id = ? AND deleted = 0",
            tenantId);
    if (tenants.isEmpty()) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "租户不存在");
    }
    String tenantCode = String.valueOf(tenants.get(0).get("tenant_code"));
    String tenantName = String.valueOf(tenants.get(0).get("tenant_name"));

    String schema = jdbcTemplate.queryForObject("SELECT SCHEMA()", String.class);
    List<String> tables =
        jdbcTemplate.queryForList(
            "SELECT table_name FROM information_schema.columns "
                + "WHERE LOWER(table_schema) = LOWER(?) AND LOWER(column_name) = 'tenant_id' "
                + "AND LOWER(table_name) <> ? ORDER BY table_name",
            String.class,
            schema,
            ARCHIVE_TABLE);

    Map<String, Integer> counts = new LinkedHashMap<>();
    Map<String, Object> archive = new LinkedHashMap<>();
    int totalRows = 0;
    for (String table : tables) {
      List<Map<String, Object>> rows =
          jdbcTemplate.queryForList("SELECT * FROM `" + table + "` WHERE tenant_id = ?", tenantId);
      if (!rows.isEmpty()) {
        String key = table.toLowerCase(java.util.Locale.ROOT);
        counts.put(key, rows.size());
        archive.put(key, rows);
        totalRows += rows.size();
      }
    }
    archive.put("_tenant", tenants.get(0));

    long archiveId = IdWorker.getId();
    LocalDateTime now = LocalDateTime.now();
    String countsJson = jsonMapper.writeValueAsString(counts);
    String archiveJson = jsonMapper.writeValueAsString(archive);
    jdbcTemplate.update(
        "INSERT INTO sys_tenant_archive (id, tenant_id, tenant_code, tenant_name, table_counts_json, "
            + "archive_json, status, reason, created_by, created_at, updated_by, updated_at, deleted, version) "
            + "VALUES (?, ?, ?, ?, ?, ?, 'ARCHIVED', ?, 0, ?, 0, ?, 0, 0)",
        archiveId,
        tenantId,
        tenantCode,
        tenantName,
        countsJson,
        archiveJson,
        reason == null ? null : reason.trim(),
        now,
        now);

    // 1) soft delete first (auditable state transition)
    jdbcTemplate.update(
        "UPDATE sys_tenant SET status = 0, deleted = 1, updated_at = ? WHERE id = ?",
        now,
        tenantId);

    // 2) physical cleanup of every tenant-scoped table (no physical FKs in this schema)
    int deleted = 0;
    for (String table : tables) {
      deleted += jdbcTemplate.update("DELETE FROM `" + table + "` WHERE tenant_id = ?", tenantId);
    }
    deleted +=
        jdbcTemplate.update(
            "DELETE FROM sys_tenant WHERE id = ? AND tenant_id = ?", tenantId, tenantId);

    log.warn(
        "tenant purged tenantId={} tenantCode={} archivedRows={} deletedRows={} archiveId={} traceId={}",
        tenantId,
        tenantCode,
        totalRows,
        deleted,
        archiveId,
        TraceContext.currentTraceId());
    return new TenantPurgeResult(
        tenantId, tenantCode, archiveId, counts, totalRows, deleted, now.toString());
  }
}
