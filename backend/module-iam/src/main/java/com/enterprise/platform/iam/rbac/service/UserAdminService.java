package com.enterprise.platform.iam.rbac.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.crypto.FieldCipher;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.datascope.DataScope;
import com.enterprise.platform.iam.datascope.DataScopeCriteria;
import com.enterprise.platform.iam.rbac.dto.UserDtos.CreateRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.ResetPasswordRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.StatusRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.UserView;
import com.enterprise.platform.iam.rbac.entity.SysDeptEntity;
import com.enterprise.platform.iam.rbac.entity.SysRoleEntity;
import com.enterprise.platform.iam.rbac.entity.SysUserEntity;
import com.enterprise.platform.iam.rbac.entity.SysUserRoleEntity;
import com.enterprise.platform.iam.rbac.mapper.RbacRelationMapper;
import com.enterprise.platform.iam.rbac.mapper.SysDeptMapper;
import com.enterprise.platform.iam.rbac.mapper.SysRoleMapper;
import com.enterprise.platform.iam.rbac.mapper.SysUserMapper;
import com.enterprise.platform.iam.rbac.mapper.SysUserRoleMapper;
import com.enterprise.platform.iam.service.PermissionService;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** User CRUD, role binding, password reset and enable/disable. */
@Service
public class UserAdminService {

  private final SysUserMapper userMapper;
  private final SysUserRoleMapper userRoleMapper;
  private final SysRoleMapper roleMapper;
  private final SysDeptMapper deptMapper;
  private final RbacRelationMapper relationMapper;
  private final PasswordEncoder passwordEncoder;
  private final PermissionService permissionService;
  private final FieldCipher fieldCipher;

  public UserAdminService(
      SysUserMapper userMapper,
      SysUserRoleMapper userRoleMapper,
      SysRoleMapper roleMapper,
      SysDeptMapper deptMapper,
      RbacRelationMapper relationMapper,
      PasswordEncoder passwordEncoder,
      PermissionService permissionService,
      FieldCipher fieldCipher) {
    this.userMapper = userMapper;
    this.userRoleMapper = userRoleMapper;
    this.roleMapper = roleMapper;
    this.deptMapper = deptMapper;
    this.relationMapper = relationMapper;
    this.passwordEncoder = passwordEncoder;
    this.permissionService = permissionService;
    this.fieldCipher = fieldCipher;
  }

  /**
   * User list is the only management list with {@code @DataScope}; dept-based scopes filter {@code
   * dept_id}, SELF filters {@code created_by} and ALL adds no predicate (existing semantics). Other
   * management lists stay on @PreAuthorize + explicit tenant ownership only.
   */
  @DataScope
  public List<UserView> list() {
    long tenantId = RbacSupport.tenantId();
    QueryWrapper<SysUserEntity> wrapper =
        new QueryWrapper<SysUserEntity>().eq("tenant_id", tenantId).orderByAsc("id");
    DataScopeCriteria.apply(wrapper);
    return userMapper.selectList(wrapper).stream()
        .map(user -> toView(tenantId, user, roleIds(tenantId, user.getId())))
        .toList();
  }

  public UserView get(long id) {
    long tenantId = RbacSupport.tenantId();
    SysUserEntity user = requireUser(tenantId, id);
    return toView(tenantId, user, roleIds(tenantId, id));
  }

