package com.enterprise.platform.iam.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.admin.dto.DictDtos.DataSaveRequest;
import com.enterprise.platform.iam.admin.dto.DictDtos.DictDataView;
import com.enterprise.platform.iam.admin.dto.DictDtos.DictTypeView;
import com.enterprise.platform.iam.admin.dto.DictDtos.TypeSaveRequest;
import com.enterprise.platform.iam.admin.entity.SysDictDataEntity;
import com.enterprise.platform.iam.admin.entity.SysDictTypeEntity;
import com.enterprise.platform.iam.admin.mapper.SysDictDataMapper;
import com.enterprise.platform.iam.admin.mapper.SysDictTypeMapper;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dictionary type/data CRUD, dictionary options and their tenant-bound queries. */
@Service
public class DictAdminService {

  private static final Map<String, String> TYPE_SORTS =
      Map.of(
          "dictType", "dict_type",
          "dictName", "dict_name",
          "status", "status",
          "createdAt", "created_at",
          "updatedAt", "updated_at");
  private static final Map<String, String> DATA_SORTS =
      Map.of(
          "sortNo", "sort_no",
          "dictLabel", "dict_label",
          "dictValue", "dict_value",
          "status", "status",
          "createdAt", "created_at",
          "updatedAt", "updated_at");

  private final SysDictTypeMapper typeMapper;
  private final SysDictDataMapper dataMapper;
  private final DictOptionCache optionCache;

  public DictAdminService(
      SysDictTypeMapper typeMapper, SysDictDataMapper dataMapper, DictOptionCache optionCache) {
    this.typeMapper = typeMapper;
    this.dataMapper = dataMapper;
    this.optionCache = optionCache;
  }

  // ---------------------------------------------------------------- dictionary types

