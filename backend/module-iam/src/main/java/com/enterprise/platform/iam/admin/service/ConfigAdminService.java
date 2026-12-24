package com.enterprise.platform.iam.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.admin.dto.ConfigDtos.ConfigView;
import com.enterprise.platform.iam.admin.dto.ConfigDtos.SaveRequest;
import com.enterprise.platform.iam.admin.entity.SysConfigEntity;
import com.enterprise.platform.iam.admin.mapper.SysConfigMapper;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** sys_config CRUD with tenant-bound queries, keyword/flag filters and whitelisted sorting. */
@Service
public class ConfigAdminService {

  private static final Map<String, String> SORTS =
      Map.of(
          "configKey", "config_key",
          "configName", "config_name",
          "isSystem", "is_system",
          "createdAt", "created_at",
          "updatedAt", "updated_at");

  private final SysConfigMapper configMapper;

  public ConfigAdminService(SysConfigMapper configMapper) {
    this.configMapper = configMapper;
  }

  public PageResult<ConfigView> list(
      long page, long size, String keyword, Integer isSystem, String sortBy, String sortOrder) {
    long tenantId = AdminQuerySupport.tenantId();
    QueryWrapper<SysConfigEntity> wrapper =
        new QueryWrapper<SysConfigEntity>().eq("tenant_id", tenantId);
    String kw = AdminQuerySupport.trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("config_key", kw).or().like("config_name", kw));
    }
    if (isSystem != null) {
      wrapper.eq("is_system", isSystem);
    }
    AdminQuerySupport.applyOrder(wrapper, sortBy, sortOrder, SORTS, "created_at", false);
    wrapper.orderByDesc("id");
    Page<SysConfigEntity> query =
        new Page<>(AdminQuerySupport.pageValue(page), AdminQuerySupport.sizeValue(size));
    Page<SysConfigEntity> result = configMapper.selectPage(query, wrapper);
    List<ConfigView> views = result.getRecords().stream().map(this::toView).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public ConfigView get(long id) {
    return toView(requireConfig(AdminQuerySupport.tenantId(), id));
  }

  @Transactional
  public ConfigView create(SaveRequest request) {
    long tenantId = AdminQuerySupport.tenantId();
    String configKey = request.configKey().trim();
    if (keyExists(tenantId, configKey, null)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "参数键已存在");
    }
    SysConfigEntity entity = new SysConfigEntity();
    entity.setConfigKey(configKey);
    entity.setConfigName(request.configName().trim());
    entity.setConfigValue(request.configValue() == null ? "" : request.configValue());
    entity.setIsSystem(request.isSystem() == null ? 0 : request.isSystem());
    entity.setRemark(request.remark());
    try {
      configMapper.insert(entity);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "参数键已存在");
    }
    return toView(entity);
  }

  @Transactional
  public ConfigView update(long id, SaveRequest request) {
    long tenantId = AdminQuerySupport.tenantId();
    SysConfigEntity current = requireConfig(tenantId, id);
    String configKey = request.configKey().trim();
    if (!configKey.equals(current.getConfigKey()) && keyExists(tenantId, configKey, id)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "参数键已存在");
    }
    current.setConfigKey(configKey);
    current.setConfigName(request.configName().trim());
    if (request.configValue() != null) {
      current.setConfigValue(request.configValue());
    }
    if (request.isSystem() != null) {
      current.setIsSystem(request.isSystem());
    }
    current.setRemark(request.remark());
    try {
      configMapper.updateById(current);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "参数键已存在");
    }
    return toView(current);
  }

  @Transactional
  public void delete(long id) {
    SysConfigEntity current = requireConfig(AdminQuerySupport.tenantId(), id);
    configMapper.deleteById(current.getId());
  }

  private boolean keyExists(long tenantId, String configKey, Long excludeId) {
    QueryWrapper<SysConfigEntity> wrapper =
        new QueryWrapper<SysConfigEntity>().eq("tenant_id", tenantId).eq("config_key", configKey);
    if (excludeId != null) {
      wrapper.ne("id", excludeId);
    }
    Long count = configMapper.selectCount(wrapper);
    return count != null && count > 0;
  }

  private SysConfigEntity requireConfig(long tenantId, long id) {
    SysConfigEntity entity =
        configMapper.selectOne(
            new QueryWrapper<SysConfigEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "参数配置不存在或无权访问");
    }
    return entity;
  }

  private ConfigView toView(SysConfigEntity entity) {
    return new ConfigView(
        entity.getId(),
        entity.getConfigKey(),
        entity.getConfigValue(),
        entity.getConfigName(),
        entity.getIsSystem(),
        entity.getRemark(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }
}
