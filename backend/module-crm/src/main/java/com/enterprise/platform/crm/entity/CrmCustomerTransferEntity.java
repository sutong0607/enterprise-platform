package com.enterprise.platform.crm.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("crm_customer_transfer")
public class CrmCustomerTransferEntity extends BaseCrmEntity {

  private Long customerId;
  private String transferType;
  private Long fromOwnerId;
  private Long toOwnerId;
  private Long fromDeptId;
  private Long toDeptId;
  private String reason;

  public Long getCustomerId() {
    return customerId;
  }

  public void setCustomerId(Long customerId) {
    this.customerId = customerId;
  }

  public String getTransferType() {
    return transferType;
  }

  public void setTransferType(String transferType) {
    this.transferType = transferType;
  }

  public Long getFromOwnerId() {
    return fromOwnerId;
  }

  public void setFromOwnerId(Long fromOwnerId) {
    this.fromOwnerId = fromOwnerId;
  }

  public Long getToOwnerId() {
    return toOwnerId;
  }

  public void setToOwnerId(Long toOwnerId) {
    this.toOwnerId = toOwnerId;
  }

  public Long getFromDeptId() {
    return fromDeptId;
  }

  public void setFromDeptId(Long fromDeptId) {
    this.fromDeptId = fromDeptId;
  }

  public Long getToDeptId() {
    return toDeptId;
  }

  public void setToDeptId(Long toDeptId) {
    this.toDeptId = toDeptId;
  }

  public String getReason() {
    return reason;
  }

  public void setReason(String reason) {
    this.reason = reason;
  }
}
