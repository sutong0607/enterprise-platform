package com.enterprise.platform.iam.datascope;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** Explicit-tenant queries used while resolving the effective data scope of a user. */
@Mapper
public interface DataScopeMapper {

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT dept_id FROM sys_user WHERE id = #{userId} AND tenant_id = #{tenantId} "
          + "AND deleted = 0")
  Long selectUserDeptId(@Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT DISTINCT r.data_scope FROM sys_role r "
          + "JOIN sys_user_role ur ON ur.role_id = r.id AND ur.deleted = 0 "
          + "WHERE ur.user_id = #{userId} AND ur.tenant_id = #{tenantId} "
          + "AND r.tenant_id = #{tenantId} AND r.deleted = 0 AND r.status = 1")
  List<String> selectRoleDataScopes(@Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT DISTINCT rd.dept_id FROM sys_role_dept rd "
          + "JOIN sys_user_role ur ON ur.role_id = rd.role_id AND ur.deleted = 0 "
          + "JOIN sys_role r ON r.id = ur.role_id AND r.deleted = 0 AND r.status = 1 "
          + "WHERE ur.user_id = #{userId} AND ur.tenant_id = #{tenantId} "
          + "AND rd.tenant_id = #{tenantId} AND rd.deleted = 0 "
          + "AND r.tenant_id = #{tenantId} AND r.data_scope = '5' ORDER BY rd.dept_id")
  List<Long> selectCustomDeptIds(@Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT path FROM sys_dept WHERE id = #{deptId} AND tenant_id = #{tenantId} "
          + "AND deleted = 0")
  String selectDeptPath(@Param("tenantId") long tenantId, @Param("deptId") long deptId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id FROM sys_dept WHERE tenant_id = #{tenantId} AND deleted = 0 "
          + "AND (id = #{deptId} OR path LIKE #{pattern}) ORDER BY id")
  List<Long> selectSubtreeDeptIds(
      @Param("tenantId") long tenantId,
      @Param("deptId") long deptId,
      @Param("pattern") String pattern);
}
