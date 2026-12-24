package com.enterprise.platform.form.schema;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.workflow.expression.ConditionExpression;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Validates the JSON-schema + layout of a form definition (save AND publish time).
 *
 * <p>Schema contract: {@code {fields:[...], validators:[...], linkage:[...], settings:{...}}};
 * layout contract: {@code {columns, groups:[{title, columns, fields}], spans}}.
 */
@Component
public class FormSchemaValidator {

  public static final Set<String> FIELD_TYPES =
      Set.of(
          "TEXT",
          "TEXTAREA",
          "NUMBER",
          "DATE",
          "DATE_RANGE",
          "SELECT",
          "RADIO",
          "MULTI_SELECT",
          "SUBTABLE",
          "ATTACHMENT",
          "CASCADER",
          "SWITCH",
          "DESCRIPTION");
  public static final Set<String> OPTION_TYPES = Set.of("SELECT", "RADIO", "MULTI_SELECT");
  public static final Set<String> INDEXABLE_TYPES =
      Set.of(
          "TEXT",
          "TEXTAREA",
          "NUMBER",
          "DATE",
          "DATE_RANGE",
          "SELECT",
          "RADIO",
          "MULTI_SELECT",
          "CASCADER",
          "SWITCH");
  public static final Set<String> SUBTABLE_COLUMN_TYPES =
      Set.of(
          "TEXT",
          "TEXTAREA",
          "NUMBER",
          "DATE",
          "SELECT",
          "RADIO",
          "MULTI_SELECT",
          "CASCADER",
          "SWITCH",
          "ATTACHMENT");
  public static final Set<String> RULE_TYPES =
      Set.of(
          "required",
          "minLength",
          "maxLength",
          "pattern",
          "min",
          "max",
          "minItems",
          "maxItems",
          "minDate",
          "maxDate",
          "maxFiles");
  public static final String KEY_REGEX = "^[A-Za-z_][A-Za-z0-9_]{0,63}$";
  public static final String DICT_TYPE_REGEX = "^[A-Za-z0-9_-]{1,64}$";
  public static final int MAX_FIELDS = 200;
  public static final int MAX_TEXT_LENGTH = 1000;
  public static final int MAX_EXPRESSION_LENGTH = 500;
  private static final int MAX_RULES = 50;

  private final JsonMapper jsonMapper;