  @Transactional
  public UserView create(CreateRequest request) {
    long tenantId = RbacSupport.tenantId();
    String username = request.username().trim();
    Long duplicate =
        userMapper.selectCount(
            new QueryWrapper<SysUserEntity>().eq("tenant_id", tenantId).eq("username", username));
    if (duplicate != null && duplicate > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "用户名已存在");
    }
    if (request.deptId() != null && request.deptId() < 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "deptId 不能为负数");
    }
    if (request.deptId() != null) {
      ensureDept(tenantId, request.deptId());
    }
    List<Long> roleIds = RbacSupport.distinctIds(request.roleIds());
    ensureRoles(tenantId, roleIds);

    SysUserEntity user = new SysUserEntity();
    user.setUsername(username);
    user.setPassword(passwordEncoder.encode(request.password()));
    user.setNickname(request.nickname() == null ? username : request.nickname());
    user.setRealName(request.realName());
    user.setDeptId(request.deptId() == null ? 0L : request.deptId());
    user.setMobile(fieldCipher.encrypt(request.mobile()));
    user.setEmail(request.email());
    user.setGender(request.gender() == null ? 0 : request.gender());
    user.setAvatar(request.avatar());
    user.setStatus(request.status() == null ? 1 : request.status());
    user.setRemark(request.remark());
    try {
      userMapper.insert(user);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "用户名已存在");
    }
    replaceUserRoles(tenantId, user.getId(), roleIds);
    permissionService.evictUserPermissionsAfterCommit(tenantId, List.of(user.getId()));
    return toView(tenantId, user, roleIds);
  }

  @Transactional
  public UserView update(long id, UpdateRequest request) {
    long tenantId = RbacSupport.tenantId();
    SysUserEntity user = requireUser(tenantId, id);
    if (request.deptId() != null) {
      if (request.deptId() < 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "deptId 不能为负数");
      }
      if (request.deptId() > 0) {
        ensureDept(tenantId, request.deptId());
      }
      user.setDeptId(request.deptId());
    }
    if (request.nickname() != null) {
      user.setNickname(request.nickname());
    }
    if (request.realName() != null) {
      user.setRealName(request.realName());
    }
    if (request.mobile() != null) {
      user.setMobile(fieldCipher.encrypt(request.mobile()));
    }
    if (request.email() != null) {
      user.setEmail(request.email());
    }
    if (request.gender() != null) {
      user.setGender(request.gender());
    }
    if (request.avatar() != null) {
      user.setAvatar(request.avatar());
    }
    if (request.status() != null) {
      ensureNotDisablingSelf(id, request.status());
      user.setStatus(request.status());
    }
    if (request.remark() != null) {
      user.setRemark(request.remark());
    }
    userMapper.updateById(user);

    List<Long> roleIds;
    if (request.roleIds() != null) {
      roleIds = RbacSupport.distinctIds(request.roleIds());
      ensureRoles(tenantId, roleIds);
      replaceUserRoles(tenantId, user.getId(), roleIds);
    } else {
      roleIds = roleIds(tenantId, user.getId());
    }
    permissionService.evictUserPermissionsAfterCommit(tenantId, List.of(id));
    return toView(tenantId, user, roleIds);
  }

  @Transactional
  public void delete(long id) {
    long tenantId = RbacSupport.tenantId();
    if (Objects.equals(RbacSupport.userId(), id)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "不能删除当前登录用户");
    }
    SysUserEntity user = requireUser(tenantId, id);
    if ("admin".equals(user.getUsername())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "内置超级管理员用户不能删除");
    }
    relationMapper.deleteUserRolesByUser(tenantId, id);
    userMapper.deleteById(user.getId());
    permissionService.evictUserPermissionsAfterCommit(tenantId, List.of(id));
  }

  @Transactional
  public void resetPassword(long id, ResetPasswordRequest request) {
    long tenantId = RbacSupport.tenantId();
    SysUserEntity user = requireUser(tenantId, id);
    user.setPassword(passwordEncoder.encode(request.newPassword()));
    userMapper.updateById(user);
  }

  @Transactional
  public UserView updateStatus(long id, StatusRequest request) {
    long tenantId = RbacSupport.tenantId();
    SysUserEntity user = requireUser(tenantId, id);
    ensureNotDisablingSelf(id, request.status());
    user.setStatus(request.status());
    userMapper.updateById(user);
    permissionService.evictUserPermissionsAfterCommit(tenantId, List.of(id));
    return toView(tenantId, user, roleIds(tenantId, id));
  }

  private void ensureNotDisablingSelf(long id, int status) {
    if (status == 0 && Objects.equals(RbacSupport.userId(), id)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "不能禁用当前登录用户");
    }
  }

  private SysUserEntity requireUser(long tenantId, long id) {
    SysUserEntity user =
        userMapper.selectOne(
            new QueryWrapper<SysUserEntity>().eq("tenant_id", tenantId).eq("id", id));
    if (user == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在或无权访问");
    }
    return user;
  }

  private void ensureDept(long tenantId, long deptId) {
    if (deptId <= 0) {
      return;
    }
    Long count =
        deptMapper.selectCount(
            new QueryWrapper<SysDeptEntity>().eq("tenant_id", tenantId).eq("id", deptId));
    if (count == null || count == 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "部门不存在或不属于当前租户");
    }
  }

  private void ensureRoles(long tenantId, List<Long> roleIds) {
    if (roleIds.isEmpty()) {
      return;
    }
    Long count =
        roleMapper.selectCount(
            new QueryWrapper<SysRoleEntity>().eq("tenant_id", tenantId).in("id", roleIds));
    if (count == null || count != roleIds.size()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "角色不存在或不属于当前租户");
    }
  }

  private void replaceUserRoles(long tenantId, long userId, List<Long> roleIds) {
    relationMapper.deleteUserRolesByUser(tenantId, userId);
    for (Long roleId : roleIds) {
      SysUserRoleEntity relation = new SysUserRoleEntity();
      relation.setUserId(userId);
      relation.setRoleId(roleId);
      userRoleMapper.insert(relation);
    }
  }

  private List<Long> roleIds(long tenantId, long userId) {
    return userRoleMapper
        .selectList(
            new QueryWrapper<SysUserRoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("user_id", userId)
                .orderByAsc("role_id"))
        .stream()
        .map(SysUserRoleEntity::getRoleId)
        .toList();
  }

  private UserView toView(long tenantId, SysUserEntity user, List<Long> roleIds) {
    return new UserView(
        user.getId(),
        user.getUsername(),
        user.getNickname(),
        user.getRealName(),
        user.getDeptId(),
        fieldCipher.decrypt(user.getMobile()),
        user.getEmail(),
        user.getGender(),
        user.getAvatar(),
        user.getStatus(),
        user.getRemark(),
        roleIds);
  }
}
