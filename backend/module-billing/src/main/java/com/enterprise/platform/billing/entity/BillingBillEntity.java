package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_bill")
public class BillingBillEntity extends BaseBillingEntity {

  private String billNo;
  private Long subscriptionId;
  private Long planId;
  private String planName;
  private LocalDateTime periodStart;
  private LocalDateTime periodEnd;
  private String currency;
  private BigDecimal subtotal;
  private BigDecimal totalAmount;
  private BigDecimal paidAmount;
  private String status;
  private LocalDateTime generatedAt;
  private LocalDateTime dueAt;
  private LocalDateTime paidAt;
  private String remark;

  public String getBillNo() {
    return billNo;
  }

  public Long getSubscriptionId() {
    return subscriptionId;
  }

  public Long getPlanId() {
    return planId;
  }

  public String getPlanName() {
    return planName;
  }

  public LocalDateTime getPeriodStart() {
    return periodStart;
  }

  public LocalDateTime getPeriodEnd() {
    return periodEnd;
  }

  public String getCurrency() {
    return currency;
  }

  public BigDecimal getSubtotal() {
    return subtotal;
  }

  public BigDecimal getTotalAmount() {
    return totalAmount;
  }

  public BigDecimal getPaidAmount() {
    return paidAmount;
  }

  public String getStatus() {
    return status;
  }

  public LocalDateTime getGeneratedAt() {
    return generatedAt;
  }

  public LocalDateTime getDueAt() {
    return dueAt;
  }

  public LocalDateTime getPaidAt() {
    return paidAt;
  }

  public String getRemark() {
    return remark;
  }

  public void setBillNo(String billNo) {
    this.billNo = billNo;
  }

  public void setSubscriptionId(Long subscriptionId) {
    this.subscriptionId = subscriptionId;
  }

  public void setPlanId(Long planId) {
    this.planId = planId;
  }

  public void setPlanName(String planName) {
    this.planName = planName;
  }

  public void setPeriodStart(LocalDateTime periodStart) {
    this.periodStart = periodStart;
  }

  public void setPeriodEnd(LocalDateTime periodEnd) {
    this.periodEnd = periodEnd;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public void setSubtotal(BigDecimal subtotal) {
    this.subtotal = subtotal;
  }

  public void setTotalAmount(BigDecimal totalAmount) {
    this.totalAmount = totalAmount;
  }

  public void setPaidAmount(BigDecimal paidAmount) {
    this.paidAmount = paidAmount;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public void setGeneratedAt(LocalDateTime generatedAt) {
    this.generatedAt = generatedAt;
  }

  public void setDueAt(LocalDateTime dueAt) {
    this.dueAt = dueAt;
  }

  public void setPaidAt(LocalDateTime paidAt) {
    this.paidAt = paidAt;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
