package com.enterprise.platform.form.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.form.dto.FormDtos.InstanceDetailView;
import com.enterprise.platform.form.dto.FormDtos.InstanceView;
import com.enterprise.platform.form.entity.FormInstanceEntity;
import com.enterprise.platform.form.entity.FormInstanceFieldEntity;
import com.enterprise.platform.form.entity.WfFormDefEntity;
import com.enterprise.platform.form.mapper.FormInstanceFieldMapper;
import com.enterprise.platform.form.mapper.FormInstanceMapper;
import com.enterprise.platform.form.mapper.WfFormDefMapper;
import com.enterprise.platform.form.schema.FormDataValidator;
import com.enterprise.platform.form.schema.FormSchemaValidator;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.workflow.service.FormBindingGateway;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Form instance storage + querying and the workflow-facing binding gateway implementation.
 *
 * <p>Data ownership: every query is explicitly constrained by tenant_id (plus the MyBatis-Plus
 * tenant interceptor); `mine=true` narrows list rows to created_by = current user. No
 * {@code @DataScope} is used. Instance rows reference the immutable definition version recorded as
 * form_version, so old instances keep rendering with their original schema.
 */
@Service
public class FormInstanceService implements FormBindingGateway {

  public static final String SUBMITTED = "SUBMITTED";
  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
  private static final int MAX_INDEX_TEXT = FormSchemaValidator.MAX_TEXT_LENGTH;

  private final WfFormDefMapper defMapper;
  private final FormInstanceMapper instanceMapper;
  private final FormInstanceFieldMapper fieldMapper;
  private final FormDefinitionService definitionService;
  private final FormDataValidator dataValidator;
  private final UserDirectoryService userDirectory;
  private final JsonMapper jsonMapper;

  public FormInstanceService(
      WfFormDefMapper defMapper,
      FormInstanceMapper instanceMapper,
      FormInstanceFieldMapper fieldMapper,
      FormDefinitionService definitionService,
      FormDataValidator dataValidator,
      UserDirectoryService userDirectory,
      JsonMapper jsonMapper) {
    this.defMapper = defMapper;
    this.instanceMapper = instanceMapper;
    this.fieldMapper = fieldMapper;
    this.definitionService = definitionService;
    this.dataValidator = dataValidator;
    this.userDirectory = userDirectory;
    this.jsonMapper = jsonMapper;
  }

  // ------------------------------------------------------------------ gateway: create / link

