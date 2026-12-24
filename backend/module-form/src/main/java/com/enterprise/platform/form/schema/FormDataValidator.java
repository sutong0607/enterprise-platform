package com.enterprise.platform.form.schema;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.admin.dto.DictDtos.DictDataView;
import com.enterprise.platform.iam.admin.service.DictAdminService;
import com.enterprise.platform.workflow.expression.ConditionExpression;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Validates + normalizes submitted form data against an immutable schema version.
 *
 * <p>Rules are evaluated in schema field order and stop at the first error per field; the resulting
 * message list is joined by callers as {@code "表单校验失败：" + String.join("；", errors)}. The frontend
 * {@code utils/formSchema.ts} mirrors the exact same messages and order. Linkage can hide / disable
 * / require fields and replace options; hidden fields are dropped from the normalized data and
 * hidden/disabled fields do not take part in validation. Expressions that fail to evaluate (for
 * example a missing optional date in {@code $form.endDate > $form.startDate}) are treated as "not
 * matched" / "valid" so required checks remain the single source of missing errors.
 */
@Component
public class FormDataValidator {

  private final JsonMapper jsonMapper;
  private final DictAdminService dictAdminService;

  public FormDataValidator(JsonMapper jsonMapper, DictAdminService dictAdminService) {
    this.jsonMapper = jsonMapper;
    this.dictAdminService = dictAdminService;
  }

  public record Result(Map<String, Object> data, List<String> errors) {
    public boolean valid() {
      return errors.isEmpty();
    }
  }

  private static final Object SKIP = new Object();

