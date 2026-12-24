package com.enterprise.platform.iam.rbac.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.entity.SysDeptEntity;
import com.enterprise.platform.iam.rbac.entity.SysRoleEntity;
import com.enterprise.platform.iam.rbac.entity.SysUserEntity;
import com.enterprise.platform.iam.rbac.entity.SysUserRoleEntity;
import com.enterprise.platform.iam.rbac.mapper.RbacRelationMapper;
import com.enterprise.platform.iam.rbac.mapper.SysDeptMapper;
import com.enterprise.platform.iam.rbac.mapper.SysRoleMapper;
import com.enterprise.platform.iam.rbac.mapper.SysUserMapper;
import com.enterprise.platform.iam.rbac.mapper.SysUserRoleMapper;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Cross-module user directory service. Message/workflow modules call these methods instead of
 * querying IAM tables directly. All methods are scoped to the current TenantContext/tenant.
 */
@Service
public class UserDirectoryService {

  private final SysUserMapper userMapper;
  private final SysRoleMapper roleMapper;
  private final SysDeptMapper deptMapper;
  private final RbacRelationMapper relationMapper;
  private final SysUserRoleMapper userRoleMapper;

  public UserDirectoryService(
      SysUserMapper userMapper,
      SysRoleMapper roleMapper,
      SysDeptMapper deptMapper,
      RbacRelationMapper relationMapper,
      SysUserRoleMapper userRoleMapper) {
    this.userMapper = userMapper;
    this.roleMapper = roleMapper;
    this.deptMapper = deptMapper;
    this.relationMapper = relationMapper;
    this.userRoleMapper = userRoleMapper;
  }

  /**
   * True when an active (not disabled, not logically deleted) user exists in the current tenant.
   */
  public boolean existsActiveUser(long userId) {
    SysUserEntity user = userMapper.selectById(userId);
    return user != null && Integer.valueOf(1).equals(user.getStatus());
  }

  /** Active users that hold the enabled role with the given roleCode (tenant-scoped, sorted). */
  public List<Long> findActiveUserIdsByRoleCode(String roleCode) {
    String code = roleCode == null ? "" : roleCode.trim();
    if (code.isEmpty()) {
      return List.of();
    }
    List<SysRoleEntity> roles =
        roleMapper.selectList(
            new QueryWrapper<SysRoleEntity>()
                .eq("tenant_id", tenantId())
                .eq("role_code", code)
                .eq("status", 1));
    if (roles.isEmpty()) {
      return List.of();
    }
    return roles.stream()
        .flatMap(role -> relationMapper.selectUserIdsByRole(tenantId(), role.getId()).stream())
        .filter(this::existsActiveUser)
        .distinct()
        .sorted()
        .toList();
  }

  /** Leader user id of a department, or null when unset. */
  public Long findDeptLeaderId(long deptId) {
    SysDeptEntity dept = deptMapper.selectById(deptId);
    if (dept == null || dept.getLeaderId() == null || dept.getLeaderId() <= 0) {
      return null;
    }
    return dept.getLeaderId();
  }

  /** Parent department id (0/null for a root), or null when the department does not exist. */
  public Long findParentDeptId(long deptId) {
    SysDeptEntity dept = deptMapper.selectById(deptId);
    if (dept == null) {
      return null;
    }
    return dept.getParentId() == null || dept.getParentId() <= 0 ? null : dept.getParentId();
  }

  /** The department the user belongs to, or null when unset/unknown. */
  public Long findUserDeptId(long userId) {
    SysUserEntity user = userMapper.selectById(userId);
    if (user == null || user.getDeptId() == null || user.getDeptId() <= 0) {
      return null;
    }
    return user.getDeptId();
  }

  /** Display name (nickname, real name or username) used in workflow records and views. */
  public String displayName(long userId) {
    SysUserEntity user = userMapper.selectById(userId);
    if (user == null) {
      return null;
    }
    if (user.getNickname() != null && !user.getNickname().isBlank()) {
      return user.getNickname();
    }
    if (user.getRealName() != null && !user.getRealName().isBlank()) {
      return user.getRealName();
    }
    return user.getUsername();
  }

