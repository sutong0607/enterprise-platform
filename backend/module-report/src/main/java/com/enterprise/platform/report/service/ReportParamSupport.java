package com.enterprise.platform.report.service;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.report.dto.ReportDtos.FieldDef;
import com.enterprise.platform.report.dto.ReportDtos.ParamDef;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Parses/validates dataset parameter and field definitions and coerces parameter values. */
@Component
public class ReportParamSupport {

  public static final Set<String> PARAM_TYPES =
      Set.of("STRING", "NUMBER", "DATE", "DATETIME", "BOOLEAN");
  public static final Set<String> FIELD_TYPES =
      Set.of("STRING", "NUMBER", "DATE", "DATETIME", "BOOLEAN");
  private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
  private static final Set<String> RESERVED = Set.of("tenantId", "currentUserId", "userDeptIds");
  private static final DateTimeFormatter DATETIME_SPACE =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private final JsonMapper jsonMapper;

  public ReportParamSupport(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  public List<ParamDef> parseParams(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      ParamDef[] arr = jsonMapper.readValue(json, ParamDef[].class);
      return arr == null ? List.of() : List.of(arr);
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "数据集参数定义 JSON 已损坏");
    }
  }

  public List<FieldDef> parseFields(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      FieldDef[] arr = jsonMapper.readValue(json, FieldDef[].class);
      return arr == null ? List.of() : List.of(arr);
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "数据集字段定义 JSON 已损坏");
    }
  }

  public List<ParamDef> normalizeParams(List<ParamDef> input) {
    List<ParamDef> params = input == null ? List.of() : input;
    if (params.size() > 30) {
      fail("参数定义最多 30 个");
    }
    List<ParamDef> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (ParamDef def : params) {
      if (def == null) {
        fail("参数定义不能为空");
      }
      String name = def.name() == null ? "" : def.name().trim();
      if (!NAME.matcher(name).matches() || name.length() > 32) {
        fail("参数名不合法（字母/数字/下划线，最长 32）：" + def.name());
      }
      if (RESERVED.contains(name)) {
        fail("参数名是系统保留名：" + name);
      }
      if (!seen.add(name)) {
        fail("参数名重复：" + name);
      }
      String type = normType(def.type(), PARAM_TYPES, "参数类型");
      String label = def.label() == null || def.label().isBlank() ? name : def.label().trim();
      if (label.length() > 64) {
        fail("参数显示名不能超过 64 个字符：" + name);
      }
      Boolean required = Boolean.TRUE.equals(def.required());
      String defaultValue = def.defaultValue();
      if (defaultValue != null && !defaultValue.isBlank()) {
        coerceValue(name, label, type, defaultValue);
      } else {
        defaultValue = null;
      }
      out.add(new ParamDef(name, label, type, defaultValue, required));
    }
    return out;
  }

  public List<FieldDef> normalizeFields(List<FieldDef> input) {
    List<FieldDef> fields = input == null ? List.of() : input;
    if (fields.size() > 200) {
      fail("字段定义最多 200 个");
    }
    List<FieldDef> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (FieldDef def : fields) {
      if (def == null) {
        fail("字段定义不能为空");
      }
      String name = def.name() == null ? "" : def.name().trim().toLowerCase(Locale.ROOT);
      if (!NAME.matcher(name).matches()) {
        fail("字段名不合法：" + def.name());
      }
      if (!seen.add(name)) {
        fail("字段名重复：" + name);
      }
      String type = normType(def.type(), FIELD_TYPES, "字段类型");
      String label = def.label() == null || def.label().isBlank() ? name : def.label().trim();
      if (label.length() > 128) {
        fail("字段显示名不能超过 128 个字符：" + name);
      }
      out.add(new FieldDef(name, label, type));
    }
    return out;
  }

  /**
   * Applies defaults, checks required/type and returns a bind map containing every declared param
   * (missing optional values are bound as null so named placeholders always resolve).
   */
  public Map<String, Object> coerceParams(List<ParamDef> defs, Map<String, Object> supplied) {
    Map<String, Object> input = supplied == null ? Map.of() : supplied;
    Set<String> declared = new HashSet<>();
    for (ParamDef def : defs) {
      declared.add(def.name());
    }
    for (String key : input.keySet()) {
      if (!declared.contains(key)) {
        fail("未知参数：" + key);
      }
    }
    Map<String, Object> bind = new LinkedHashMap<>();
    for (ParamDef def : defs) {
      Object raw = input.get(def.name());
      boolean missing = raw == null || (raw instanceof String text && text.trim().isEmpty());
      if (missing) {
        if (def.defaultValue() != null && !def.defaultValue().isBlank()) {
          bind.put(
              def.name(), coerceValue(def.name(), def.label(), def.type(), def.defaultValue()));
        } else if (Boolean.TRUE.equals(def.required())) {
          fail("缺少必填参数：" + def.label());
        } else {
          bind.put(def.name(), null);
        }
      } else {
        bind.put(def.name(), coerceValue(def.name(), def.label(), def.type(), raw));
      }
    }
    return bind;
  }

  private Object coerceValue(String name, String label, String type, Object raw) {
    try {
      return switch (type) {
        case "STRING" -> raw instanceof String s ? s : String.valueOf(raw);
        case "NUMBER" ->
            raw instanceof BigDecimal bd
                ? bd
                : raw instanceof Number number
                    ? new BigDecimal(number.toString())
                    : new BigDecimal(String.valueOf(raw).trim());
        case "DATE" -> {
          if (raw instanceof Date date) {
            yield date;
          }
          if (raw instanceof LocalDate date) {
            yield Date.valueOf(date);
          }
          yield Date.valueOf(LocalDate.parse(String.valueOf(raw).trim()));
        }
        case "DATETIME" -> {
          if (raw instanceof Timestamp timestamp) {
            yield timestamp;
          }
          if (raw instanceof LocalDateTime dateTime) {
            yield Timestamp.valueOf(dateTime);
          }
          String text = String.valueOf(raw).trim();
          LocalDateTime parsed;
          try {
            parsed = LocalDateTime.parse(text);
          } catch (DateTimeParseException ex) {
            parsed = LocalDateTime.parse(text, DATETIME_SPACE);
          }
          yield Timestamp.valueOf(parsed);
        }
        case "BOOLEAN" -> {
          if (raw instanceof Boolean bool) {
            yield bool;
          }
          String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
          if (text.equals("true") || text.equals("1") || text.equals("yes")) {
            yield true;
          }
          if (text.equals("false") || text.equals("0") || text.equals("no")) {
            yield false;
          }
          fail("参数值不是合法布尔值（" + label + "）");
          yield null;
        }
        default -> throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的参数类型：" + type);
      };
    } catch (BusinessException ex) {
      throw ex;
    } catch (RuntimeException ex) {
      fail("参数值类型不匹配：" + label + "（" + type + "） -> " + raw);
      return null;
    }
  }

  private String normType(String type, Set<String> allowed, String label) {
    String value = type == null || type.isBlank() ? "STRING" : type.trim().toUpperCase(Locale.ROOT);
    if (!allowed.contains(value)) {
      fail(label + "不支持：" + type + "（可选 " + String.join("/", allowed) + "）");
    }
    return value;
  }

  private void fail(String message) {
    throw new BusinessException(ErrorCode.PARAM_ERROR, message);
  }
}
