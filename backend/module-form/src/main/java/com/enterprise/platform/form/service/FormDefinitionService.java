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
import com.enterprise.platform.form.dto.FormDtos.DefinitionSaveRequest;
import com.enterprise.platform.form.dto.FormDtos.DefinitionView;
import com.enterprise.platform.form.entity.WfFormDefEntity;
import com.enterprise.platform.form.mapper.WfFormDefMapper;
import com.enterprise.platform.form.schema.FormSchemaValidator;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Form definition lifecycle: DRAFT editable, publish immutable, one ACTIVE version per formKey. */
@Service
public class FormDefinitionService {

  public static final String DRAFT = "DRAFT";
  public static final String ACTIVE = "ACTIVE";
  public static final String ARCHIVED = "ARCHIVED";

  private final WfFormDefMapper defMapper;
  private final JsonMapper jsonMapper;
  private final FormSchemaValidator schemaValidator;

  public FormDefinitionService(
      WfFormDefMapper defMapper, JsonMapper jsonMapper, FormSchemaValidator schemaValidator) {
    this.defMapper = defMapper;
    this.jsonMapper = jsonMapper;
    this.schemaValidator = schemaValidator;
  }

  public PageResult<DefinitionView> list(
      long page, long size, String formKey, String keyword, String status) {
    QueryWrapper<WfFormDefEntity> wrapper =
        new QueryWrapper<WfFormDefEntity>().eq("tenant_id", tenantId());
    String key = trimToNull(formKey);
    if (key != null) wrapper.eq("form_key", key);
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("form_key", kw).or().like("form_name", kw));
    }
    String st = trimToNull(status);
    if (st != null) wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    wrapper.orderByDesc("updated_at").orderByDesc("id");
    Page<WfFormDefEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<WfFormDefEntity> result = defMapper.selectPage(query, wrapper);
    // List rows omit the (potentially large) schema/layout payload; fetch detail before editing.
    List<DefinitionView> views =
        result.getRecords().stream().map(entity -> toView(entity, false)).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public DefinitionView get(long id) {
    return toView(requireDef(id), true);
  }

  public DefinitionView create(DefinitionSaveRequest request) {
    String formKey = request.formKey().trim();
    schemaValidator.validateDefinition(request.schema(), request.layout());
    int version = nz(defMapper.maxVersionIncludingDeleted(tenantId(), formKey)) + 1;
    WfFormDefEntity entity = new WfFormDefEntity();
    entity.setTenantId(tenantId());
    entity.setFormKey(formKey);
    entity.setFormName(request.formName().trim());
    entity.setFormVersion(version);
    entity.setStatus(DRAFT);
    entity.setActiveKey(null);
    entity.setSchemaJson(serialize(request.schema()));
    entity.setLayoutJson(request.layout() == null ? null : serialize(request.layout()));
    entity.setRemark(request.remark());
    try {
      defMapper.insert(entity);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "同 key 的表单定义版本已存在，请重试创建");
    }
    return toView(entity, true);
  }

  public DefinitionView update(long id, DefinitionSaveRequest request) {
    WfFormDefEntity entity = requireDef(id);
    if (!DRAFT.equals(entity.getStatus())) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "仅 DRAFT 状态的定义可修改；已发布/归档定义不可变，请新建版本（formKey 相同会自动递增版本）");
    }
    if (!entity.getFormKey().equals(request.formKey().trim())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "表单定义的 formKey 不可修改");
    }
    schemaValidator.validateDefinition(request.schema(), request.layout());
    UpdateWrapper<WfFormDefEntity> update =
        new UpdateWrapper<WfFormDefEntity>()
            .eq("tenant_id", tenantId())
            .eq("id", id)
            .eq("status", DRAFT)
            .set("form_name", request.formName().trim())
            .set("schema_json", serialize(request.schema()))
            .set("layout_json", request.layout() == null ? null : serialize(request.layout()))
            .set("remark", request.remark())
            .set("updated_by", userId())
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    if (defMapper.update(null, update) != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "表单定义状态已变化，请刷新后重试");
    }
    return toView(requireDef(id), true);
  }

  public void delete(long id) {
    WfFormDefEntity entity = requireDef(id);
    if (!DRAFT.equals(entity.getStatus())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "仅 DRAFT 状态的定义可删除；已发布/归档定义不可变");
    }
    defMapper.deleteById(entity.getId());
  }

  /**
   * Publish a DRAFT: locks every version of the same formKey, archives the previous ACTIVE, marks
   * this version ACTIVE and sets active_key. The unique index is the last line of defence for "one
   * active per formKey".
   */
  @Transactional
  public DefinitionView publish(long id) {
    WfFormDefEntity before = requireDef(id);
    long tenant = tenantId();
    defMapper.lockVersionsByKey(tenant, before.getFormKey());
    WfFormDefEntity entity = defMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "表单定义不存在或无权访问");
    }
    if (!DRAFT.equals(entity.getStatus())) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "仅 DRAFT 状态的定义可发布（当前状态 " + entity.getStatus() + "）");
    }
    schemaValidator.validateSchemaJson(entity.getSchemaJson(), entity.getLayoutJson());
    long userId = userId();
    WfFormDefEntity previous = defMapper.findActiveByKey(tenant, entity.getFormKey());
    if (previous != null && !previous.getId().equals(entity.getId())) {
      UpdateWrapper<WfFormDefEntity> archive =
          new UpdateWrapper<WfFormDefEntity>()
              .eq("tenant_id", tenant)
              .eq("id", previous.getId())
              .eq("status", ACTIVE)
              .set("status", ARCHIVED)
              .set("active_key", null)
              .set("updated_by", userId)
              .set("updated_at", LocalDateTime.now());
      int archived = defMapper.update(null, archive);
      if (archived != 1) {
        throw new BusinessException(ErrorCode.BUSINESS_ERROR, "发布冲突：旧版本状态已变化，请重试");
      }
    }
    entity.setStatus(ACTIVE);
    entity.setActiveKey(entity.getFormKey());
    try {
      defMapper.updateById(entity);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "同 formKey 已存在 ACTIVE 版本（并发发布冲突）");
    }
    return toView(entity, true);
  }

  @Transactional
  public DefinitionView disable(long id) {
    WfFormDefEntity before = requireDef(id);
    long tenant = tenantId();
    defMapper.lockVersionsByKey(tenant, before.getFormKey());
    WfFormDefEntity entity = defMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "表单定义不存在或无权访问");
    }
    if (!ACTIVE.equals(entity.getStatus())) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "仅 ACTIVE 状态的定义可停用（当前 " + entity.getStatus() + "）");
    }
    UpdateWrapper<WfFormDefEntity> archive =
        new UpdateWrapper<WfFormDefEntity>()
            .eq("tenant_id", tenant)
            .eq("id", id)
            .eq("status", ACTIVE)
            .set("status", ARCHIVED)
            .set("active_key", null)
            .set("updated_by", userId())
            .set("updated_at", LocalDateTime.now());
    int updated = defMapper.update(null, archive);
    if (updated != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "停用冲突：定义状态已变化，请刷新后重试");
    }
    entity.setStatus(ARCHIVED);
    entity.setActiveKey(null);
    return toView(entity, true);
  }

  /** The single ACTIVE definition for formKey (used when starting a new workflow instance). */
  public WfFormDefEntity requireActive(String formKey) {
    WfFormDefEntity active = defMapper.findActiveByKey(tenantId(), formKey.trim());
    if (active == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "表单定义未发布或已停用：" + formKey);
    }
    return active;
  }

  public WfFormDefEntity findActiveOrLatest(String formKey) {
    WfFormDefEntity active = defMapper.findActiveByKey(tenantId(), formKey);
    return active != null ? active : defMapper.findLatestByKey(tenantId(), formKey);
  }

  public WfFormDefEntity findByKeyAndVersion(String formKey, int formVersion) {
    return defMapper.findByKeyAndVersion(tenantId(), formKey, formVersion);
  }

  /**
   * Re-fetch a definition (any status, including archived/soft-deleted drafts) for its owner
   * tenant.
   */
  public WfFormDefEntity requireDef(long id) {
    WfFormDefEntity entity =
        defMapper.selectOne(
            new QueryWrapper<WfFormDefEntity>().eq("tenant_id", tenantId()).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "表单定义不存在或无权访问");
    }
    return entity;
  }

  public Object parseObject(String json) {
    if (json == null || json.isBlank()) return null;
    try {
      return jsonMapper.readValue(json, Object.class);
    } catch (Exception ex) {
      return json;
    }
  }

  private String serialize(Object value) {
    try {
      return jsonMapper.writeValueAsString(value);
    } catch (Exception ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "schema/layout 不是合法 JSON：" + ex.getMessage());
    }
  }

  private DefinitionView toView(WfFormDefEntity entity, boolean includeBody) {
    return new DefinitionView(
        entity.getId(),
        entity.getFormKey(),
        entity.getFormName(),
        entity.getFormVersion(),
        entity.getStatus(),
        includeBody ? parseObject(entity.getSchemaJson()) : null,
        includeBody ? parseObject(entity.getLayoutJson()) : null,
        entity.getRemark(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }

  private static int nz(Integer value) {
    return value == null ? 0 : value;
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
