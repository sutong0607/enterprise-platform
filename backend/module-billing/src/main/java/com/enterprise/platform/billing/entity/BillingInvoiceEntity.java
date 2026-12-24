package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_invoice")
public class BillingInvoiceEntity extends BaseBillingEntity {

  private String invoiceNo;
  private Long billId;
  private Long subscriptionId;
  private String title;
  private String taxNo;
  private String email;
  private BigDecimal amount;
  private String currency;
  private String status;
  private String remark;
  private LocalDateTime appliedAt;
  private LocalDateTime issuedAt;
  private LocalDateTime closedAt;
  private String fileKey;
  private Long fileSize;

  public String getInvoiceNo() {
    return invoiceNo;
  }

  public Long getBillId() {
    return billId;
  }

  public Long getSubscriptionId() {
    return subscriptionId;
  }

  public String getTitle() {
    return title;
  }

  public String getTaxNo() {
    return taxNo;
  }

  public String getEmail() {
    return email;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public String getCurrency() {
    return currency;
  }

  public String getStatus() {
    return status;
  }

  public String getRemark() {
    return remark;
  }

  public LocalDateTime getAppliedAt() {
    return appliedAt;
  }

  public LocalDateTime getIssuedAt() {
    return issuedAt;
  }

  public LocalDateTime getClosedAt() {
    return closedAt;
  }

  public String getFileKey() {
    return fileKey;
  }

  public Long getFileSize() {
    return fileSize;
  }

  public void setInvoiceNo(String invoiceNo) {
    this.invoiceNo = invoiceNo;
  }

  public void setBillId(Long billId) {
    this.billId = billId;
  }

  public void setSubscriptionId(Long subscriptionId) {
    this.subscriptionId = subscriptionId;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public void setTaxNo(String taxNo) {
    this.taxNo = taxNo;
  }

  public void setEmail(String email) {
    this.email = email;
  }

  public void setAmount(BigDecimal amount) {
    this.amount = amount;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }

  public void setAppliedAt(LocalDateTime appliedAt) {
    this.appliedAt = appliedAt;
  }

  public void setIssuedAt(LocalDateTime issuedAt) {
    this.issuedAt = issuedAt;
  }

  public void setClosedAt(LocalDateTime closedAt) {
    this.closedAt = closedAt;
  }

  public void setFileKey(String fileKey) {
    this.fileKey = fileKey;
  }

  public void setFileSize(Long fileSize) {
    this.fileSize = fileSize;
  }
}
