package com.enterprise.platform.iam.rbac.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.PermissionView;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.SaveRequest;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.entity.SysPermissionEntity;
import com.enterprise.platform.iam.rbac.mapper.RbacRelationMapper;
import com.enterprise.platform.iam.rbac.mapper.SysPermissionMapper;
import com.enterprise.platform.iam.service.PermissionService;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Permission point lookup and CRUD. The code string is immutable after creation
 * because @PreAuthorize expressions and sys_menu.permission_code reference it directly. Mutations
 * require the platform SUPER_ADMIN role in addition to the normal permission-code gate.
 */
@Service
public class PermissionAdminService {

  private static final long PLATFORM_TENANT_ID = 1L;

  private final SysPermissionMapper permissionMapper;
  private final RbacRelationMapper relationMapper;
  private final PermissionService permissionService;

  public PermissionAdminService(
      SysPermissionMapper permissionMapper,
      RbacRelationMapper relationMapper,
      PermissionService permissionService) {
    this.permissionMapper = permissionMapper;
    this.relationMapper = relationMapper;
    this.permissionService = permissionService;
  }

  public List<PermissionView> list(String module) {
    long tenantId = RbacSupport.tenantId();
    QueryWrapper<SysPermissionEntity> wrapper =
        new QueryWrapper<SysPermissionEntity>()
            .eq("tenant_id", tenantId)
            .orderByAsc("module", "resource", "action", "id");
    if (module != null && !module.isBlank()) {
      wrapper.eq("module", module.trim());
    }
    return permissionMapper.selectList(wrapper).stream().map(this::toView).toList();
  }

  public PermissionView get(long id) {
    long tenantId = RbacSupport.tenantId();
    return toView(requirePermission(tenantId, id));
  }

  @Transactional
  public PermissionView create(SaveRequest request) {
    requirePlatformAdmin();
    long tenantId = RbacSupport.tenantId();
    String code = request.permissionCode().trim();
    if (permissionMapper.countByCodeIncludingDeleted(tenantId, code) > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "权限码已存在（含已删除记录）");
    }
    String[] parts = splitCode(code);
    SysPermissionEntity permission = new SysPermissionEntity();
    permission.setTenantId(tenantId);
    permission.setPermissionCode(code);
    permission.setPermissionName(request.permissionName().trim());
    permission.setModule(parts[0]);
    permission.setResource(parts[1]);
    permission.setAction(parts[2]);
    permission.setDescription(trimToNull(request.description()));
    permission.setStatus(request.status() == null ? 1 : request.status());
    try {
      permissionMapper.insert(permission);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "权限码已存在");
    }
    return toView(permission);
  }

  @Transactional
  public PermissionView update(long id, UpdateRequest request) {
    requirePlatformAdmin();
    long tenantId = RbacSupport.tenantId();
    SysPermissionEntity permission = requirePermission(tenantId, id);
    if (request.permissionName() != null) {
      String name = request.permissionName().trim();
      if (name.isEmpty()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "permissionName 不能为空");
      }
      permission.setPermissionName(name);
    }
    if (request.description() != null) {
      permission.setDescription(trimToNull(request.description()));
    }
    if (request.status() != null) {
      permission.setStatus(request.status());
    }
    List<Long> affectedUsers = relationMapper.selectUserIdsByPermission(tenantId, id);
    permissionMapper.updateById(permission);
    // The code list / status / code grant of every affected user may have changed.
    permissionService.evictUserPermissionsAfterCommit(tenantId, affectedUsers);
    return toView(permission);
  }

  @Transactional
  public void delete(long id) {
    requirePlatformAdmin();
    long tenantId = RbacSupport.tenantId();
    SysPermissionEntity permission = requirePermission(tenantId, id);
    if (permissionMapper.countMenuReferences(tenantId, permission.getPermissionCode()) > 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "权限点已被菜单引用，不能删除");
    }
    List<Long> affectedUsers = relationMapper.selectUserIdsByPermission(tenantId, id);
    // Relation tables are hard-deleted (their unique keys do not include the logical flag).
    relationMapper.deleteRolePermissionsByPermission(tenantId, id);
    permissionMapper.deleteById(id);
    permissionService.evictUserPermissionsAfterCommit(tenantId, affectedUsers);
  }

  private SysPermissionEntity requirePermission(long tenantId, long id) {
    SysPermissionEntity permission =
        permissionMapper.selectOne(
            new QueryWrapper<SysPermissionEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (permission == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "权限点不存在或无权访问");
    }
    return permission;
  }

  private void requirePlatformAdmin() {
    long tenantId = RbacSupport.tenantId();
    long userId = RbacSupport.userId();
    boolean superAdmin = permissionService.roles(tenantId, userId).contains("SUPER_ADMIN");
    if (tenantId != PLATFORM_TENANT_ID || !superAdmin) {
      throw new AccessDeniedException("仅平台管理员可操作");
    }
  }

  private static String[] splitCode(String code) {
    String[] parts = code.split(":", -1);
    if (parts.length != 3 || parts[0].isBlank() || parts[1].isBlank() || parts[2].isBlank()) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "permissionCode 格式应为 module:resource:action");
    }
    return parts;
  }

  private PermissionView toView(SysPermissionEntity permission) {
    return new PermissionView(
        permission.getId(),
        permission.getPermissionCode(),
        permission.getPermissionName(),
        permission.getModule(),
        permission.getResource(),
        permission.getAction(),
        permission.getDescription(),
        permission.getStatus());
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