  public FormSchemaValidator(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  public void validateDefinition(Object schemaValue, Object layoutValue) {
    JsonNode schema = toNode(schemaValue, "schema");
    if (schema == null || !schema.isObject()) {
      fail("schema 必须是 JSON 对象");
    }
    validateSchema(schema);
    JsonNode layout = null;
    if (layoutValue != null) {
      layout = toNode(layoutValue, "layout");
      if (layout != null && !layout.isNull() && !layout.isObject()) {
        fail("layout 必须是 JSON 对象");
      }
    }
    validateLayout(schema, layout);
  }

  public void validateSchemaJson(String schemaJson, String layoutJson) {
    try {
      validateDefinition(
          jsonMapper.readTree(schemaJson),
          layoutJson == null ? null : jsonMapper.readTree(layoutJson));
    } catch (BusinessException ex) {
      throw ex;
    } catch (Exception ex) {
      fail("表单定义 JSON 无法解析：" + ex.getMessage());
    }
  }

  public JsonNode toNode(Object value, String label) {
    if (value == null) {
      return null;
    }
    try {
      return jsonMapper.valueToTree(value);
    } catch (Exception ex) {
      fail(label + " 不是合法的 JSON 结构");
      return null;
    }
  }

  // ------------------------------------------------------------------ schema

  public void validateSchema(JsonNode schema) {
    if (schema == null || !schema.isObject()) {
      fail("schema 必须是 JSON 对象");
    }
    JsonNode fields = schema.get("fields");
    if (fields == null || !fields.isArray() || fields.isEmpty()) {
      fail("schema.fields 必须是非空数组");
    }
    if (fields.size() > MAX_FIELDS) {
      fail("schema.fields 最多 " + MAX_FIELDS + " 个字段");
    }
    Set<String> keys = new HashSet<>();
    int index = 0;
    for (JsonNode field : fields) {
      validateField(field, "schema.fields[" + index + "]", keys, true);
      index++;
    }
    validateValidators(schema, keys);
    validateLinkage(schema, keys);
    validateSettings(schema);
  }

  private void validateField(JsonNode field, String path, Set<String> keys, boolean topLevel) {
    if (field == null || !field.isObject()) {
      fail(path + " 必须是对象");
    }
    String key = requiredText(field, "key", 64, path);
    if (!key.matches(KEY_REGEX)) {
      fail(path + ".key 不合法：只能包含字母、数字和下划线，且以字母或下划线开头（1~64 位）");
    }
    if (topLevel && !keys.add(key)) {
      fail(path + ".key 重复：" + key);
    }
    if (!topLevel && keys.contains(key)) {
      fail(path + ".key 重复：" + key);
    }
    if (!topLevel) {
      keys.add(key);
    }
    String label = requiredText(field, "label", 64, path);
    String type = requiredText(field, "type", 32, path).toUpperCase(Locale.ROOT);
    Set<String> allowedTypes = topLevel ? FIELD_TYPES : SUBTABLE_COLUMN_TYPES;
    if (!allowedTypes.contains(type)) {
      fail(path + ".type 不支持：" + type + "（可选 " + String.join("/", allowedTypes) + "）");
    }
    optionalBoolean(field, "required", path);
    optionalBoolean(field, "disabled", path);
    boolean indexed = optionalBoolean(field, "indexed", path);
    if (indexed) {
      if (!topLevel) {
        fail(path + ".indexed：子表列不支持可索引");
      }
      if (!INDEXABLE_TYPES.contains(type)) {
        fail(path + ".indexed：类型 " + type + " 不支持作为可索引字段");
      }
    }
    if ("DESCRIPTION".equals(type) && (truthy(field, "required") || indexed)) {
      fail(path + "：DESCRIPTION 说明文本不支持 required/indexed");
    }
    JsonNode props = optionalObject(field, "props", path);
    validateProps(type, props, path);
    JsonNode rules = optionalArray(field, "rules", path);
    validateRules(
        rules, type, path, topLevel && indexed && ("TEXT".equals(type) || "TEXTAREA".equals(type)));
    if (indexed && ("TEXT".equals(type) || "TEXTAREA".equals(type))) {
      long max = maxLengthRule(rules);
      if (max <= 0 || max > MAX_TEXT_LENGTH) {
        fail(path + ".indexed：文本字段需配置 maxLength 且不超过 " + MAX_TEXT_LENGTH);
      }
    }
    if ("SUBTABLE".equals(type)) {
      validateSubtable(props, path);
    }
    if ("DESCRIPTION".equals(type) && label.isBlank()) {
      fail(path + ".label 不能为空");
    }
  }

  private void validateProps(String type, JsonNode props, String path) {
    String propPath = path + ".props";
    if (OPTION_TYPES.contains(type)) {
      String dictType = optionalText(props, "dictType", 64, propPath);
      JsonNode options = props == null ? null : props.get("options");
      boolean hasDict = dictType != null && !dictType.isBlank();
      boolean hasOptions = options != null && options.isArray();
      if (!hasDict && !hasOptions) {
        fail(propPath + "：类型 " + type + " 需要 props.dictType 或 props.options");
      }
      if (hasDict && !dictType.matches(DICT_TYPE_REGEX)) {
        fail(propPath + ".dictType 格式不合法（字母/数字/下划线/中划线，1~64 位）");
      }
      if (hasOptions) {
        validateOptionArray(options, propPath + ".options");
      }
      if (options != null && !options.isNull() && !options.isArray()) {
        fail(propPath + ".options 必须是数组");
      }
    }
    if ("CASCADER".equals(type)) {
      JsonNode options = props == null ? null : props.get("options");
      if (options == null || !options.isArray() || options.isEmpty()) {
        fail(propPath + ".options：级联字段需提供非空的树形 options");
      }
      validateCascaderOptions(options, propPath + ".options", 1);
    }
    if ("SUBTABLE".equals(type)) {
      JsonNode columns = props == null ? null : props.get("columns");
      if (columns == null || !columns.isArray() || columns.isEmpty()) {
        fail(propPath + ".columns：子表字段需提供非空 columns");
      }
      if (columns.size() > 100) {
        fail(propPath + ".columns 最多 100 列");
      }
      if (props != null && props.has("maxRows") && !props.get("maxRows").isNull()) {
        if (!props.get("maxRows").isNumber() || !props.get("maxRows").canConvertToInt()) {
          fail(propPath + ".maxRows 必须是整数");
        }
        int maxRows = props.get("maxRows").asInt();
        if (maxRows < 1 || maxRows > 500) {
          fail(propPath + ".maxRows 必须在 1~500 之间");
        }
      }
    }
    if (props != null && !props.isObject()) {
      fail(propPath + " 必须是对象");
    }
  }

  private void validateSubtable(JsonNode props, String path) {
    if (props == null || !props.isObject()) {
      return;
    }
    JsonNode columns = props.get("columns");
    Set<String> keys = new HashSet<>();
    int i = 0;
    for (JsonNode column : columns) {
      validateField(column, path + ".props.columns[" + i + "]", keys, false);
      i++;
    }
  }

  public void validateOptionArray(JsonNode options, String path) {
    if (options == null || !options.isArray() || options.isEmpty()) {
      fail(path + " 必须是非空数组");
    }
    if (options.size() > 100) {
      fail(path + " 最多 100 个选项");
    }
    Set<String> values = new HashSet<>();
    int i = 0;
    for (JsonNode option : options) {
      if (option == null || !option.isObject()) {
        fail(path + "[" + i + "] 必须是 {label,value} 对象");
      }
      String label = optionalText(option, "label", 128, path + "[" + i + "]");
      JsonNode valueNode = option.get("value");
      if (label == null || label.isBlank()) {
        fail(path + "[" + i + "].label 不能为空");
      }
      if (valueNode == null || !valueNode.isString() || valueNode.asString().isBlank()) {
        fail(path + "[" + i + "].value 必须是非空字符串");
      }
      String value = valueNode.asString();
      if (value.length() > 128) {
        fail(path + "[" + i + "].value 不能超过 128 个字符");
      }
      if (!values.add(value)) {
        fail(path + " 的选项 value 重复：" + value);
      }
      i++;
    }
  }

  private void validateCascaderOptions(JsonNode options, String path, int depth) {
    if (depth > 5) {
      fail(path + " 级联层级不能超过 5 层");
    }
    Set<String> siblingValues = new HashSet<>();
    int i = 0;
    for (JsonNode node : options) {
      if (node == null || !node.isObject()) {
        fail(path + "[" + i + "] 必须是 {label,value,children?} 对象");
      }
      String label = optionalText(node, "label", 128, path + "[" + i + "]");
      JsonNode valueNode = node.get("value");
      if (label == null || label.isBlank()) {
        fail(path + "[" + i + "].label 不能为空");
      }
      if (valueNode == null || !valueNode.isString() || valueNode.asString().isBlank()) {
        fail(path + "[" + i + "].value 必须是非空字符串");
      }
      if (!siblingValues.add(valueNode.asString())) {
        fail(path + " 的同级选项 value 重复：" + valueNode.asString());
      }
      JsonNode children = node.get("children");
      if (children != null && !children.isNull()) {
        if (!children.isArray() || children.isEmpty()) {
          fail(path + "[" + i + "].children 必须是非空数组");
        }
        validateCascaderOptions(children, path + "[" + i + "].children", depth + 1);
      }
      i++;
    }
  }

  private void validateRules(JsonNode rules, String type, String path, boolean indexedText) {
    if (rules == null) {
      return;
    }
    if (!rules.isArray()) {
      fail(path + ".rules 必须是数组");
    }
    if (rules.size() > MAX_RULES) {
      fail(path + ".rules 最多 " + MAX_RULES + " 条");
    }
    int i = 0;
    for (JsonNode rule : rules) {
      String rulePath = path + ".rules[" + i + "]";
      if (rule == null || !rule.isObject()) {
        fail(rulePath + " 必须是对象");
      }
      String ruleType = requiredText(rule, "type", 32, rulePath);
      if (!RULE_TYPES.contains(ruleType)) {
        fail(rulePath + ".type 不支持：" + ruleType);
      }
      if (rule.has("message")) {
        String message = optionalText(rule, "message", 200, rulePath);
        if (message != null && message.isBlank()) {
          fail(rulePath + ".message 不能为空白");
        }
      }
      switch (ruleType) {
        case "required" -> {
          if ("DESCRIPTION".equals(type)) {
            fail(rulePath + "：DESCRIPTION 不支持 required");
          }
        }
        case "minLength", "maxLength" -> {
          requireApplicable(rulePath, type, "TEXT", "TEXTAREA");
          long value = requiredLong(rule, "value", rulePath);
          if (value < 0 || value > 100000) {
            fail(rulePath + ".value 必须在 0~100000 之间");
          }
        }
        case "pattern" -> {
          requireApplicable(rulePath, type, "TEXT", "TEXTAREA");
          String pattern = requiredText(rule, "pattern", 500, rulePath);
          try {
            Pattern.compile(pattern);
          } catch (PatternSyntaxException ex) {
            fail(rulePath + ".pattern 正则表达式不合法：" + ex.getMessage());
          }
        }
        case "min", "max" -> {
          requireApplicable(rulePath, type, "NUMBER");
          if (!rule.has("value") || !rule.get("value").isNumber()) {
            fail(rulePath + ".value 必须是数字");
          }
        }
        case "minItems", "maxItems" -> {
          requireApplicable(rulePath, type, "MULTI_SELECT");
          long value = requiredLong(rule, "value", rulePath);
          if (value < 0) {
            fail(rulePath + ".value 不能小于 0");
          }
        }
        case "minDate", "maxDate" -> {
          requireApplicable(rulePath, type, "DATE");
          String value = requiredText(rule, "value", 32, rulePath);
          try {
            LocalDate.parse(value);
          } catch (DateTimeParseException ex) {
            fail(rulePath + ".value 必须是 yyyy-MM-dd 日期");
          }
        }
        case "maxFiles" -> {
          requireApplicable(rulePath, type, "ATTACHMENT");
          long value = requiredLong(rule, "value", rulePath);
          if (value < 1 || value > 50) {
            fail(rulePath + ".value 必须在 1~50 之间");
          }
        }
        default -> fail(rulePath + ".type 不支持：" + ruleType);
      }
      i++;
    }
    // Cross-rule consistency checks.
    Long minLength = longRuleValue(rules, "minLength");
    Long maxLength = longRuleValue(rules, "maxLength");
    if (minLength != null && maxLength != null && minLength > maxLength) {
      fail(path + ".rules：minLength 不能大于 maxLength");
    }
    Long minItems = longRuleValue(rules, "minItems");
    Long maxItems = longRuleValue(rules, "maxItems");
    if (minItems != null && maxItems != null && minItems > maxItems) {
      fail(path + ".rules：minItems 不能大于 maxItems");
    }
    JsonNode min = nodeRuleValue(rules, "min");
    JsonNode max = nodeRuleValue(rules, "max");
    if (min != null && max != null && min.asDouble() > max.asDouble()) {
      fail(path + ".rules：min 不能大于 max");
    }
    if (indexedText) {
      long maxLen = maxLengthRule(rules);
      if (maxLen <= 0 || maxLen > MAX_TEXT_LENGTH) {
        fail(path + ".rules：可索引文本字段需配置 maxLength 且不超过 " + MAX_TEXT_LENGTH);
      }
    }
  }

  private void requireApplicable(String rulePath, String type, String... allowed) {
    for (String candidate : allowed) {
      if (candidate.equals(type)) {
        return;
      }
    }
    fail(rulePath + ".type 不适用于字段类型 " + type + "（仅支持 " + String.join("/", allowed) + "）");
  }

  private void validateValidators(JsonNode schema, Set<String> keys) {
    JsonNode validators = schema.get("validators");
    if (validators == null || validators.isNull()) {
      return;
    }
    if (!validators.isArray()) {
      fail("schema.validators 必须是数组");
    }
    if (validators.size() > 100) {
      fail("schema.validators 最多 100 条");
    }
    int i = 0;
    for (JsonNode validator : validators) {
      String path = "schema.validators[" + i + "]";
      if (validator == null || !validator.isObject()) {
        fail(path + " 必须是对象");
      }
      validateExpression(validator.get("expression"), path + ".expression");
      if (validator.has("message")) {
        String message = optionalText(validator, "message", 200, path);
        if (message != null && message.isBlank()) {
          fail(path + ".message 不能为空白");
        }
      }
      if (validator.has("fields")) {
        JsonNode fields = validator.get("fields");
        if (!fields.isArray()) {
          fail(path + ".fields 必须是字段 key 数组");
        }
        int j = 0;
        for (JsonNode item : fields) {
          if (!item.isString() || !keys.contains(item.asString())) {
            fail(path + ".fields[" + j + "] 引用了不存在的字段：" + item);
          }
          j++;
        }
      }
      i++;
    }
  }

  private void validateLinkage(JsonNode schema, Set<String> keys) {
    JsonNode linkage = schema.get("linkage");
    if (linkage == null || linkage.isNull()) {
      return;
    }
    if (!linkage.isArray()) {
      fail("schema.linkage 必须是数组");
    }
    if (linkage.size() > 100) {
      fail("schema.linkage 最多 100 条");
    }
    int i = 0;
    for (JsonNode rule : linkage) {
      String path = "schema.linkage[" + i + "]";
      if (rule == null || !rule.isObject()) {
        fail(path + " 必须是对象");
      }
      validateExpression(rule.get("when"), path + ".when");
      String target = requiredText(rule, "target", 64, path);
      if (!keys.contains(target)) {
        fail(path + ".target 引用了不存在的字段：" + target);
      }
      boolean anyAction = false;
      for (String actionName : List.of("visible", "disabled", "required")) {
        if (rule.has(actionName) && !rule.get(actionName).isNull()) {
          if (!rule.get(actionName).isBoolean()) {
            fail(path + "." + actionName + " 必须是布尔值");
          }
          anyAction = true;
        }
      }
      if (rule.has("options") && !rule.get("options").isNull()) {
        validateOptionArray(rule.get("options"), path + ".options");
        anyAction = true;
      }
      if (!anyAction) {
        fail(path + " 至少需要 visible/disabled/required/options 之一");
      }
      i++;
    }
  }

  private void validateSettings(JsonNode schema) {
    JsonNode settings = schema.get("settings");
    if (settings == null || settings.isNull()) {
      return;
    }
    if (!settings.isObject()) {
      fail("schema.settings 必须是对象");
    }
    if (settings.has("taskEditable") && !settings.get("taskEditable").isNull()) {
      if (!settings.get("taskEditable").isBoolean()) {
        fail("schema.settings.taskEditable 必须是布尔值");
      }
    }
  }

  private void validateExpression(JsonNode expressionNode, String path) {
    if (expressionNode == null || !expressionNode.isString()) {
      fail(path + " 必须是字符串表达式");
    }
    String expression = expressionNode.asString().trim();
    if (expression.isEmpty()) {
      fail(path + " 不能为空");
    }
    if (expression.length() > MAX_EXPRESSION_LENGTH) {
      fail(path + " 不能超过 " + MAX_EXPRESSION_LENGTH + " 个字符");
    }
    try {
      ConditionExpression.validate(expression);
    } catch (ConditionExpression.ExpressionException ex) {
      fail(path + " 表达式不合法：" + ex.getMessage());
    }
  }

  // ------------------------------------------------------------------ layout

  public void validateLayout(JsonNode schema, JsonNode layout) {
    if (layout == null || layout.isNull()) {
      return;
    }
    if (!layout.isObject()) {
      fail("layout 必须是 JSON 对象");
    }
    Set<String> keys = new HashSet<>();
    JsonNode fields = schema.get("fields");
    for (JsonNode field : fields) {
      keys.add(field.get("key").asString());
    }
    if (layout.has("columns") && !layout.get("columns").isNull()) {
      validateColumns(layout.get("columns"), "layout.columns");
    }
    Set<String> used = new HashSet<>();
    JsonNode groups = layout.get("groups");
    if (groups != null && !groups.isNull()) {
      if (!groups.isArray()) {
        fail("layout.groups 必须是数组");
      }
      if (groups.size() > 50) {
        fail("layout.groups 最多 50 组");
      }
      int i = 0;
      for (JsonNode group : groups) {
        String path = "layout.groups[" + i + "]";
        if (group == null || !group.isObject()) {
          fail(path + " 必须是对象");
        }
        if (group.has("title") && !group.get("title").isNull()) {
          optionalText(group, "title", 64, path);
        }
        if (group.has("columns") && !group.get("columns").isNull()) {
          validateColumns(group.get("columns"), path + ".columns");
        }
        JsonNode groupFields = group.get("fields");
        if (groupFields == null || !groupFields.isArray()) {
          fail(path + ".fields 必须是字段 key 数组");
        }
        int j = 0;
        for (JsonNode item : groupFields) {
          if (!item.isString() || !keys.contains(item.asString())) {
            fail(path + ".fields[" + j + "] 引用了不存在的字段：" + item);
          }
          if (!used.add(item.asString())) {
            fail("layout 中字段重复出现：" + item.asString());
          }
          j++;
        }
        i++;
      }
    }
    JsonNode spans = layout.get("spans");
    if (spans != null && !spans.isNull()) {
      if (!spans.isObject()) {
        fail("layout.spans 必须是 {fieldKey: span} 对象");
      }
      for (var entry : spans.properties()) {
        if (!keys.contains(entry.getKey())) {
          fail("layout.spans 引用了不存在的字段：" + entry.getKey());
        }
        JsonNode spanNode = entry.getValue();
        if (!spanNode.isNumber() || !spanNode.canConvertToInt()) {
          fail("layout.spans." + entry.getKey() + " 必须是整数");
        }
        int span = spanNode.asInt();
        if (span < 1 || span > 4) {
          fail("layout.spans." + entry.getKey() + " 必须在 1~4 之间");
        }
      }
    }
  }

  private void validateColumns(JsonNode columns, String path) {
    if (!columns.isNumber() || !columns.canConvertToInt()) {
      fail(path + " 必须是 1~4 的整数");
    }
    int value = columns.asInt();
    if (value < 1 || value > 4) {
      fail(path + " 必须在 1~4 之间");
    }
  }

  // ------------------------------------------------------------------ small helpers

  public static String textOf(JsonNode node, String field) {
    if (node == null) return null;
    JsonNode value = node.get(field);
    if (value == null || value.isNull() || !value.isString()) return null;
    return value.asString();
  }

  public static boolean boolOf(JsonNode node, String field) {
    if (node == null) return false;
    JsonNode value = node.get(field);
    return value != null && value.isBoolean() && value.asBoolean();
  }

  public static JsonNode propsOf(JsonNode field) {
    return field == null ? null : field.get("props");
  }

  public static JsonNode rulesOf(JsonNode field) {
    return field == null ? null : field.get("rules");
  }

  private static boolean truthy(JsonNode node, String field) {
    return boolOf(node, field);
  }

  private static String requiredText(JsonNode node, String field, int maxLength, String path) {
    String value = textOf(node, field);
    if (value == null || value.isBlank()) {
      fail(path + "." + field + " 不能为空");
    }
    if (value.length() > maxLength) {
      fail(path + "." + field + " 不能超过 " + maxLength + " 个字符");
    }
    return value.trim();
  }

  private static String optionalText(JsonNode node, String field, int maxLength, String path) {
    JsonNode value = node == null ? null : node.get(field);
    if (value == null || value.isNull()) {
      return null;
    }
    if (!value.isString()) {
      fail(path + "." + field + " 必须是字符串");
    }
    String text = value.asString();
    if (text.length() > maxLength) {
      fail(path + "." + field + " 不能超过 " + maxLength + " 个字符");
    }
    return text;
  }

  private static boolean optionalBoolean(JsonNode node, String field, String path) {
    JsonNode value = node.get(field);
    if (value == null || value.isNull()) {
      return false;
    }
    if (!value.isBoolean()) {
      fail(path + "." + field + " 必须是布尔值");
    }
    return value.asBoolean();
  }

  private static JsonNode optionalObject(JsonNode node, String field, String path) {
    JsonNode value = node.get(field);
    if (value == null || value.isNull()) {
      return null;
    }
    if (!value.isObject()) {
      fail(path + "." + field + " 必须是对象");
    }
    return value;
  }

  private static JsonNode optionalArray(JsonNode node, String field, String path) {
    JsonNode value = node.get(field);
    if (value == null || value.isNull()) {
      return null;
    }
    if (!value.isArray()) {
      fail(path + "." + field + " 必须是数组");
    }
    return value;
  }

  private static long requiredLong(JsonNode node, String field, String path) {
    JsonNode value = node.get(field);
    if (value == null || !value.isNumber() || !value.canConvertToLong()) {
      fail(path + "." + field + " 必须是整数");
    }
    return value.asLong();
  }

  private static Long longRuleValue(JsonNode rules, String type) {
    Long result = null;
    for (JsonNode rule : rules) {
      if (type.equals(textOf(rule, "type")) && rule.has("value") && rule.get("value").isNumber()) {
        result = rule.get("value").asLong();
      }
    }
    return result;
  }

  private static JsonNode nodeRuleValue(JsonNode rules, String type) {
    JsonNode result = null;
    for (JsonNode rule : rules) {
      if (type.equals(textOf(rule, "type")) && rule.has("value")) {
        result = rule.get("value");
      }
    }
    return result;
  }

  private static long maxLengthRule(JsonNode rules) {
    if (rules == null) return -1;
    Long value = longRuleValue(rules, "maxLength");
    return value == null ? -1 : value;
  }

  public static List<String> optionValues(JsonNode options) {
    List<String> values = new ArrayList<>();
    if (options == null || !options.isArray()) return values;
    for (JsonNode option : options) {
      if (option != null && option.isObject()) {
        JsonNode value = option.get("value");
        if (value != null && value.isString()) values.add(value.asString());
      }
    }
    return values;
  }

  private static void fail(String message) {
    throw new BusinessException(ErrorCode.PARAM_ERROR, message);
  }
}