  public PageResult<DictTypeView> listTypes(
      long page, long size, String keyword, Integer status, String sortBy, String sortOrder) {
    long tenantId = AdminQuerySupport.tenantId();
    QueryWrapper<SysDictTypeEntity> wrapper =
        new QueryWrapper<SysDictTypeEntity>().eq("tenant_id", tenantId);
    String kw = AdminQuerySupport.trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("dict_name", kw).or().like("dict_type", kw));
    }
    if (status != null) {
      wrapper.eq("status", status);
    }
    AdminQuerySupport.applyOrder(wrapper, sortBy, sortOrder, TYPE_SORTS, "id", true);
    Page<SysDictTypeEntity> query =
        new Page<>(AdminQuerySupport.pageValue(page), AdminQuerySupport.sizeValue(size));
    Page<SysDictTypeEntity> result = typeMapper.selectPage(query, wrapper);
    List<DictTypeView> views = result.getRecords().stream().map(this::toTypeView).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public DictTypeView getType(long id) {
    return toTypeView(requireType(AdminQuerySupport.tenantId(), id));
  }

  @Transactional
  public DictTypeView createType(TypeSaveRequest request) {
    long tenantId = AdminQuerySupport.tenantId();
    String dictType = request.dictType().trim();
    if (typeExists(tenantId, dictType, null)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "字典类型编码已存在");
    }
    SysDictTypeEntity entity = new SysDictTypeEntity();
    entity.setDictName(request.dictName().trim());
    entity.setDictType(dictType);
    entity.setStatus(request.status() == null ? 1 : request.status());
    entity.setRemark(request.remark());
    try {
      typeMapper.insert(entity);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "字典类型编码已存在");
    }
    return toTypeView(entity);
  }

  @Transactional
  public DictTypeView updateType(long id, TypeSaveRequest request) {
    long tenantId = AdminQuerySupport.tenantId();
    SysDictTypeEntity current = requireType(tenantId, id);
    String dictType = request.dictType().trim();
    if (!dictType.equals(current.getDictType())) {
      Long dataCount =
          dataMapper.selectCount(
              new QueryWrapper<SysDictDataEntity>()
                  .eq("tenant_id", tenantId)
                  .eq("dict_type", current.getDictType()));
      if (dataCount != null && dataCount > 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "该字典类型下存在字典数据，不能修改字典类型编码");
      }
      if (typeExists(tenantId, dictType, id)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "字典类型编码已存在");
      }
    }
    current.setDictName(request.dictName().trim());
    current.setDictType(dictType);
    if (request.status() != null) {
      current.setStatus(request.status());
    }
    current.setRemark(request.remark());
    try {
      typeMapper.updateById(current);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "字典类型编码已存在");
    }
    return toTypeView(current);
  }

  @Transactional
  public void deleteType(long id) {
    long tenantId = AdminQuerySupport.tenantId();
    SysDictTypeEntity current = requireType(tenantId, id);
    Long dataCount =
        dataMapper.selectCount(
            new QueryWrapper<SysDictDataEntity>()
                .eq("tenant_id", tenantId)
                .eq("dict_type", current.getDictType()));
    if (dataCount != null && dataCount > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该字典类型下存在字典数据，不能删除");
    }
    typeMapper.deleteById(current.getId());
    optionCache.evictAll(tenantId);
  }

  // ---------------------------------------------------------------- dictionary data

  public PageResult<DictDataView> listData(
      long page,
      long size,
      String dictType,
      String keyword,
      Integer status,
      String sortBy,
      String sortOrder) {
    long tenantId = AdminQuerySupport.tenantId();
    QueryWrapper<SysDictDataEntity> wrapper =
        new QueryWrapper<SysDictDataEntity>().eq("tenant_id", tenantId);
    String type = AdminQuerySupport.trimToNull(dictType);
    if (type != null) {
      wrapper.eq("dict_type", type);
    }
    String kw = AdminQuerySupport.trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("dict_label", kw).or().like("dict_value", kw));
    }
    if (status != null) {
      wrapper.eq("status", status);
    }
    AdminQuerySupport.applyOrder(wrapper, sortBy, sortOrder, DATA_SORTS, "sort_no", true);
    wrapper.orderByAsc("id");
    Page<SysDictDataEntity> query =
        new Page<>(AdminQuerySupport.pageValue(page), AdminQuerySupport.sizeValue(size));
    Page<SysDictDataEntity> result = dataMapper.selectPage(query, wrapper);
    List<DictDataView> views = result.getRecords().stream().map(this::toDataView).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public DictDataView getData(long id) {
    return toDataView(requireData(AdminQuerySupport.tenantId(), id));
  }

  /** Enabled dictionary data for a type, ordered by sortNo — used by DictSelect. */
  public List<DictDataView> options(String dictType) {
    long tenantId = AdminQuerySupport.tenantId();
    String type = AdminQuerySupport.trimToNull(dictType);
    if (type == null) {
      return List.of();
    }
    return optionCache.get(
        tenantId,
        type,
        () ->
            dataMapper
                .selectList(
                    new QueryWrapper<SysDictDataEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("dict_type", type)
                        .eq("status", 1)
                        .orderByAsc("sort_no", "id"))
                .stream()
                .map(this::toDataView)
                .toList());
  }

  @Transactional
  public DictDataView createData(DataSaveRequest request) {
    long tenantId = AdminQuerySupport.tenantId();
    String dictType = request.dictType().trim();
    requireTypeByCode(tenantId, dictType);
    String dictValue = request.dictValue().trim();
    if (dataValueExists(tenantId, dictType, dictValue, null)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该字典类型下字典值已存在");
    }
    SysDictDataEntity entity = new SysDictDataEntity();
    entity.setDictType(dictType);
    entity.setDictLabel(request.dictLabel().trim());
    entity.setDictValue(dictValue);
    entity.setCssClass(AdminQuerySupport.trimToNull(request.cssClass()));
    entity.setListClass(AdminQuerySupport.trimToNull(request.listClass()));
    entity.setIsDefault(request.isDefault() == null ? 0 : request.isDefault());
    entity.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
    entity.setStatus(request.status() == null ? 1 : request.status());
    entity.setRemark(request.remark());
    try {
      dataMapper.insert(entity);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该字典类型下字典值已存在");
    }
    optionCache.evict(tenantId, dictType);
    return toDataView(entity);
  }

  @Transactional
  public DictDataView updateData(long id, DataSaveRequest request) {
    long tenantId = AdminQuerySupport.tenantId();
    SysDictDataEntity current = requireData(tenantId, id);
    String previousType = current.getDictType();
    String dictType = request.dictType().trim();
    requireTypeByCode(tenantId, dictType);
    String dictValue = request.dictValue().trim();
    if (dataValueExists(tenantId, dictType, dictValue, id)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该字典类型下字典值已存在");
    }
    current.setDictType(dictType);
    current.setDictLabel(request.dictLabel().trim());
    current.setDictValue(dictValue);
    current.setCssClass(AdminQuerySupport.trimToNull(request.cssClass()));
    current.setListClass(AdminQuerySupport.trimToNull(request.listClass()));
    if (request.isDefault() != null) {
      current.setIsDefault(request.isDefault());
    }
    if (request.sortNo() != null) {
      current.setSortNo(request.sortNo());
    }
    if (request.status() != null) {
      current.setStatus(request.status());
    }
    current.setRemark(request.remark());
    try {
      dataMapper.updateById(current);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该字典类型下字典值已存在");
    }
    optionCache.evict(tenantId, previousType);
    optionCache.evict(tenantId, dictType);
    return toDataView(current);
  }

  @Transactional
  public void deleteData(long id) {
    long tenantId = AdminQuerySupport.tenantId();
    SysDictDataEntity current = requireData(tenantId, id);
    dataMapper.deleteById(current.getId());
    optionCache.evict(tenantId, current.getDictType());
  }

  // ---------------------------------------------------------------- helpers

  private boolean typeExists(long tenantId, String dictType, Long excludeId) {
    QueryWrapper<SysDictTypeEntity> wrapper =
        new QueryWrapper<SysDictTypeEntity>().eq("tenant_id", tenantId).eq("dict_type", dictType);
    if (excludeId != null) {
      wrapper.ne("id", excludeId);
    }
    Long count = typeMapper.selectCount(wrapper);
    return count != null && count > 0;
  }

  private boolean dataValueExists(
      long tenantId, String dictType, String dictValue, Long excludeId) {
    QueryWrapper<SysDictDataEntity> wrapper =
        new QueryWrapper<SysDictDataEntity>()
            .eq("tenant_id", tenantId)
            .eq("dict_type", dictType)
            .eq("dict_value", dictValue);
    if (excludeId != null) {
      wrapper.ne("id", excludeId);
    }
    Long count = dataMapper.selectCount(wrapper);
    return count != null && count > 0;
  }

  private SysDictTypeEntity requireType(long tenantId, long id) {
    SysDictTypeEntity entity =
        typeMapper.selectOne(
            new QueryWrapper<SysDictTypeEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "字典类型不存在或无权访问");
    }
    return entity;
  }

  private SysDictTypeEntity requireTypeByCode(long tenantId, String dictType) {
    SysDictTypeEntity entity =
        typeMapper.selectOne(
            new QueryWrapper<SysDictTypeEntity>()
                .eq("tenant_id", tenantId)
                .eq("dict_type", dictType));
    if (entity == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "字典类型不存在或不属于当前租户");
    }
    return entity;
  }

  private SysDictDataEntity requireData(long tenantId, long id) {
    SysDictDataEntity entity =
        dataMapper.selectOne(
            new QueryWrapper<SysDictDataEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "字典数据不存在或无权访问");
    }
    return entity;
  }

  private DictTypeView toTypeView(SysDictTypeEntity entity) {
    return new DictTypeView(
        entity.getId(),
        entity.getDictName(),
        entity.getDictType(),
        entity.getStatus(),
        entity.getRemark(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }

  private DictDataView toDataView(SysDictDataEntity entity) {
    return new DictDataView(
        entity.getId(),
        entity.getDictType(),
        entity.getDictLabel(),
        entity.getDictValue(),
        entity.getCssClass(),
        entity.getListClass(),
        entity.getIsDefault(),
        entity.getSortNo(),
        entity.getStatus(),
        entity.getRemark(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }
}
