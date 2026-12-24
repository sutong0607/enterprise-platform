package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_subscription")
public class BillingSubscriptionEntity extends BaseBillingEntity {

  private String subscriptionNo;
  private Long planId;
  private Integer planVersion;
  private String planName;
  private String billingCycle;
  private String status;
  private LocalDateTime startAt;
  private LocalDateTime endAt;
  private Integer autoRenew;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private LocalDateTime cancelAt;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private LocalDateTime cancelledAt;

  private String currency;
  private BigDecimal price;
  private String overagePolicy;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private Integer activeFlag;

  private LocalDateTime lastPaidAt;
  private String remark;

  public String getSubscriptionNo() {
    return subscriptionNo;
  }

  public Long getPlanId() {
    return planId;
  }

  public Integer getPlanVersion() {
    return planVersion;
  }

  public String getPlanName() {
    return planName;
  }

  public String getBillingCycle() {
    return billingCycle;
  }

  public String getStatus() {
    return status;
  }

  public LocalDateTime getStartAt() {
    return startAt;
  }

  public LocalDateTime getEndAt() {
    return endAt;
  }

  public Integer getAutoRenew() {
    return autoRenew;
  }

  public LocalDateTime getCancelAt() {
    return cancelAt;
  }

  public LocalDateTime getCancelledAt() {
    return cancelledAt;
  }

  public String getCurrency() {
    return currency;
  }

  public BigDecimal getPrice() {
    return price;
  }

  public String getOveragePolicy() {
    return overagePolicy;
  }

  public Integer getActiveFlag() {
    return activeFlag;
  }

  public LocalDateTime getLastPaidAt() {
    return lastPaidAt;
  }

  public String getRemark() {
    return remark;
  }

  public void setSubscriptionNo(String subscriptionNo) {
    this.subscriptionNo = subscriptionNo;
  }

  public void setPlanId(Long planId) {
    this.planId = planId;
  }

  public void setPlanVersion(Integer planVersion) {
    this.planVersion = planVersion;
  }

  public void setPlanName(String planName) {
    this.planName = planName;
  }

  public void setBillingCycle(String billingCycle) {
    this.billingCycle = billingCycle;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public void setStartAt(LocalDateTime startAt) {
    this.startAt = startAt;
  }

  public void setEndAt(LocalDateTime endAt) {
    this.endAt = endAt;
  }

  public void setAutoRenew(Integer autoRenew) {
    this.autoRenew = autoRenew;
  }

  public void setCancelAt(LocalDateTime cancelAt) {
    this.cancelAt = cancelAt;
  }

  public void setCancelledAt(LocalDateTime cancelledAt) {
    this.cancelledAt = cancelledAt;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public void setPrice(BigDecimal price) {
    this.price = price;
  }

  public void setOveragePolicy(String overagePolicy) {
    this.overagePolicy = overagePolicy;
  }

  public void setActiveFlag(Integer activeFlag) {
    this.activeFlag = activeFlag;
  }

  public void setLastPaidAt(LocalDateTime lastPaidAt) {
    this.lastPaidAt = lastPaidAt;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
