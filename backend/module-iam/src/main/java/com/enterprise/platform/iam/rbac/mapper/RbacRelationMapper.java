package com.enterprise.platform.iam.rbac.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * Assignment relation tables are hard-deleted/replaced because Stage 1 unique keys do not include
 * the logical-delete flag. Every statement explicitly filters tenant_id.
 */
@Mapper
public interface RbacRelationMapper {

  @InterceptorIgnore(tenantLine = "true")
  @Delete("DELETE FROM sys_user_role WHERE tenant_id = #{tenantId} AND user_id = #{userId}")
  int deleteUserRolesByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Delete("DELETE FROM sys_user_role WHERE tenant_id = #{tenantId} AND role_id = #{roleId}")
  int deleteUserRolesByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

  @InterceptorIgnore(tenantLine = "true")
  @Delete("DELETE FROM sys_role_menu WHERE tenant_id = #{tenantId} AND role_id = #{roleId}")
  int deleteRoleMenusByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

  @InterceptorIgnore(tenantLine = "true")
  @Delete("DELETE FROM sys_role_permission WHERE tenant_id = #{tenantId} AND role_id = #{roleId}")
  int deleteRolePermissionsByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

  @InterceptorIgnore(tenantLine = "true")
  @Delete("DELETE FROM sys_role_dept WHERE tenant_id = #{tenantId} AND role_id = #{roleId}")
  int deleteRoleDeptsByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

  @InterceptorIgnore(tenantLine = "true")
  @Delete("DELETE FROM sys_role_menu WHERE tenant_id = #{tenantId} AND menu_id = #{menuId}")
  int deleteRoleMenusByMenu(@Param("tenantId") long tenantId, @Param("menuId") long menuId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT DISTINCT user_id FROM sys_user_role WHERE tenant_id = #{tenantId} "
          + "AND role_id = #{roleId} AND deleted = 0 ORDER BY user_id")
  List<Long> selectUserIdsByRole(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT DISTINCT ur.user_id FROM sys_user_role ur "
          + "JOIN sys_role_permission rp ON rp.role_id = ur.role_id "
          + "AND rp.tenant_id = ur.tenant_id "
          + "WHERE ur.tenant_id = #{tenantId} AND rp.permission_id = #{permissionId} "
          + "AND ur.deleted = 0 AND rp.deleted = 0 ORDER BY ur.user_id")
  List<Long> selectUserIdsByPermission(
      @Param("tenantId") long tenantId, @Param("permissionId") long permissionId);

  @InterceptorIgnore(tenantLine = "true")
  @Delete(
      "DELETE FROM sys_role_permission WHERE tenant_id = #{tenantId} "
          + "AND permission_id = #{permissionId}")
  int deleteRolePermissionsByPermission(
      @Param("tenantId") long tenantId, @Param("permissionId") long permissionId);
}
