package com.enterprise.platform.iam.rbac.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.iam.rbac.entity.SysPermissionEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysPermissionMapper extends BaseMapper<SysPermissionEntity> {

  /** Duplicate check includes logically deleted rows, which still occupy the unique key. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM sys_permission WHERE tenant_id = #{tenantId} "
          + "AND permission_code = #{permissionCode}")
  long countByCodeIncludingDeleted(
      @Param("tenantId") long tenantId, @Param("permissionCode") String permissionCode);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM sys_permission WHERE tenant_id = #{tenantId} "
          + "AND permission_code = #{permissionCode} AND id <> #{excludeId}")
  long countByCodeIncludingDeletedExcludingId(
      @Param("tenantId") long tenantId,
      @Param("permissionCode") String permissionCode,
      @Param("excludeId") long excludeId);

  /** A code referenced by a menu cannot be deleted; built-in menu/permission seeds stay safe. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM sys_menu WHERE tenant_id = #{tenantId} "
          + "AND permission_code = #{permissionCode} AND deleted = 0")
  long countMenuReferences(
      @Param("tenantId") long tenantId, @Param("permissionCode") String permissionCode);
}
