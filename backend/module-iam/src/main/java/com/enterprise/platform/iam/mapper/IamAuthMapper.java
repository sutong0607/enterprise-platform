package com.enterprise.platform.iam.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * IAM read queries. Phase 3 auth runs before a TenantContext exists for login, so these queries
 * explicitly filter tenant_id where required and opt out of the generic tenant-line rewriter.
 */
@Mapper
public interface IamAuthMapper {

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT tenant_id FROM sys_tenant WHERE tenant_code = #{tenantCode} AND status = 1 "
          + "AND deleted = 0 AND (expire_at IS NULL OR expire_at > CURRENT_TIMESTAMP) LIMIT 1")
  Long findActiveTenantIdByCode(@Param("tenantCode") String tenantCode);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, username, password, nickname, real_name, dept_id, mobile, email, "
          + "avatar, status FROM sys_user WHERE tenant_id = #{tenantId} "
          + "AND username = #{username} AND deleted = 0 LIMIT 1")
  AuthUserRow findUserForLogin(
      @Param("tenantId") long tenantId, @Param("username") String username);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, username, password, nickname, real_name, dept_id, mobile, email, "
          + "avatar, status FROM sys_user WHERE tenant_id = #{tenantId} AND id = #{userId} "
          + "AND deleted = 0")
  AuthUserRow findUserById(@Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT DISTINCT p.permission_code FROM sys_permission p "
          + "JOIN sys_role_permission rp ON rp.permission_id = p.id AND rp.deleted = 0 "
          + "JOIN sys_role r ON r.id = rp.role_id AND r.deleted = 0 "
          + "JOIN sys_user_role ur ON ur.role_id = r.id AND ur.deleted = 0 "
          + "WHERE ur.user_id = #{userId} AND ur.tenant_id = #{tenantId} "
          + "AND r.tenant_id = #{tenantId} AND rp.tenant_id = #{tenantId} "
          + "AND p.tenant_id = #{tenantId} AND r.status = 1 AND p.status = 1 "
          + "AND p.deleted = 0 ORDER BY p.permission_code")
  List<String> selectPermissionCodes(
      @Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT DISTINCT r.role_code FROM sys_role r "
          + "JOIN sys_user_role ur ON ur.role_id = r.id AND ur.deleted = 0 "
          + "WHERE ur.user_id = #{userId} AND ur.tenant_id = #{tenantId} "
          + "AND r.tenant_id = #{tenantId} AND r.deleted = 0 AND r.status = 1 "
          + "ORDER BY r.role_code")
  List<String> selectRoleCodes(@Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT DISTINCT m.id, m.parent_id, m.menu_name, m.menu_type, m.route_path, "
          + "m.component_path, m.icon, m.permission_code, m.sort_no, m.visible "
          + "FROM sys_menu m "
          + "JOIN sys_role_menu rm ON rm.menu_id = m.id AND rm.deleted = 0 "
          + "JOIN sys_user_role ur ON ur.role_id = rm.role_id AND ur.deleted = 0 "
          + "JOIN sys_role r ON r.id = ur.role_id AND r.deleted = 0 AND r.status = 1 "
          + "WHERE ur.user_id = #{userId} AND m.tenant_id = #{tenantId} "
          + "AND rm.tenant_id = #{tenantId} AND ur.tenant_id = #{tenantId} "
          + "AND r.tenant_id = #{tenantId} "
          + "AND m.deleted = 0 AND m.status = 1 ORDER BY m.sort_no, m.id")
  List<MenuRow> selectMenus(@Param("tenantId") long tenantId, @Param("userId") long userId);
}
