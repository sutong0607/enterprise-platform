package com.enterprise.platform.iam.rbac.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.PermissionView;
import com.enterprise.platform.iam.rbac.entity.SysPermissionEntity;
import com.enterprise.platform.iam.rbac.mapper.SysPermissionMapper;
import java.util.List;
import org.springframework.stereotype.Service;

/** Permission point lookup; the seed remains the source of truth for the 118 permission codes. */
@Service
public class PermissionAdminService {

  private final SysPermissionMapper permissionMapper;

  public PermissionAdminService(SysPermissionMapper permissionMapper) {
    this.permissionMapper = permissionMapper;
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
}