  @Override
  @Transactional
  public FormBinding createForStart(
      String formKey, Integer formVersion, String businessKey, Map<String, Object> formData) {
    long tenant = tenantId();
    String key = trimToNull(formKey);
    if (key == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "formKey 不能为空");
    }
    WfFormDefEntity def;
    if (formVersion == null) {
      def = defMapper.findActiveByKey(tenant, key);
      if (def == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "表单定义未发布或已停用：" + key);
      }
    } else {
      def = defMapper.findByKeyAndVersion(tenant, key, formVersion);
      if (def == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "表单定义版本不存在：" + key + " v" + formVersion);
      }
      if (!FormDefinitionService.ACTIVE.equals(def.getStatus())) {
        throw new BusinessException(
            ErrorCode.PARAM_ERROR,
            "只能按 ACTIVE 表单版本发起（" + key + " v" + formVersion + " 当前 " + def.getStatus() + "）");
      }
    }
    FormDataValidator.Result result =
        dataValidator.validate(def.getSchemaJson(), formData == null ? Map.of() : formData);
    if (!result.valid()) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "表单校验失败：" + String.join("；", result.errors()));
    }
    FormInstanceEntity entity = new FormInstanceEntity();
    entity.setTenantId(tenant);
    entity.setFormKey(def.getFormKey());
    entity.setFormName(def.getFormName());
    entity.setFormVersion(def.getFormVersion());
    entity.setBusinessKey(businessKey);
    entity.setDataJson(serialize(result.data()));
    entity.setStatus(SUBMITTED);
    instanceMapper.insert(entity);
    reindex(tenant, entity.getId(), def.getSchemaJson(), result.data());
    return new FormBinding(
        entity.getId(), def.getFormKey(), def.getFormVersion(), def.getFormName(), result.data());
  }

  @Override
  public void linkInstance(long formInstanceId, long workflowInstanceId) {
    long tenant = tenantId();
    UpdateWrapper<FormInstanceEntity> update =
        new UpdateWrapper<FormInstanceEntity>()
            .eq("tenant_id", tenant)
            .eq("id", formInstanceId)
            .set("wf_instance_id", workflowInstanceId)
            .set("updated_by", userId())
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    if (instanceMapper.update(null, update) != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "关联流程实例失败：表单实例不存在或状态已变化");
    }
  }

  @Override
  public FormSnapshot snapshot(String formKey, Integer formVersion) {
    if (formKey == null || formVersion == null) return null;
    WfFormDefEntity def = defMapper.findByKeyAndVersion(tenantId(), formKey, formVersion);
    if (def == null) return null;
    return new FormSnapshot(
        def.getFormKey(),
        def.getFormVersion(),
        def.getFormName(),
        definitionService.parseObject(def.getSchemaJson()),
        definitionService.parseObject(def.getLayoutJson()));
  }

  // ------------------------------------------------------------------ gateway: pending-task edit

  @Override
  @Transactional
  public Map<String, Object> updateDataForTask(long formInstanceId, Map<String, Object> formData) {
    long tenant = tenantId();
    FormInstanceEntity instance = instanceMapper.selectForUpdate(tenant, formInstanceId);
    if (instance == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "表单实例不存在或无权访问");
    }
    WfFormDefEntity def =
        defMapper.findByKeyAndVersion(tenant, instance.getFormKey(), instance.getFormVersion());
    if (def == null) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR,
          "表单实例记录的版本不存在：" + instance.getFormKey() + " v" + instance.getFormVersion());
    }
    if (!isTaskEditable(def.getSchemaJson())) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "该表单未开启审批中编辑（settings.taskEditable=false）");
    }
    FormDataValidator.Result result =
        dataValidator.validate(def.getSchemaJson(), formData == null ? Map.of() : formData);
    if (!result.valid()) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "表单校验失败：" + String.join("；", result.errors()));
    }
    UpdateWrapper<FormInstanceEntity> update =
        new UpdateWrapper<FormInstanceEntity>()
            .eq("tenant_id", tenant)
            .eq("id", instance.getId())
            .eq("status", SUBMITTED)
            .set("data_json", serialize(result.data()))
            .set("updated_by", userId())
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    if (instanceMapper.update(null, update) != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "表单数据已被修改，请刷新后重试");
    }
    reindex(tenant, instance.getId(), def.getSchemaJson(), result.data());
    return result.data();
  }

  private boolean isTaskEditable(String schemaJson) {
    try {
      JsonNode schema = jsonMapper.readTree(schemaJson);
      JsonNode settings = schema == null ? null : schema.get("settings");
      JsonNode editable = settings == null ? null : settings.get("taskEditable");
      return editable != null && editable.isBoolean() && editable.asBoolean();
    } catch (Exception ex) {
      return false;
    }
  }

  // ------------------------------------------------------------------ queries

  public PageResult<InstanceView> list(
      long page,
      long size,
      String formKey,
      String businessKey,
      String status,
      Boolean mine,
      String keyword,
      String startTime,
      String endTime,
      String fieldKey,
      String fieldOp,
      String fieldValue,
      String fieldValue2) {
    long tenant = tenantId();
    QueryWrapper<FormInstanceEntity> wrapper =
        new QueryWrapper<FormInstanceEntity>().eq("tenant_id", tenant);
    String key = trimToNull(formKey);
    if (key != null) wrapper.eq("form_key", key);
    String biz = trimToNull(businessKey);
    if (biz != null) wrapper.eq("business_key", biz);
    String st = trimToNull(status);
    if (st != null) wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    if (Boolean.TRUE.equals(mine)) wrapper.eq("created_by", userId());
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(
          w -> w.like("form_name", kw).or().like("business_key", kw).or().like("form_key", kw));
    }
    LocalDateTime start = parseTime(startTime, "startTime");
    LocalDateTime end = parseTime(endTime, "endTime");
    if (start != null) wrapper.ge("created_at", start);
    if (end != null) wrapper.le("created_at", end);
    String fk = trimToNull(fieldKey);
    if (fk != null) {
      applyFieldFilter(wrapper, tenant, key, fk, fieldOp, fieldValue, fieldValue2);
    }
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<FormInstanceEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<FormInstanceEntity> result = instanceMapper.selectPage(query, wrapper);
    List<InstanceView> views =
        result.getRecords().stream().map(entity -> toView(entity, false)).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public InstanceDetailView detail(long id) {
    long tenant = tenantId();
    FormInstanceEntity entity =
        instanceMapper.selectOne(
            new QueryWrapper<FormInstanceEntity>().eq("tenant_id", tenant).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "表单实例不存在或无权访问");
    }
    WfFormDefEntity def =
        defMapper.findByKeyAndVersion(tenant, entity.getFormKey(), entity.getFormVersion());
    if (def == null) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR,
          "表单实例记录的版本不存在：" + entity.getFormKey() + " v" + entity.getFormVersion());
    }
    return new InstanceDetailView(
        toView(entity, true),
        definitionService.parseObject(def.getSchemaJson()),
        definitionService.parseObject(def.getLayoutJson()));
  }

  // ------------------------------------------------------------------ indexable field filter

  private void applyFieldFilter(
      QueryWrapper<FormInstanceEntity> wrapper,
      long tenant,
      String formKey,
      String fieldKey,
      String rawOp,
      String rawValue,
      String rawValue2) {
    if (formKey == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "按关键字段筛选时 formKey 必填");
    }
    WfFormDefEntity def = definitionService.findActiveOrLatest(formKey);
    if (def == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "表单定义不存在：" + formKey);
    }
    JsonNode field = findField(def.getSchemaJson(), fieldKey);
    if (field == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "表单字段不存在：" + fieldKey);
    }
    if (!FormSchemaValidator.boolOf(field, "indexed")) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "字段未标记为可索引（indexed=true）：" + fieldKey);
    }
    String type = FormSchemaValidator.textOf(field, "type");
    type = type == null ? "" : type.toUpperCase(Locale.ROOT);
    String op = rawOp == null || rawOp.isBlank() ? "eq" : rawOp.trim().toLowerCase(Locale.ROOT);
    String value = rawValue == null ? "" : rawValue.trim();
    String value2 = rawValue2 == null ? "" : rawValue2.trim();
    if (value.isEmpty()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "fieldValue 不能为空");
    }
    String base =
        "EXISTS (SELECT 1 FROM form_instance_field f WHERE f.tenant_id = form_instance.tenant_id"
            + " AND f.instance_id = form_instance.id AND f.field_key = {0} AND f.deleted = 0";
    switch (type) {
      case "NUMBER" -> {
        BigDecimal first = decimalOf(value, fieldKey);
        if ("eq".equals(op)) {
          wrapper.apply(base + " AND f.value_number = {1})", fieldKey, first);
        } else if ("between".equals(op)) {
          BigDecimal second = decimalOf(value2, fieldKey);
          if (first.compareTo(second) > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "fieldValue 不能大于 fieldValue2");
          }
          wrapper.apply(
              base + " AND f.value_number >= {1} AND f.value_number <= {2})",
              fieldKey,
              first,
              second);
        } else {
          throw new BusinessException(
              ErrorCode.PARAM_ERROR, "数字字段仅支持 eq/between 筛选（不支持 " + op + "）");
        }
      }
      case "DATE", "DATE_RANGE" -> {
        LocalDate first = dateOf(value, fieldKey);
        if ("eq".equals(op)) {
          wrapper.apply(
              base + " AND f.value_date >= {1} AND f.value_date < {2})",
              fieldKey,
              first.atStartOfDay(),
              first.plusDays(1).atStartOfDay());
        } else if ("between".equals(op)) {
          LocalDate second = dateOf(value2, fieldKey);
          if (first.isAfter(second)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "fieldValue 不能晚于 fieldValue2");
          }
          wrapper.apply(
              base + " AND f.value_date >= {1} AND f.value_date < {2})",
              fieldKey,
              first.atStartOfDay(),
              second.plusDays(1).atStartOfDay());
        } else {
          throw new BusinessException(
              ErrorCode.PARAM_ERROR, "日期字段仅支持 eq/between 筛选（不支持 " + op + "）");
        }
      }
      default -> {
        if ("eq".equals(op)) {
          wrapper.apply(base + " AND f.value_text = {1})", fieldKey, value);
        } else if ("like".equals(op)) {
          wrapper.apply(base + " AND f.value_text LIKE {1})", fieldKey, "%" + value + "%");
        } else {
          throw new BusinessException(
              ErrorCode.PARAM_ERROR, "字段 " + fieldKey + " 仅支持 eq/like 筛选（不支持 " + op + "）");
        }
      }
    }
  }

  private JsonNode findField(String schemaJson, String fieldKey) {
    try {
      JsonNode schema = jsonMapper.readTree(schemaJson);
      JsonNode fields = schema == null ? null : schema.get("fields");
      if (fields == null || !fields.isArray()) return null;
      for (JsonNode field : fields) {
        if (fieldKey.equals(FormSchemaValidator.textOf(field, "key"))) return field;
      }
      return null;
    } catch (Exception ex) {
      return null;
    }
  }

  private BigDecimal decimalOf(String value, String fieldKey) {
    try {
      return new BigDecimal(value);
    } catch (NumberFormatException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "字段 " + fieldKey + " 的筛选值必须是数字：" + value);
    }
  }

  private LocalDate dateOf(String value, String fieldKey) {
    try {
      return LocalDate.parse(value);
    } catch (DateTimeParseException ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "字段 " + fieldKey + " 的筛选值必须是 yyyy-MM-dd 日期：" + value);
    }
  }

  // ------------------------------------------------------------------ indexing

  private void reindex(long tenant, long instanceId, String schemaJson, Map<String, Object> data) {
    fieldMapper.deleteByInstance(tenant, instanceId);
    JsonNode schema;
    try {
      schema = jsonMapper.readTree(schemaJson);
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "表单定义 schema 无法解析");
    }
    JsonNode fields = schema.get("fields");
    if (fields == null || !fields.isArray()) return;
    for (JsonNode field : fields) {
      if (!FormSchemaValidator.boolOf(field, "indexed")) continue;
      String key = FormSchemaValidator.textOf(field, "key");
      if (key == null || !data.containsKey(key)) continue;
      Object value = data.get(key);
      if (value == null) continue;
      String type = FormSchemaValidator.textOf(field, "type");
      type = type == null ? "" : type.toUpperCase(Locale.ROOT);
      FormInstanceFieldEntity row = new FormInstanceFieldEntity();
      row.setTenantId(tenant);
      row.setInstanceId(instanceId);
      row.setFieldKey(key);
      boolean populated = false;
      switch (type) {
        case "TEXT", "TEXTAREA", "SELECT", "RADIO" -> {
          row.setValueText(truncate(String.valueOf(value)));
          populated = true;
        }
        case "NUMBER" -> {
          row.setValueNumber(
              value instanceof BigDecimal decimal
                  ? decimal
                  : new BigDecimal(String.valueOf(value)));
          populated = true;
        }
        case "DATE" -> {
          row.setValueDate(LocalDate.parse(String.valueOf(value)).atStartOfDay());
          populated = true;
        }
        case "DATE_RANGE" -> {
          if (value instanceof List<?> range && range.size() == 2) {
            row.setValueDate(LocalDate.parse(String.valueOf(range.get(0))).atStartOfDay());
            row.setValueText(truncate(range.get(0) + "~" + range.get(1)));
            populated = true;
          }
        }
        case "SWITCH" -> {
          row.setValueText(String.valueOf(value));
          populated = true;
        }
        case "MULTI_SELECT" -> {
          if (value instanceof List<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object item : list) parts.add(String.valueOf(item));
            row.setValueText(truncate(String.join(",", parts)));
            populated = true;
          }
        }
        case "CASCADER" -> {
          if (value instanceof List<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object item : list) parts.add(String.valueOf(item));
            row.setValueText(truncate(String.join("/", parts)));
            populated = true;
          }
        }
        default -> {
          // Non-indexable types are rejected at schema validation time; ignore defensively.
        }
      }
      if (populated) fieldMapper.insert(row);
    }
  }

  private static String truncate(String text) {
    if (text == null) return null;
    return text.length() <= MAX_INDEX_TEXT ? text : text.substring(0, MAX_INDEX_TEXT);
  }

  // ------------------------------------------------------------------ mapping / helpers

  private InstanceView toView(FormInstanceEntity entity, boolean includeData) {
    return new InstanceView(
        entity.getId(),
        entity.getFormKey(),
        entity.getFormName(),
        entity.getFormVersion(),
        entity.getBusinessKey(),
        entity.getStatus(),
        entity.getWfInstanceId(),
        includeData ? definitionService.parseObject(entity.getDataJson()) : null,
        entity.getCreatedBy(),
        entity.getCreatedBy() == null ? null : userDirectory.displayName(entity.getCreatedBy()),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }

  private String serialize(Object value) {
    try {
      return jsonMapper.writeValueAsString(value);
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "表单数据不是合法 JSON：" + ex.getMessage());
    }
  }

  private LocalDateTime parseTime(String raw, String field) {
    String text = trimToNull(raw);
    if (text == null) return null;
    try {
      return LocalDateTime.parse(text, TIME_FORMAT);
    } catch (DateTimeParseException ignored) {
      // try the other accepted shapes
    }
    try {
      return LocalDateTime.parse(text);
    } catch (DateTimeParseException ignored) {
      // try date-only
    }
    try {
      return LocalDate.parse(text).atStartOfDay();
    } catch (DateTimeParseException ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, field + " 时间格式应为 yyyy-MM-dd HH:mm:ss（或 ISO 日期）");
    }
  }

  private String trimToNull(String value) {
    if (value == null) return null;
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) throw new UnauthenticatedException();
    return tenantId;
  }

  private long userId() {
    CurrentUser user = TenantContext.get();
    if (user == null) throw new UnauthenticatedException();
    return user.userId();
  }
}
