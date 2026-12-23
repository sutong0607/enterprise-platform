package com.enterprise.platform.admin.test;

import com.baomidou.mybatisplus.annotation.TableName;
import com.enterprise.platform.iam.rbac.entity.BaseTenantEntity;

/** Dev/test-only mapping over crm_customer for the Stage 4 data-scope demo. */
@TableName("crm_customer")
public class DataScopeCustomerEntity extends BaseTenantEntity {

  private String customerNo;
  private String customerName;
  private Long ownerId;
  private Long deptId;
  private Integer status;

  public String getCustomerNo() {
    return customerNo;
  }

  public void setCustomerNo(String customerNo) {
    this.customerNo = customerNo;
  }

  public String getCustomerName() {
    return customerName;
  }

  public void setCustomerName(String customerName) {
    this.customerName = customerName;
  }

  public Long getOwnerId() {
    return ownerId;
  }

  public void setOwnerId(Long ownerId) {
    this.ownerId = ownerId;
  }

  public Long getDeptId() {
    return deptId;
  }

  public void setDeptId(Long deptId) {
    this.deptId = deptId;
  }

  public Integer getStatus() {
    return status;
  }

  public void setStatus(Integer status) {
    this.status = status;
  }
}
