package com.enterprise.platform.iam.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.iam.admin.dto.LogDtos.AuditLogView;
import com.enterprise.platform.iam.admin.entity.SysAuditLogEntity;
import com.enterprise.platform.iam.admin.mapper.SysAuditLogMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Read-only, tenant-bound audit log query: filters, paging and whitelisted sorting. */
@Service
public class AuditLogQueryService {

  private static final Map<String, String> SORTS =
      Map.of(
          "createdAt", "created_at",
          "durationMs", "duration_ms",
          "id", "id",
          "username", "username",
          "module", "module",
          "userId", "user_id");

  /** Hard upper bound for one synchronous export; callers narrow filters for larger data sets. */
  public static final int MAX_EXPORT_ROWS = 50000;

  private final SysAuditLogMapper auditLogMapper;

  public AuditLogQueryService(SysAuditLogMapper auditLogMapper) {
    this.auditLogMapper = auditLogMapper;
  }

  public PageResult<AuditLogView> list(
      long page,
      long size,
      String module,
      String username,
      Long userId,
      Integer success,
      String startTime,
      String endTime,
      String sortBy,
      String sortOrder) {
    QueryWrapper<SysAuditLogEntity> wrapper =
        buildWrapper(module, username, userId, success, startTime, endTime, sortBy, sortOrder);
    Page<SysAuditLogEntity> query =
        new Page<>(AdminQuerySupport.pageValue(page), AdminQuerySupport.sizeValue(size));
    Page<SysAuditLogEntity> result = auditLogMapper.selectPage(query, wrapper);
    List<AuditLogView> views = result.getRecords().stream().map(this::toView).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  /** Rows for the streaming Excel export, capped at {@value #MAX_EXPORT_ROWS} ordered rows. */
  public List<AuditLogView> exportList(
      String module,
      String username,
      Long userId,
      Integer success,
      String startTime,
      String endTime,
      String sortBy,
      String sortOrder) {
    QueryWrapper<SysAuditLogEntity> wrapper =
        buildWrapper(module, username, userId, success, startTime, endTime, sortBy, sortOrder);
    wrapper.last("LIMIT " + MAX_EXPORT_ROWS);
    return auditLogMapper.selectList(wrapper).stream().map(this::toView).toList();
  }

  private QueryWrapper<SysAuditLogEntity> buildWrapper(
      String module,
      String username,
      Long userId,
      Integer success,
      String startTime,
      String endTime,
      String sortBy,
      String sortOrder) {
    long tenantId = AdminQuerySupport.tenantId();
    QueryWrapper<SysAuditLogEntity> wrapper =
        new QueryWrapper<SysAuditLogEntity>().eq("tenant_id", tenantId);
    String moduleFilter = AdminQuerySupport.trimToNull(module);
    if (moduleFilter != null) {
      wrapper.like("module", moduleFilter);
    }
    String usernameFilter = AdminQuerySupport.trimToNull(username);
    if (usernameFilter != null) {
      wrapper.like("username", usernameFilter);
    }
    if (userId != null) {
      wrapper.eq("user_id", userId);
    }
    if (success != null) {
      wrapper.eq("success", success);
    }
    LocalDateTime start = AdminQuerySupport.parseTime(startTime, "startTime");
    LocalDateTime end = AdminQuerySupport.parseTime(endTime, "endTime");
    if (start != null) {
      wrapper.ge("created_at", start);
    }
    if (end != null) {
      wrapper.le("created_at", end);
    }
    AdminQuerySupport.applyOrder(wrapper, sortBy, sortOrder, SORTS, "created_at", false);
    wrapper.orderByDesc("id");
    return wrapper;
  }

  private AuditLogView toView(SysAuditLogEntity entity) {
    return new AuditLogView(
        entity.getId(),
        entity.getTraceId(),
        entity.getUserId(),
        entity.getUsername(),
        entity.getModule(),
        entity.getResource(),
        entity.getAction(),
        entity.getHttpMethod(),
        entity.getRequestUri(),
        entity.getRequestParams(),
        entity.getSuccess(),
        entity.getErrorMsg(),
        entity.getIp(),
        entity.getUserAgent(),
        entity.getDurationMs(),
        entity.getCreatedAt());
  }
}
