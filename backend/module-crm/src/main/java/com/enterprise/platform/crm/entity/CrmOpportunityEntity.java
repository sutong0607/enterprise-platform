package com.enterprise.platform.crm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("crm_opportunity")
public class CrmOpportunityEntity extends BaseCrmEntity {

  private Long customerId;
  private String opportunityNo;
  private String opportunityName;
  private Long ownerId;
  private Long deptId;
  private String stage;
  private BigDecimal amount;
  private String currency;
  private Integer winRate;
  private LocalDateTime expectedCloseAt;
  private String status;
  private String description;
  private LocalDateTime nextFollowAt;
  private BigDecimal discountRate;
  private String contractNo;
  private BigDecimal contractAmount;
  private String approvalStatus;
  private Long approvalInstanceId;

  public Long getCustomerId() {
    return customerId;
  }

  public void setCustomerId(Long customerId) {
    this.customerId = customerId;
  }

  public String getOpportunityNo() {
    return opportunityNo;
  }

  public void setOpportunityNo(String opportunityNo) {
    this.opportunityNo = opportunityNo;
  }

  public String getOpportunityName() {
    return opportunityName;
  }

  public void setOpportunityName(String opportunityName) {
    this.opportunityName = opportunityName;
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

  public String getStage() {
    return stage;
  }

  public void setStage(String stage) {
    this.stage = stage;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public void setAmount(BigDecimal amount) {
    this.amount = amount;
  }

  public String getCurrency() {
    return currency;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public Integer getWinRate() {
    return winRate;
  }

  public void setWinRate(Integer winRate) {
    this.winRate = winRate;
  }

  public LocalDateTime getExpectedCloseAt() {
    return expectedCloseAt;
  }

  public void setExpectedCloseAt(LocalDateTime expectedCloseAt) {
    this.expectedCloseAt = expectedCloseAt;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public LocalDateTime getNextFollowAt() {
    return nextFollowAt;
  }

  public void setNextFollowAt(LocalDateTime nextFollowAt) {
    this.nextFollowAt = nextFollowAt;
  }

  public BigDecimal getDiscountRate() {
    return discountRate;
  }

  public void setDiscountRate(BigDecimal discountRate) {
    this.discountRate = discountRate;
  }

  public String getContractNo() {
    return contractNo;
  }

  public void setContractNo(String contractNo) {
    this.contractNo = contractNo;
  }

  public BigDecimal getContractAmount() {
    return contractAmount;
  }

  public void setContractAmount(BigDecimal contractAmount) {
    this.contractAmount = contractAmount;
  }

  public String getApprovalStatus() {
    return approvalStatus;
  }

  public void setApprovalStatus(String approvalStatus) {
    this.approvalStatus = approvalStatus;
  }

  public Long getApprovalInstanceId() {
    return approvalInstanceId;
  }

  public void setApprovalInstanceId(Long approvalInstanceId) {
    this.approvalInstanceId = approvalInstanceId;
  }
}