  /** Batch display names for CRM owner selectors/lists (no cross-module table access). */
  public Map<Long, String> displayNames(Collection<Long> userIds) {
    if (userIds == null || userIds.isEmpty()) {
      return Map.of();
    }
    List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
    if (ids.isEmpty()) {
      return Map.of();
    }
    Map<Long, String> out = new LinkedHashMap<>();
    for (SysUserEntity user :
        userMapper.selectList(
            new QueryWrapper<SysUserEntity>().eq("tenant_id", tenantId()).in("id", ids))) {
      out.put(user.getId(), nameOf(user));
    }
    return out;
  }

  /** Batch department names for CRM list enrichment. */
  public Map<Long, String> deptNames(Collection<Long> deptIds) {
    if (deptIds == null || deptIds.isEmpty()) {
      return Map.of();
    }
    List<Long> ids = deptIds.stream().filter(Objects::nonNull).distinct().toList();
    if (ids.isEmpty()) {
      return Map.of();
    }
    Map<Long, String> out = new LinkedHashMap<>();
    for (SysDeptEntity dept :
        deptMapper.selectList(
            new QueryWrapper<SysDeptEntity>().eq("tenant_id", tenantId()).in("id", ids))) {
      out.put(dept.getId(), dept.getDeptName());
    }
    return out;
  }

  /** Role ids held by a user in the current tenant (ordered by role id). */
  public List<Long> findRoleIds(long userId) {
    return userRoleMapper
        .selectList(
            new QueryWrapper<SysUserRoleEntity>()
                .eq("tenant_id", tenantId())
                .eq("user_id", userId)
                .orderByAsc("role_id"))
        .stream()
        .map(SysUserRoleEntity::getRoleId)
        .distinct()
        .toList();
  }

  /** Active users holding the given role, used to resolve report subscription recipients. */
  public List<Long> findActiveUserIdsByRoleId(long roleId) {
    return relationMapper.selectUserIdsByRole(tenantId(), roleId).stream()
        .filter(this::existsActiveUser)
        .distinct()
        .sorted()
        .toList();
  }

  /** Active users whose e-mail matches, used to resolve report e-mail recipients. */
  public List<Long> findActiveUserIdsByEmail(String email) {
    String value = email == null ? "" : email.trim();
    if (value.isEmpty()) {
      return List.of();
    }
    return userMapper
        .selectList(
            new QueryWrapper<SysUserEntity>()
                .eq("tenant_id", tenantId())
                .eq("status", 1)
                .eq("email", value)
                .orderByAsc("id"))
        .stream()
        .map(SysUserEntity::getId)
        .toList();
  }

  /** Enabled roles of the current tenant for report row/column rule configuration. */
  public List<RoleBrief> listActiveRoles() {
    return roleMapper
        .selectList(
            new QueryWrapper<SysRoleEntity>()
                .eq("tenant_id", tenantId())
                .eq("status", 1)
                .orderByAsc("sort_no", "id"))
        .stream()
        .map(r -> new RoleBrief(r.getId(), r.getRoleCode(), r.getRoleName()))
        .toList();
  }

  /** True when the department exists in the current tenant. */
  public boolean existsDept(long deptId) {
    SysDeptEntity dept = deptMapper.selectById(deptId);
    return dept != null;
  }

  /** Enabled users of the current tenant for CRM owner/assignee pickers. */
  public List<UserBrief> listActiveUsers() {
    return userMapper
        .selectList(
            new QueryWrapper<SysUserEntity>()
                .eq("tenant_id", tenantId())
                .eq("status", 1)
                .orderByAsc("id"))
        .stream()
        .map(u -> new UserBrief(u.getId(), nameOf(u), u.getDeptId()))
        .toList();
  }

  /** Enabled departments of the current tenant for CRM dept pickers. */
  public List<DeptBrief> listActiveDepts() {
    return deptMapper
        .selectList(
            new QueryWrapper<SysDeptEntity>()
                .eq("tenant_id", tenantId())
                .eq("status", 1)
                .orderByAsc("sort_no", "id"))
        .stream()
        .map(d -> new DeptBrief(d.getId(), d.getDeptName(), d.getParentId()))
        .toList();
  }

  private String nameOf(SysUserEntity user) {
    if (user.getNickname() != null && !user.getNickname().isBlank()) {
      return user.getNickname();
    }
    if (user.getRealName() != null && !user.getRealName().isBlank()) {
      return user.getRealName();
    }
    return user.getUsername();
  }

  public record UserBrief(Long id, String name, Long deptId) {}

  public record DeptBrief(Long id, String name, Long parentId) {}

  public record RoleBrief(Long id, String code, String name) {}

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }
}
