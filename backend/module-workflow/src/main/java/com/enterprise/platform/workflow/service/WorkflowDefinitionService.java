package com.enterprise.platform.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.workflow.definition.WorkflowDefinitionSupport;
import com.enterprise.platform.workflow.definition.WorkflowModel;
import com.enterprise.platform.workflow.dto.WorkflowDtos.DefinitionSaveRequest;
import com.enterprise.platform.workflow.dto.WorkflowDtos.DefinitionView;
import com.enterprise.platform.workflow.entity.WfDefEntity;
import com.enterprise.platform.workflow.mapper.WfDefMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Definition lifecycle: DRAFT is editable, publish makes it immutable, one ACTIVE per defKey. */
@Service
public class WorkflowDefinitionService {

  private static final String DRAFT = "DRAFT";
  private static final String ACTIVE = "ACTIVE";
  private static final String ARCHIVED = "ARCHIVED";

  private final WfDefMapper defMapper;
  private final JsonMapper jsonMapper;

  public WorkflowDefinitionService(WfDefMapper defMapper, JsonMapper jsonMapper) {
    this.defMapper = defMapper;
    this.jsonMapper = jsonMapper;
  }

  public PageResult<DefinitionView> list(
      long page, long size, String defKey, String keyword, String status) {
    QueryWrapper<WfDefEntity> wrapper = new QueryWrapper<WfDefEntity>().eq("tenant_id", tenantId());
    String key = trimToNull(defKey);
    if (key != null) wrapper.eq("def_key", key);
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("def_key", kw).or().like("def_name", kw));
    }
    String st = trimToNull(status);
    if (st != null) wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    wrapper.orderByDesc("updated_at").orderByDesc("id");
    Page<WfDefEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<WfDefEntity> result = defMapper.selectPage(query, wrapper);
    // List rows omit the (potentially large) definition payload; fetch detail before editing.
    List<DefinitionView> views =
        result.getRecords().stream().map(entity -> toView(entity, false)).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public DefinitionView get(long id) {
    return toView(requireDef(id), true);
  }

  public DefinitionView create(DefinitionSaveRequest request) {
    String defKey = request.defKey().trim();
    String json = serializeDefinition(request.definition());
    WorkflowDefinitionSupport.parseAndValidate(jsonMapper, json);
    int version = defMapper.maxVersionIncludingDeleted(tenantId(), defKey) + 1;
    WfDefEntity entity = new WfDefEntity();
    entity.setTenantId(tenantId());
    entity.setDefKey(defKey);
    entity.setDefName(request.defName().trim());
    entity.setDefVersion(version);
    entity.setStatus(DRAFT);
    entity.setActiveKey(null);
    entity.setDefinitionJson(json);
    entity.setRemark(request.remark());
    try {
      defMapper.insert(entity);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "同 key 的流程定义版本已存在，请重试创建");
    }
    return toView(entity, true);
  }

  public DefinitionView update(long id, DefinitionSaveRequest request) {
    WfDefEntity entity = requireDef(id);
    if (!DRAFT.equals(entity.getStatus())) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "仅 DRAFT 状态的定义可修改；已发布/归档定义不可变，请新建版本（defKey 相同会自动递增版本）");
    }
    if (!entity.getDefKey().equals(request.defKey().trim())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "流程定义的 defKey 不可修改");
    }
    String json = serializeDefinition(request.definition());
    WorkflowDefinitionSupport.parseAndValidate(jsonMapper, json);
    entity.setDefName(request.defName().trim());
    entity.setDefinitionJson(json);
    entity.setRemark(request.remark());
    defMapper.updateById(entity);
    return toView(entity, true);
  }

  public void delete(long id) {
    WfDefEntity entity = requireDef(id);
    if (!DRAFT.equals(entity.getStatus())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "仅 DRAFT 状态的定义可删除；已发布/归档定义不可变");
    }
    defMapper.deleteById(entity.getId());
  }

  /**
   * Publish a DRAFT: locks every version of the same defKey, archives the previous ACTIVE, marks
   * this version ACTIVE and sets active_key. The unique index (tenant_id, active_key) is the last
   * line of defence for "one active per key".
   */
  @Transactional
  public DefinitionView publish(long id) {
    WfDefEntity before = requireDef(id);
    long tenant = tenantId();
    // Serialize concurrent publish calls for the same defKey (SELECT ... FOR UPDATE).
    defMapper.lockVersionsByKey(tenant, before.getDefKey());
    WfDefEntity entity = defMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "流程定义不存在或无权访问");
    }
    if (!DRAFT.equals(entity.getStatus())) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "仅 DRAFT 状态的定义可发布（当前状态 " + entity.getStatus() + "）");
    }
    // Re-validate at publish time; definition versions are immutable after this point.
    WorkflowDefinitionSupport.parseAndValidate(jsonMapper, entity.getDefinitionJson());
    long userId = userId();
    WfDefEntity previous = defMapper.findActiveByKey(tenant, entity.getDefKey());
    if (previous != null && !previous.getId().equals(entity.getId())) {
      UpdateWrapper<WfDefEntity> archive =
          new UpdateWrapper<WfDefEntity>()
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
    entity.setActiveKey(entity.getDefKey());
    try {
      defMapper.updateById(entity);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "同 defKey 已存在 ACTIVE 版本（并发发布冲突）");
    }
    return toView(entity, true);
  }

  /**
   * Disable (archive) the ACTIVE version of a definition; instances keep their version snapshot.
   */
  @Transactional
  public DefinitionView disable(long id) {
    WfDefEntity before = requireDef(id);
    long tenant = tenantId();
    defMapper.lockVersionsByKey(tenant, before.getDefKey());
    WfDefEntity entity = defMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "流程定义不存在或无权访问");
    }
    if (!ACTIVE.equals(entity.getStatus())) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "仅 ACTIVE 状态的定义可停用（当前 " + entity.getStatus() + "）");
    }
    UpdateWrapper<WfDefEntity> archive =
        new UpdateWrapper<WfDefEntity>()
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

  /** The single ACTIVE definition for defKey (used by instance start). */
  public WfDefEntity requireActive(String defKey) {
    WfDefEntity active = defMapper.findActiveByKey(tenantId(), defKey.trim());
    if (active == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "流程定义未发布或已停用：" + defKey);
    }
    return active;
  }

  /** Re-fetch the definition snapshot stored on an instance (archived versions remain readable). */
  public WfDefEntity requireDef(long id) {
    WfDefEntity entity = defMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "流程定义不存在或无权访问");
    }
    return entity;
  }

  public WorkflowModel parseModel(WfDefEntity entity) {
    return WorkflowDefinitionSupport.parseAndValidate(jsonMapper, entity.getDefinitionJson());
  }

  public Object parseDefinitionObject(String definitionJson) {
    try {
      return jsonMapper.readValue(definitionJson, Object.class);
    } catch (Exception ex) {
      return definitionJson;
    }
  }

  private String serializeDefinition(Object definition) {
    try {
      return jsonMapper.writeValueAsString(definition);
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "definition 不是合法 JSON：" + ex.getMessage());
    }
  }

  private DefinitionView toView(WfDefEntity entity, boolean includeDefinition) {
    return new DefinitionView(
        entity.getId(),
        entity.getDefKey(),
        entity.getDefName(),
        entity.getDefVersion(),
        entity.getStatus(),
        includeDefinition ? parseDefinitionObject(entity.getDefinitionJson()) : null,
        entity.getRemark(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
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
