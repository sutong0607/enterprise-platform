package com.enterprise.platform.iam.rbac.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_role_dept")
public class SysRoleDeptEntity extends BaseTenantEntity {

  private Long roleId;
  private Long deptId;

  public Long getRoleId() {
    return roleId;
  }

  public void setRoleId(Long roleId) {
    this.roleId = roleId;
  }

  public Long getDeptId() {
    return deptId;
  }

  public void setDeptId(Long deptId) {
    this.deptId = deptId;
  }
}
