package com.enterprise.platform.crm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("crm_customer")
public class CrmCustomerEntity extends BaseCrmEntity {

  private String customerNo;
  private String customerName;
  private String shortName;
  private Integer customerType;
  private String industry;
  private String customerLevel;
  private String customerSource;
  private String phone;
  private String email;
  private String website;
  private String address;
  private Long ownerId;
  private Long deptId;
  private Integer status;
  private LocalDateTime lastContactAt;
  private String remark;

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

  public String getShortName() {
    return shortName;
  }

  public void setShortName(String shortName) {
    this.shortName = shortName;
  }

  public Integer getCustomerType() {
    return customerType;
  }

  public void setCustomerType(Integer customerType) {
    this.customerType = customerType;
  }

  public String getIndustry() {
    return industry;
  }

  public void setIndustry(String industry) {
    this.industry = industry;
  }

  public String getCustomerLevel() {
    return customerLevel;
  }

  public void setCustomerLevel(String customerLevel) {
    this.customerLevel = customerLevel;
  }

  public String getCustomerSource() {
    return customerSource;
  }

  public void setCustomerSource(String customerSource) {
    this.customerSource = customerSource;
  }

  public String getPhone() {
    return phone;
  }

  public void setPhone(String phone) {
    this.phone = phone;
  }

  public String getEmail() {
    return email;
  }

  public void setEmail(String email) {
    this.email = email;
  }

  public String getWebsite() {
    return website;
  }

  public void setWebsite(String website) {
    this.website = website;
  }

  public String getAddress() {
    return address;
  }

  public void setAddress(String address) {
    this.address = address;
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

  public LocalDateTime getLastContactAt() {
    return lastContactAt;
  }

  public void setLastContactAt(LocalDateTime lastContactAt) {
    this.lastContactAt = lastContactAt;
  }

  public String getRemark() {
    return remark;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