  public Result validate(String schemaJson, Map<String, Object> rawData) {
    JsonNode schema;
    try {
      schema = jsonMapper.readTree(schemaJson);
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "表单定义 schema 无法解析");
    }
    JsonNode fields = schema == null ? null : schema.get("fields");
    if (fields == null || !fields.isArray()) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "表单定义 schema 缺少 fields");
    }

    Map<String, Object> data = new LinkedHashMap<>();
    if (rawData != null) {
      rawData.forEach(
          (key, value) -> {
            if (value != null) data.put(key, value);
          });
    }
    // 1. defaults for absent values.
    for (JsonNode field : fields) {
      String key = FormSchemaValidator.textOf(field, "key");
      if (key == null) continue;
      if ((!data.containsKey(key) || data.get(key) == null) && field.has("defaultValue")) {
        JsonNode defaultValue = field.get("defaultValue");
        if (defaultValue != null && !defaultValue.isNull()) {
          data.put(key, jsonMapper.treeToValue(defaultValue, Object.class));
        }
      }
    }
    // 2. linkage state (visibility / disabled / required / options override).
    Map<String, FieldState> states = computeStates(schema, data);

    Map<String, Object> out = new LinkedHashMap<>();
    List<String> errors = new ArrayList<>();
    for (JsonNode field : fields) {
      String key = FormSchemaValidator.textOf(field, "key");
      if (key == null) continue;
      FieldState state = states.get(key);
      if (state == null || !state.visible) continue;
      Object value = data.get(key);
      if ("DESCRIPTION".equals(typeOf(field))) continue;
      if (state.disabled) {
        // Disabled fields keep their value untouched but skip validation.
        if (value != null) out.put(key, value);
        continue;
      }
      String label = labelOf(field);
      try {
        Object normalized =
            validateValue(field, label, value, state.required, state.optionsOverride);
        if (normalized != SKIP) out.put(key, normalized);
      } catch (FieldError ex) {
        errors.add(ex.getMessage());
      }
    }

    // 3. cross-field validators evaluate on normalized data; evaluation failures are ignored.
    JsonNode validators = schema.get("validators");
    if (validators != null && validators.isArray()) {
      Map<String, Object> context = contextOf(out);
      for (JsonNode validator : validators) {
        String expression = FormSchemaValidator.textOf(validator, "expression");
        if (expression == null) continue;
        boolean passed;
        try {
          passed = ConditionExpression.evaluate(expression, context);
        } catch (RuntimeException ex) {
          continue;
        }
        if (!passed) {
          String message = FormSchemaValidator.textOf(validator, "message");
          errors.add(message == null || message.isBlank() ? "表单跨字段校验失败" : message.trim());
        }
      }
    }
    return new Result(out, errors);
  }

  // ------------------------------------------------------------------ linkage state

  private static final class FieldState {
    boolean visible = true;
    boolean disabled;
    boolean required;
    JsonNode optionsOverride;
    String dictType;
  }

  private Map<String, FieldState> computeStates(JsonNode schema, Map<String, Object> data) {
    Map<String, FieldState> states = new LinkedHashMap<>();
    for (JsonNode field : schema.get("fields")) {
      String key = FormSchemaValidator.textOf(field, "key");
      if (key == null) continue;
      FieldState state = new FieldState();
      state.disabled = FormSchemaValidator.boolOf(field, "disabled");
      state.required = FormSchemaValidator.boolOf(field, "required") || hasRequiredRule(field);
      JsonNode props = field.get("props");
      if (props != null && props.isObject()) {
        JsonNode options = props.get("options");
        if (options != null && options.isArray()) state.optionsOverride = options;
        String dictType = FormSchemaValidator.textOf(props, "dictType");
        if (dictType != null && !dictType.isBlank()) state.dictType = dictType.trim();
      }
      states.put(key, state);
    }
    JsonNode linkage = schema.get("linkage");
    if (linkage == null || !linkage.isArray()) return states;
    Map<String, Object> context = contextOf(data);
    for (JsonNode rule : linkage) {
      String when = FormSchemaValidator.textOf(rule, "when");
      String target = FormSchemaValidator.textOf(rule, "target");
      if (when == null || target == null) continue;
      FieldState state = states.get(target);
      if (state == null) continue;
      boolean matched;
      try {
        matched = ConditionExpression.evaluate(when, context);
      } catch (RuntimeException ex) {
        matched = false;
      }
      if (!matched) continue;
      if (rule.get("visible") != null && rule.get("visible").isBoolean()) {
        state.visible = rule.get("visible").asBoolean();
      }
      if (rule.get("disabled") != null && rule.get("disabled").isBoolean()) {
        state.disabled = rule.get("disabled").asBoolean();
      }
      if (rule.get("required") != null && rule.get("required").isBoolean()) {
        state.required = rule.get("required").asBoolean();
      }
      if (rule.get("options") != null && rule.get("options").isArray()) {
        state.optionsOverride = rule.get("options");
      }
    }
    return states;
  }

  public static Map<String, Object> contextOf(Map<String, Object> data) {
    Map<String, Object> context = new LinkedHashMap<>();
    context.putAll(data);
    context.put("form", data);
    return context;
  }

  // ------------------------------------------------------------------ value validation

  private Object validateValue(
      JsonNode field, String label, Object value, boolean required, JsonNode optionsOverride) {
    String type = typeOf(field);
    if ("DESCRIPTION".equals(type)) return SKIP;
    if (isEmpty(value)) {
      if (required) throw new FieldError(label + "不能为空");
      return SKIP;
    }
    switch (type) {
      case "TEXT", "TEXTAREA" -> {
        if (!(value instanceof String text)) throw new FieldError(label + "必须是文本");
        checkTextRules(field, label, text);
        return text;
      }
      case "NUMBER" -> {
        return checkNumber(field, label, value);
      }
      case "DATE" -> {
        if (!(value instanceof String text)) throw new FieldError(label + "必须是日期（yyyy-MM-dd）");
        LocalDate date = parseDate(text, label);
        checkDateRules(field, label, date);
        return text;
      }
      case "DATE_RANGE" -> {
        return checkDateRange(label, value);
      }
      case "SELECT", "RADIO" -> {
        if (!(value instanceof String text)) throw new FieldError(label + "必须是文本");
        checkOption(field, label, text, optionsOverride);
        return text;
      }
      case "MULTI_SELECT" -> {
        return checkMultiSelect(field, label, value, optionsOverride);
      }
      case "SWITCH" -> {
        if (!(value instanceof Boolean bool)) throw new FieldError(label + "必须是布尔值");
        return bool;
      }
      case "CASCADER" -> {
        return checkCascader(field, label, value);
      }
      case "SUBTABLE" -> {
        return checkSubtable(field, label, value);
      }
      case "ATTACHMENT" -> {
        return checkAttachment(field, label, value);
      }
      default -> throw new FieldError(label + "的类型不受支持：" + type);
    }
  }

  private String checkTextRules(JsonNode field, String label, String text) {
    JsonNode rules = field.get("rules");
    if (rules != null && rules.isArray()) {
      for (JsonNode rule : rules) {
        String ruleType = FormSchemaValidator.textOf(rule, "type");
        if (ruleType == null) continue;
        switch (ruleType) {
          case "minLength" -> {
            long min = longValue(rule);
            if (text.length() < min) {
              throw new FieldError(message(rule, label + "长度不能少于" + min + "个字符"));
            }
          }
          case "maxLength" -> {
            long max = longValue(rule);
            if (text.length() > max) {
              throw new FieldError(message(rule, label + "长度不能超过" + max + "个字符"));
            }
          }
          case "pattern" -> {
            String pattern = FormSchemaValidator.textOf(rule, "pattern");
            if (pattern != null && !Pattern.compile(pattern).matcher(text).find()) {
              throw new FieldError(message(rule, label + "格式不正确"));
            }
          }
          default -> {
            // required is handled before; other rule types are rejected by schema validation.
          }
        }
      }
    }
    return text;
  }

  private Object checkNumber(JsonNode field, String label, Object value) {
    BigDecimal number;
    if (value instanceof Number n) {
      number = new BigDecimal(n.toString());
    } else if (value instanceof String text && !text.isBlank()) {
      try {
        number = new BigDecimal(text.trim());
      } catch (NumberFormatException ex) {
        throw new FieldError(label + "必须是数字");
      }
    } else {
      throw new FieldError(label + "必须是数字");
    }
    JsonNode rules = field.get("rules");
    if (rules != null && rules.isArray()) {
      for (JsonNode rule : rules) {
        String ruleType = FormSchemaValidator.textOf(rule, "type");
        if (ruleType == null) continue;
        if ("min".equals(ruleType) && number.compareTo(rule.get("value").decimalValue()) < 0) {
          String raw = rule.get("value").decimalValue().stripTrailingZeros().toPlainString();
          throw new FieldError(message(rule, label + "不能小于" + raw));
        }
        if ("max".equals(ruleType) && number.compareTo(rule.get("value").decimalValue()) > 0) {
          String raw = rule.get("value").decimalValue().stripTrailingZeros().toPlainString();
          throw new FieldError(message(rule, label + "不能大于" + raw));
        }
      }
    }
    return number;
  }

  private LocalDate parseDate(String text, String label) {
    try {
      return LocalDate.parse(text);
    } catch (DateTimeParseException ex) {
      throw new FieldError(label + "必须是有效的日期（yyyy-MM-dd）");
    }
  }

  private void checkDateRules(JsonNode field, String label, LocalDate date) {
    JsonNode rules = field.get("rules");
    if (rules == null || !rules.isArray()) return;
    for (JsonNode rule : rules) {
      String ruleType = FormSchemaValidator.textOf(rule, "type");
      if ("minDate".equals(ruleType)) {
        String raw = FormSchemaValidator.textOf(rule, "value");
        if (raw != null && date.isBefore(LocalDate.parse(raw))) {
          throw new FieldError(message(rule, label + "不能早于" + raw));
        }
      }
      if ("maxDate".equals(ruleType)) {
        String raw = FormSchemaValidator.textOf(rule, "value");
        if (raw != null && date.isAfter(LocalDate.parse(raw))) {
          throw new FieldError(message(rule, label + "不能晚于" + raw));
        }
      }
    }
  }

  private Object checkDateRange(String label, Object value) {
    if (!(value instanceof List<?> list) || list.size() != 2) {
      throw new FieldError(label + "必须是包含开始和结束日期的数组");
    }
    if (!(list.get(0) instanceof String startText) || !(list.get(1) instanceof String endText)) {
      throw new FieldError(label + "必须是包含开始和结束日期的数组");
    }
    LocalDate start = parseDate(startText, label);
    LocalDate end = parseDate(endText, label);
    if (start.isAfter(end)) {
      throw new FieldError(label + "的开始日期不能晚于结束日期");
    }
    return List.of(startText, endText);
  }

  private Object checkMultiSelect(
      JsonNode field, String label, Object value, JsonNode optionsOverride) {
    if (!(value instanceof List<?> list)) throw new FieldError(label + "必须是数组");
    Set<String> out = new LinkedHashSet<>();
    for (Object item : list) {
      if (!(item instanceof String text)) throw new FieldError(label + "的值必须是文本");
      checkOption(field, label, text, optionsOverride);
      out.add(text);
    }
    JsonNode rules = field.get("rules");
    if (rules != null && rules.isArray()) {
      for (JsonNode rule : rules) {
        String ruleType = FormSchemaValidator.textOf(rule, "type");
        if ("minItems".equals(ruleType) && out.size() < longValue(rule)) {
          throw new FieldError(message(rule, label + "至少选择" + longValue(rule) + "项"));
        }
        if ("maxItems".equals(ruleType) && out.size() > longValue(rule)) {
          throw new FieldError(message(rule, label + "最多选择" + longValue(rule) + "项"));
        }
      }
    }
    return new ArrayList<>(out);
  }

  private Object checkCascader(JsonNode field, String label, Object value) {
    if (!(value instanceof List<?> path) || path.isEmpty()) {
      throw new FieldError(label + "必须是级联路径数组");
    }
    JsonNode props = field.get("props");
    JsonNode options = props == null ? null : props.get("options");
    JsonNode current = options;
    List<String> out = new ArrayList<>();
    for (int i = 0; i < path.size(); i++) {
      Object item = path.get(i);
      if (!(item instanceof String text)) {
        throw new FieldError(label + "的值必须是文本");
      }
      JsonNode matched = null;
      if (current != null && current.isArray()) {
        for (JsonNode option : current) {
          if (text.equals(FormSchemaValidator.textOf(option, "value"))) {
            matched = option;
            break;
          }
        }
      }
      if (matched == null) throw new FieldError(label + "的值不在可选项内");
      boolean hasChildren =
          matched.get("children") != null
              && matched.get("children").isArray()
              && !matched.get("children").isEmpty();
      if (hasChildren && i == path.size() - 1) {
        throw new FieldError(label + "必须选择到最后一级");
      }
      if (!hasChildren && i < path.size() - 1) {
        throw new FieldError(label + "的值不在可选项内");
      }
      current = matched.get("children");
      out.add(text);
    }
    return out;
  }

  private Object checkSubtable(JsonNode field, String label, Object value) {
    if (!(value instanceof List<?> rows)) throw new FieldError(label + "必须是数组");
    JsonNode props = field.get("props");
    JsonNode columns = props == null ? null : props.get("columns");
    if (columns == null || !columns.isArray()) {
      throw new FieldError(label + "缺少子表列定义");
    }
    int maxRows = 500;
    if (props != null
        && props.get("maxRows") != null
        && props.get("maxRows").isNumber()
        && props.get("maxRows").canConvertToInt()) {
      maxRows = props.get("maxRows").asInt();
    }
    if (rows.size() > maxRows) {
      throw new FieldError(label + "最多" + maxRows + "行");
    }
    List<Object> outRows = new ArrayList<>();
    for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
      Object row = rows.get(rowIndex);
      if (!(row instanceof Map<?, ?> rowMap)) {
        throw new FieldError(label + "第" + (rowIndex + 1) + "行必须是对象");
      }
      Map<String, Object> outRow = new LinkedHashMap<>();
      for (JsonNode column : columns) {
        String columnKey = FormSchemaValidator.textOf(column, "key");
        if (columnKey == null) continue;
        String columnLabel = labelOf(column);
        String cellLabel = label + "第" + (rowIndex + 1) + "行" + columnLabel;
        boolean columnRequired =
            FormSchemaValidator.boolOf(column, "required") || hasRequiredRule(column);
        Object normalized =
            validateValue(column, cellLabel, rowMap.get(columnKey), columnRequired, null);
        if (normalized != SKIP) outRow.put(columnKey, normalized);
      }
      outRows.add(outRow);
    }
    return outRows;
  }

  private Object checkAttachment(JsonNode field, String label, Object value) {
    if (!(value instanceof List<?> files)) throw new FieldError(label + "必须是附件数组");
    JsonNode rules = field.get("rules");
    if (rules != null && rules.isArray()) {
      for (JsonNode rule : rules) {
        if ("maxFiles".equals(FormSchemaValidator.textOf(rule, "type"))
            && files.size() > longValue(rule)) {
          throw new FieldError(message(rule, label + "最多上传" + longValue(rule) + "个附件"));
        }
      }
    }
    List<Object> out = new ArrayList<>();
    for (int i = 0; i < files.size(); i++) {
      Object item = files.get(i);
      if (!(item instanceof Map<?, ?> fileMap)) {
        throw new FieldError(label + "第" + (i + 1) + "个附件必须是对象");
      }
      Object fileId = fileMap.get("fileId");
      boolean validId = fileId instanceof String || fileId instanceof Number;
      if (!validId || String.valueOf(fileId).isBlank()) {
        throw new FieldError(label + "第" + (i + 1) + "个附件缺少 fileId");
      }
      Map<String, Object> clean = new LinkedHashMap<>();
      clean.put("fileId", String.valueOf(fileId));
      Object name = fileMap.get("name");
      if (name instanceof String text && !text.isBlank()) clean.put("name", text);
      out.add(clean);
    }
    return out;
  }

  private void checkOption(JsonNode field, String label, String value, JsonNode optionsOverride) {
    Set<String> allowed = effectiveOptions(field, label, optionsOverride);
    if (!allowed.contains(value)) throw new FieldError(label + "的值不在可选项内");
  }

  private Set<String> effectiveOptions(JsonNode field, String label, JsonNode optionsOverride) {
    if (optionsOverride != null && optionsOverride.isArray()) {
      return new LinkedHashSet<>(FormSchemaValidator.optionValues(optionsOverride));
    }
    JsonNode props = field.get("props");
    if (props != null) {
      JsonNode options = props.get("options");
      if (options != null && options.isArray()) {
        return new LinkedHashSet<>(FormSchemaValidator.optionValues(options));
      }
      String dictType = FormSchemaValidator.textOf(props, "dictType");
      if (dictType != null && !dictType.isBlank()) {
        List<DictDataView> optionsList = dictAdminService.options(dictType.trim());
        Set<String> values = new LinkedHashSet<>();
        for (DictDataView item : optionsList) {
          if (item.dictValue() != null) values.add(item.dictValue());
        }
        if (values.isEmpty()) {
          throw new FieldError(label + "引用的字典 " + dictType + " 没有可用选项");
        }
        return values;
      }
    }
    return Set.of();
  }

  // ------------------------------------------------------------------ helpers

  private static final class FieldError extends RuntimeException {
    FieldError(String message) {
      super(message);
    }
  }

  private static boolean isEmpty(Object value) {
    if (value == null) return true;
    if (value instanceof CharSequence text) return text.toString().trim().isEmpty();
    if (value instanceof List<?> list) return list.isEmpty();
    if (value instanceof Map<?, ?> map) return map.isEmpty();
    return false;
  }

  private static boolean hasRequiredRule(JsonNode field) {
    JsonNode rules = field.get("rules");
    if (rules == null || !rules.isArray()) return false;
    for (JsonNode rule : rules) {
      if ("required".equals(FormSchemaValidator.textOf(rule, "type"))) return true;
    }
    return false;
  }

  private static String message(JsonNode rule, String fallback) {
    String message = FormSchemaValidator.textOf(rule, "message");
    return message == null || message.isBlank() ? fallback : message.trim();
  }

  private static long longValue(JsonNode rule) {
    JsonNode value = rule.get("value");
    return value == null ? 0 : value.asLong(0);
  }

  private static String typeOf(JsonNode field) {
    String type = FormSchemaValidator.textOf(field, "type");
    return type == null ? "" : type.toUpperCase();
  }

  private static String labelOf(JsonNode field) {
    String label = FormSchemaValidator.textOf(field, "label");
    if (label != null && !label.isBlank()) return label.trim();
    String key = FormSchemaValidator.textOf(field, "key");
    return key == null ? "" : key;
  }
}
