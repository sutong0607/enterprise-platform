package com.enterprise.platform.iam.rbac.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.rbac.dto.DeptDtos.DeptNode;
import com.enterprise.platform.iam.rbac.dto.DeptDtos.SaveRequest;
import com.enterprise.platform.iam.rbac.dto.DeptDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.entity.SysDeptEntity;
import com.enterprise.platform.iam.rbac.entity.SysUserEntity;
import com.enterprise.platform.iam.rbac.mapper.SysDeptMapper;
import com.enterprise.platform.iam.rbac.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Department tree CRUD. Materialized paths are updated for the whole subtree on a move. */
@Service
public class DeptAdminService {

  private final SysDeptMapper deptMapper;
  private final SysUserMapper userMapper;

  public DeptAdminService(SysDeptMapper deptMapper, SysUserMapper userMapper) {
    this.deptMapper = deptMapper;
    this.userMapper = userMapper;
  }

  public List<DeptNode> tree() {
    long tenantId = RbacSupport.tenantId();
    List<SysDeptEntity> rows =
        deptMapper.selectList(
            new QueryWrapper<SysDeptEntity>()
                .eq("tenant_id", tenantId)
                .orderByAsc("sort_no", "id"));
    Map<Long, DeptBuilder> byId = new LinkedHashMap<>();
    for (SysDeptEntity row : rows) {
      if (row.getId() != null) {
        byId.putIfAbsent(row.getId(), new DeptBuilder(row));
      }
    }
    List<DeptBuilder> roots = new ArrayList<>();
    for (DeptBuilder builder : byId.values()) {
      Long parentId = builder.entity.getParentId();
      DeptBuilder parent = parentId == null ? null : byId.get(parentId);
      if (parent == null || parent == builder) {
        roots.add(builder);
      } else {
        parent.children.add(builder);
      }
    }
    return roots.stream().map(DeptBuilder::toNode).toList();
  }

  @Transactional
  public DeptNode create(SaveRequest request) {
    long tenantId = RbacSupport.tenantId();
    long parentId = request.parentId() == null || request.parentId() <= 0 ? 0L : request.parentId();
    SysDeptEntity parent = parentId == 0 ? null : requireDept(tenantId, parentId);
    long id = IdWorker.getId();
    String path = (parent == null ? "/" : pathOf(parent)) + id + "/";

    SysDeptEntity entity = new SysDeptEntity();
    entity.setId(id);
    entity.setParentId(parentId);
    entity.setDeptName(request.deptName().trim());
    entity.setSortNo(defaultValue(request.sortNo(), 0));
    entity.setLeaderId(defaultValue(request.leaderId(), 0L));
    entity.setPhone(request.phone());
    entity.setEmail(request.email());
    entity.setStatus(defaultValue(request.status(), 1));
    entity.setPath(path);
    deptMapper.insert(entity);
    return toNode(entity);
  }

  @Transactional
  public DeptNode update(long id, UpdateRequest request) {
    long tenantId = RbacSupport.tenantId();
    SysDeptEntity current = requireDept(tenantId, id);
    long parentId =
        request.parentId() == null ? defaultValue(current.getParentId(), 0L) : request.parentId();
    if (parentId < 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "parentId 不能为负数");
    }
    String oldPath = current.getPath();
    String newPath;
    if (parentId == 0) {
      newPath = "/" + id + "/";
    } else {
      SysDeptEntity parent = requireDept(tenantId, parentId);
      if (parentId == id
          || (parent.getPath() != null
              && current.getPath() != null
              && parent.getPath().startsWith(current.getPath()))) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不能将部门移动到自身或其下级");
      }
      newPath = pathOf(parent) + id + "/";
    }
    boolean pathChanged = !Objects.equals(oldPath, newPath);
    List<SysDeptEntity> descendants = List.of();
    if (pathChanged && oldPath != null && !oldPath.isBlank()) {
      descendants =
          deptMapper.selectList(
              new QueryWrapper<SysDeptEntity>()
                  .eq("tenant_id", tenantId)
                  .likeRight("path", oldPath)
                  .ne("id", id));
    }

    current.setParentId(parentId);
    if (request.deptName() != null) {
      String deptName = request.deptName().trim();
      if (deptName.isEmpty()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "deptName 不能为空");
      }
      current.setDeptName(deptName);
    }
    if (request.sortNo() != null) {
      current.setSortNo(request.sortNo());
    }
    if (request.leaderId() != null) {
      current.setLeaderId(request.leaderId());
    }
    if (request.phone() != null) {
      current.setPhone(request.phone());
    }
    if (request.email() != null) {
      current.setEmail(request.email());
    }
    if (request.status() != null) {
      current.setStatus(request.status());
    }
    current.setPath(newPath);
    deptMapper.updateById(current);

    if (pathChanged) {
      for (SysDeptEntity desc : descendants) {
        if (desc.getPath() == null || !desc.getPath().startsWith(oldPath)) {
          continue;
        }
        desc.setPath(newPath + desc.getPath().substring(oldPath.length()));
        deptMapper.updateById(desc);
      }
    }
    return toNode(current);
  }

  @Transactional
  public void delete(long id) {
    long tenantId = RbacSupport.tenantId();
    SysDeptEntity current = requireDept(tenantId, id);
    Long children =
        deptMapper.selectCount(
            new QueryWrapper<SysDeptEntity>().eq("tenant_id", tenantId).eq("parent_id", id));
    if (children != null && children > 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "存在子部门，不能删除");
    }
    Long users =
        userMapper.selectCount(
            new QueryWrapper<SysUserEntity>().eq("tenant_id", tenantId).eq("dept_id", id));
    if (users != null && users > 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "部门下存在用户，不能删除");
    }
    deptMapper.deleteById(current);
  }

  private SysDeptEntity requireDept(long tenantId, long id) {
    SysDeptEntity dept =
        deptMapper.selectOne(
            new QueryWrapper<SysDeptEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (dept == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "部门不存在或无权访问");
    }
    return dept;
  }

  private String pathOf(SysDeptEntity dept) {
    if (dept.getPath() == null || dept.getPath().isBlank()) {
      return "/" + dept.getId() + "/";
    }
    return dept.getPath();
  }

  private <T extends Number> T defaultValue(T value, T fallback) {
    return value == null ? fallback : value;
  }

  private DeptNode toNode(SysDeptEntity entity) {
    return new DeptNode(
        entity.getId(),
        entity.getParentId(),
        entity.getDeptName(),
        entity.getSortNo(),
        entity.getLeaderId(),
        entity.getPhone(),
        entity.getEmail(),
        entity.getStatus(),
        entity.getPath(),
        List.of());
  }

  private static final class DeptBuilder {

    private final SysDeptEntity entity;
    private final List<DeptBuilder> children = new ArrayList<>();

    private DeptBuilder(SysDeptEntity entity) {
      this.entity = entity;
    }

    private DeptNode toNode() {
      return new DeptNode(
          entity.getId(),
          entity.getParentId(),
          entity.getDeptName(),
          entity.getSortNo(),
          entity.getLeaderId(),
          entity.getPhone(),
          entity.getEmail(),
          entity.getStatus(),
          entity.getPath(),
          children.stream().map(DeptBuilder::toNode).toList());
    }
  }
}
