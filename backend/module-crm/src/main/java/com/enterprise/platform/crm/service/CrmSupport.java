package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Shared CRM constants, value normalisation and time-query helpers. */
public final class CrmSupport {

  public static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  public static final Set<String> CUSTOMER_LEVELS = Set.of("A", "B", "C");
  public static final Map<String, String> CUSTOMER_LEVEL_ALIASES =
      Map.of("重点客户", "A", "普通客户", "B", "潜力客户", "C");
  public static final Set<String> CUSTOMER_SOURCES =
      Set.of("WEB", "REFERRAL", "EXHIBITION", "PHONE", "OTHER");
  public static final Map<String, String> CUSTOMER_SOURCE_ALIASES =
      Map.of(
          "官网", "WEB",
          "转介绍", "REFERRAL",
          "展会", "EXHIBITION",
          "电话", "PHONE",
          "其他", "OTHER");
  public static final Set<String> FOLLOW_TYPES =
      Set.of("PHONE", "WECHAT", "EMAIL", "VISIT", "OTHER");
  public static final Map<String, String> FOLLOW_TYPE_ALIASES =
      Map.of("电话", "PHONE", "微信", "WECHAT", "邮件", "EMAIL", "拜访", "VISIT", "其他", "OTHER");
  public static final Set<String> OPPORTUNITY_STATUSES = Set.of("OPEN", "WON", "LOST");
  public static final java.util.List<String> STAGES =
      java.util.List.of("LEAD", "QUALIFIED", "PROPOSAL", "NEGOTIATION", "WON", "LOST");
  public static final Set<String> TERMINAL_STAGES = Set.of("WON", "LOST");
  public static final Map<String, Integer> STAGE_DEFAULT_WIN_RATE =
      Map.of("LEAD", 10, "QUALIFIED", 30, "PROPOSAL", 50, "NEGOTIATION", 70, "WON", 100, "LOST", 0);

  private CrmSupport() {}

  public static long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }

  public static long userId() {
    Long userId = TenantContext.getUserId();
    if (userId == null) {
      throw new UnauthenticatedException();
    }
    return userId;
  }

  public static String text(String raw) {
    if (raw == null) return null;
    String trimmed = raw.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  public static String requiredText(String raw, String field) {
    String value = text(raw);
    if (value == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, field + " 不能为空");
    }
    return value;
  }

  public static long page(Integer page) {
    return page == null || page < 1 ? 1 : page;
  }

  public static long size(Integer size) {
    if (size == null || size < 1) return 10;
    return Math.min(size, 100);
  }

  public static String normalizeLevel(String raw) {
    String v = text(raw);
    if (v == null) return null;
    String upper = v.toUpperCase(Locale.ROOT);
    if (CUSTOMER_LEVELS.contains(upper)) return upper;
    String alias = CUSTOMER_LEVEL_ALIASES.get(v);
    if (alias != null) return alias;
    throw new BusinessException(ErrorCode.PARAM_ERROR, "客户级别不合法：" + v + "（可选 A/B/C）");
  }

  public static String normalizeSource(String raw) {
    String v = text(raw);
    if (v == null) return null;
    String upper = v.toUpperCase(Locale.ROOT);
    if (CUSTOMER_SOURCES.contains(upper)) return upper;
    String alias = CUSTOMER_SOURCE_ALIASES.get(v);
    if (alias != null) return alias;
    throw new BusinessException(
        ErrorCode.PARAM_ERROR, "客户来源不合法：" + v + "（可选 WEB/REFERRAL/EXHIBITION/PHONE/OTHER）");
  }

  public static String normalizeFollowType(String raw) {
    String v = text(raw);
    if (v == null) return "PHONE";
    String upper = v.toUpperCase(Locale.ROOT);
    if (FOLLOW_TYPES.contains(upper)) return upper;
    String alias = FOLLOW_TYPE_ALIASES.get(v);
    if (alias != null) return alias;
    throw new BusinessException(
        ErrorCode.PARAM_ERROR, "跟进方式不合法：" + v + "（可选 PHONE/WECHAT/EMAIL/VISIT/OTHER）");
  }

  public static int normalizeCustomerType(Integer raw) {
    int value = raw == null ? 1 : raw;
    if (value != 1 && value != 2) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "customerType 只能为 1（企业）或 2（个人）");
    }
    return value;
  }

  public static int normalizeCustomerStatus(Integer raw) {
    int value = raw == null ? 1 : raw;
    if (value != 0 && value != 1) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "status 只能为 0（停用）或 1（正常）");
    }
    return value;
  }

  public static String normalizeStage(String raw) {
    String v = text(raw);
    if (v == null) return null;
    String upper = v.toUpperCase(Locale.ROOT);
    if (!STAGES.contains(upper)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "商机阶段不合法：" + v);
    }
    return upper;
  }

  public static String normalizeOpportunityStatus(String raw) {
    String v = text(raw);
    if (v == null) return null;
    String upper = v.toUpperCase(Locale.ROOT);
    if (!OPPORTUNITY_STATUSES.contains(upper)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "商机状态不合法：" + v);
    }
    return upper;
  }

  public static Integer optionalWinRate(Integer raw) {
    if (raw == null) return null;
    if (raw < 0 || raw > 100) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "赢单概率必须在 0-100 之间");
    }
    return raw;
  }

  public static LocalDateTime parseTime(String raw, String field) {
    String value = text(raw);
    if (value == null) return null;
    try {
      return LocalDateTime.parse(value, TIME_FORMAT);
    } catch (DateTimeParseException ignored) {
      // try ISO
    }
    try {
      return LocalDateTime.parse(value.replace('T', ' '), TIME_FORMAT);
    } catch (DateTimeParseException ignored) {
      // try date-only
    }
    try {
      return LocalDate.parse(value).atStartOfDay();
    } catch (DateTimeParseException ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, field + " 时间格式应为 yyyy-MM-dd HH:mm:ss（或 yyyy-MM-dd）");
    }
  }

  private static boolean isDateOnly(String raw) {
    String v = text(raw);
    return v != null && v.length() == 10 && !v.contains(":");
  }

  /** Applies an inclusive start / end time range; a date-only end covers the whole day. */
  public static void applyTimeRange(
      QueryWrapper<?> wrapper, String column, String startRaw, String endRaw, String field) {
    LocalDateTime from = parseTime(startRaw, field + "Start");
    if (from != null) {
      wrapper.ge(column, from);
    }
    LocalDateTime end = parseTime(endRaw, field + "End");
    if (end != null) {
      if (isDateOnly(endRaw)) {
        wrapper.lt(column, end.plusDays(1));
      } else {
        wrapper.le(column, end);
      }
    }
  }

  public static String like(String raw) {
    String v = text(raw);
    return v == null ? null : "%" + v + "%";
  }

  public static String quoteIds(java.util.Collection<Long> ids) {
    StringBuilder builder = new StringBuilder();
    for (Long id : ids) {
      if (builder.length() > 0) builder.append(',');
      builder.append(id);
    }
    return builder.toString();
  }

  public static String truncate(String value, int max) {
    if (value == null) return null;
    return value.length() <= max ? value : value.substring(0, max);
  }
}
