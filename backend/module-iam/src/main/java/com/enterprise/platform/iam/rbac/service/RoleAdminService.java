package com.enterprise.platform.iam.rbac.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.datascope.DataScopeType;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.AssignRequest;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.CreateRequest;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.RoleDetail;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.RoleView;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.entity.SysDeptEntity;
import com.enterprise.platform.iam.rbac.entity.SysMenuEntity;
import com.enterprise.platform.iam.rbac.entity.SysPermissionEntity;
import com.enterprise.platform.iam.rbac.entity.SysRoleDeptEntity;
import com.enterprise.platform.iam.rbac.entity.SysRoleEntity;
import com.enterprise.platform.iam.rbac.entity.SysRoleMenuEntity;
import com.enterprise.platform.iam.rbac.entity.SysRolePermissionEntity;
import com.enterprise.platform.iam.rbac.mapper.RbacRelationMapper;
import com.enterprise.platform.iam.rbac.mapper.SysDeptMapper;
import com.enterprise.platform.iam.rbac.mapper.SysMenuMapper;
import com.enterprise.platform.iam.rbac.mapper.SysPermissionMapper;
import com.enterprise.platform.iam.rbac.mapper.SysRoleDeptMapper;
import com.enterprise.platform.iam.rbac.mapper.SysRoleMapper;
import com.enterprise.platform.iam.rbac.mapper.SysRoleMenuMapper;
import com.enterprise.platform.iam.rbac.mapper.SysRolePermissionMapper;
import com.enterprise.platform.iam.rbac.mapper.SysUserRoleMapper;
import com.enterprise.platform.iam.service.PermissionService;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Role CRUD and role-to-menu/permission/custom-department assignment. */
@Service
public class RoleAdminService {

  private final SysRoleMapper roleMapper;
  private final SysRoleMenuMapper roleMenuMapper;
  private final SysRolePermissionMapper rolePermissionMapper;
  private final SysRoleDeptMapper roleDeptMapper;
  private final SysUserRoleMapper userRoleMapper;
  private final SysMenuMapper menuMapper;
  private final SysPermissionMapper permissionMapper;
  private final SysDeptMapper deptMapper;
  private final RbacRelationMapper relationMapper;
  private final PermissionService permissionService;

  public RoleAdminService(
      SysRoleMapper roleMapper,
      SysRoleMenuMapper roleMenuMapper,
      SysRolePermissionMapper rolePermissionMapper,
      SysRoleDeptMapper roleDeptMapper,
      SysUserRoleMapper userRoleMapper,
      SysMenuMapper menuMapper,
      SysPermissionMapper permissionMapper,
      SysDeptMapper deptMapper,
      RbacRelationMapper relationMapper,
      PermissionService permissionService) {
    this.roleMapper = roleMapper;
    this.roleMenuMapper = roleMenuMapper;
    this.rolePermissionMapper = rolePermissionMapper;
    this.roleDeptMapper = roleDeptMapper;
    this.userRoleMapper = userRoleMapper;
    this.menuMapper = menuMapper;
    this.permissionMapper = permissionMapper;
    this.deptMapper = deptMapper;
    this.relationMapper = relationMapper;
    this.permissionService = permissionService;
  }

  public List<RoleView> list() {
    long tenantId = RbacSupport.tenantId();
    return roleMapper
        .selectList(
            new QueryWrapper<SysRoleEntity>().eq("tenant_id", tenantId).orderByAsc("sort_no", "id"))
        .stream()
        .map(this::toView)
        .toList();
  }

  public RoleDetail detail(long id) {
    long tenantId = RbacSupport.tenantId();
    SysRoleEntity role = requireRole(tenantId, id);
    return new RoleDetail(
        toView(role), menuIds(tenantId, id), permissionIds(tenantId, id), deptIds(tenantId, id));
  }

  @Transactional
  public RoleView create(CreateRequest request) {
    long tenantId = RbacSupport.tenantId();
    String roleCode = request.roleCode().trim();
    if (codeExists(tenantId, roleCode, null)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "角色编码已存在");
    }
    String dataScope =
        request.dataScope() == null || request.dataScope().isBlank()
            ? DataScopeType.SELF.code()
            : normalizeDataScope(request.dataScope());

