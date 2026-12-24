package com.enterprise.platform.iam.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** Small shared helpers for the Stage 6 read APIs (tenant, paging, sort whitelist, time). */
final class AdminQuerySupport {

  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private AdminQuerySupport() {}

  static long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }

  static long pageValue(long page) {
    return Math.max(page, 1L);
  }

  static long sizeValue(long size) {
    if (size < 1) {
      return 10L;
    }
    return Math.min(size, 100L);
  }

  static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  /** Select a DB column from an API-field-name whitelist; unknown values fall back. */
  static String sortColumn(String sortBy, Map<String, String> allowed, String fallback) {
    String key = trimToNull(sortBy);
    if (key == null) {
      return fallback;
    }
    return allowed.getOrDefault(key, fallback);
  }

  static boolean ascending(String sortOrder) {
    return !"desc".equalsIgnoreCase(sortOrder == null ? "" : sortOrder.trim());
  }

  static void applyOrder(
      QueryWrapper<?> wrapper,
      String sortBy,
      String sortOrder,
      Map<String, String> allowed,
      String fallbackColumn,
      boolean fallbackAscending) {
    String column = sortColumn(sortBy, allowed, fallbackColumn);
    boolean asc = trimToNull(sortBy) == null ? fallbackAscending : ascending(sortOrder);
    wrapper.orderBy(true, asc, column);
  }

  static LocalDateTime parseTime(String raw, String field) {
    String value = trimToNull(raw);
    if (value == null) {
      return null;
    }
    try {
      return LocalDateTime.parse(value.replace('T', ' '), TIME_FORMAT);
    } catch (DateTimeParseException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, field + " 时间格式必须为 yyyy-MM-dd HH:mm:ss");
    }
  }
}