    SysRoleEntity role = new SysRoleEntity();
    role.setRoleCode(roleCode);
    role.setRoleName(request.roleName().trim());
    role.setDataScope(dataScope);
    role.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
    role.setStatus(request.status() == null ? 1 : request.status());
    role.setRemark(request.remark());
    roleMapper.insert(role);
    return toView(role);
  }

  @Transactional
  public RoleView update(long id, UpdateRequest request) {
    long tenantId = RbacSupport.tenantId();
    SysRoleEntity role = requireRole(tenantId, id);
    if (request.roleCode() != null) {
      String roleCode = request.roleCode().trim();
      if (roleCode.isEmpty()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "roleCode 不能为空");
      }
      if (codeExists(tenantId, roleCode, id)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "角色编码已存在");
      }
      role.setRoleCode(roleCode);
    }
    if (request.roleName() != null) {
      String roleName = request.roleName().trim();
      if (roleName.isEmpty()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "roleName 不能为空");
      }
      role.setRoleName(roleName);
    }
    if (request.dataScope() != null) {
      if (request.dataScope().isBlank()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "无效的数据范围编码");
      }
      role.setDataScope(normalizeDataScope(request.dataScope()));
    }
    if (request.sortNo() != null) {
      role.setSortNo(request.sortNo());
    }
    if (request.status() != null) {
      role.setStatus(request.status());
    }
    if (request.remark() != null) {
      role.setRemark(request.remark());
    }
    roleMapper.updateById(role);
    permissionService.evictUserPermissionsAfterCommit(
        tenantId, relationMapper.selectUserIdsByRole(tenantId, id));
    return toView(role);
  }

  @Transactional
  public void delete(long id) {
    long tenantId = RbacSupport.tenantId();
    SysRoleEntity role = requireRole(tenantId, id);
    if ("SUPER_ADMIN".equals(role.getRoleCode())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "内置超级管理员角色不能删除");
    }
    List<Long> affectedUsers = relationMapper.selectUserIdsByRole(tenantId, id);
    relationMapper.deleteRoleMenusByRole(tenantId, id);
    relationMapper.deleteRolePermissionsByRole(tenantId, id);
    relationMapper.deleteRoleDeptsByRole(tenantId, id);
    relationMapper.deleteUserRolesByRole(tenantId, id);
    roleMapper.deleteById(role.getId());
    permissionService.evictUserPermissionsAfterCommit(tenantId, affectedUsers);
  }

  /** Replaces only the non-null association lists; each affected user is evicted after commit. */
  @Transactional
  public RoleDetail assign(long id, AssignRequest request) {
    long tenantId = RbacSupport.tenantId();
    requireRole(tenantId, id);
    List<Long> affectedUsers = relationMapper.selectUserIdsByRole(tenantId, id);
    boolean changed = false;

    if (request.menuIds() != null) {
      List<Long> menuIds = RbacSupport.distinctIds(request.menuIds());
      ensureMenusExist(tenantId, menuIds);
      relationMapper.deleteRoleMenusByRole(tenantId, id);
      for (Long menuId : menuIds) {
        SysRoleMenuEntity relation = new SysRoleMenuEntity();
        relation.setRoleId(id);
        relation.setMenuId(menuId);
        roleMenuMapper.insert(relation);
      }
      changed = true;
    }
    if (request.permissionIds() != null) {
      List<Long> permissionIds = RbacSupport.distinctIds(request.permissionIds());
      ensurePermissionsExist(tenantId, permissionIds);
      relationMapper.deleteRolePermissionsByRole(tenantId, id);
      for (Long permissionId : permissionIds) {
        SysRolePermissionEntity relation = new SysRolePermissionEntity();
        relation.setRoleId(id);
        relation.setPermissionId(permissionId);
        rolePermissionMapper.insert(relation);
      }
      changed = true;
    }
    if (request.deptIds() != null) {
      List<Long> deptIds = RbacSupport.distinctIds(request.deptIds());
      ensureDeptsExist(tenantId, deptIds);
      relationMapper.deleteRoleDeptsByRole(tenantId, id);
      for (Long deptId : deptIds) {
        SysRoleDeptEntity relation = new SysRoleDeptEntity();
        relation.setRoleId(id);
        relation.setDeptId(deptId);
        roleDeptMapper.insert(relation);
      }
      changed = true;
    }
    if (changed) {
      permissionService.evictUserPermissionsAfterCommit(tenantId, affectedUsers);
    }
    return detail(id);
  }

  private SysRoleEntity requireRole(long tenantId, long id) {
    SysRoleEntity role =
        roleMapper.selectOne(
            new QueryWrapper<SysRoleEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (role == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "角色不存在或无权访问");
    }
    return role;
  }

  private boolean codeExists(long tenantId, String roleCode, Long excludeId) {
    QueryWrapper<SysRoleEntity> wrapper =
        new QueryWrapper<SysRoleEntity>().eq("tenant_id", tenantId).eq("role_code", roleCode);
    if (excludeId != null) {
      wrapper.ne("id", excludeId);
    }
    Long count = roleMapper.selectCount(wrapper);
    return count != null && count > 0;
  }

  private String normalizeDataScope(String raw) {
    return DataScopeType.fromCode(raw)
        .map(DataScopeType::code)
        .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_ERROR, "无效的数据范围编码"));
  }

  private List<Long> menuIds(long tenantId, long roleId) {
    return roleMenuMapper
        .selectList(
            new QueryWrapper<SysRoleMenuEntity>()
                .eq("tenant_id", tenantId)
                .eq("role_id", roleId)
                .orderByAsc("menu_id"))
        .stream()
        .map(SysRoleMenuEntity::getMenuId)
        .toList();
  }

  private List<Long> permissionIds(long tenantId, long roleId) {
    return rolePermissionMapper
        .selectList(
            new QueryWrapper<SysRolePermissionEntity>()
                .eq("tenant_id", tenantId)
                .eq("role_id", roleId)
                .orderByAsc("permission_id"))
        .stream()
        .map(SysRolePermissionEntity::getPermissionId)
        .toList();
  }

  private List<Long> deptIds(long tenantId, long roleId) {
    return roleDeptMapper
        .selectList(
            new QueryWrapper<SysRoleDeptEntity>()
                .eq("tenant_id", tenantId)
                .eq("role_id", roleId)
                .orderByAsc("dept_id"))
        .stream()
        .map(SysRoleDeptEntity::getDeptId)
        .toList();
  }

  private void ensureMenusExist(long tenantId, List<Long> ids) {
    if (ids.isEmpty()) {
      return;
    }
    Long count =
        menuMapper.selectCount(
            new QueryWrapper<SysMenuEntity>().eq("tenant_id", tenantId).in("id", ids));
    if (count == null || count != ids.size()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "菜单不存在或不属于当前租户");
    }
  }

  private void ensurePermissionsExist(long tenantId, List<Long> ids) {
    if (ids.isEmpty()) {
      return;
    }
    Long count =
        permissionMapper.selectCount(
            new QueryWrapper<SysPermissionEntity>().eq("tenant_id", tenantId).in("id", ids));
    if (count == null || count != ids.size()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "权限点不存在或不属于当前租户");
    }
  }

  private void ensureDeptsExist(long tenantId, List<Long> ids) {
    if (ids.isEmpty()) {
      return;
    }
    Long count =
        deptMapper.selectCount(
            new QueryWrapper<SysDeptEntity>().eq("tenant_id", tenantId).in("id", ids));
    if (count == null || count != ids.size()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "部门不存在或不属于当前租户");
    }
  }

  private RoleView toView(SysRoleEntity role) {
    return new RoleView(
        role.getId(),
        role.getRoleCode(),
        role.getRoleName(),
        role.getDataScope(),
        DataScopeType.fromCode(role.getDataScope()).map(DataScopeType::label).orElse(null),
        role.getSortNo(),
        role.getStatus(),
        role.getRemark());
  }
}
