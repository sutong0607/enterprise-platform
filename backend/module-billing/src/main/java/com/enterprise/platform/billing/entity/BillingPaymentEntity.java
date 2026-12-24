package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_payment")
public class BillingPaymentEntity extends BaseBillingEntity {

  private String paymentNo;
  private Long billId;
  private Long subscriptionId;
  private BigDecimal amount;
  private String currency;
  private String channel;
  private String status;
  private String providerTxnId;
  private String idempotencyKey;
  private LocalDateTime paidAt;
  private LocalDateTime refundedAt;
  private String remark;

  public String getPaymentNo() {
    return paymentNo;
  }

  public Long getBillId() {
    return billId;
  }

  public Long getSubscriptionId() {
    return subscriptionId;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public String getCurrency() {
    return currency;
  }

  public String getChannel() {
    return channel;
  }

  public String getStatus() {
    return status;
  }

  public String getProviderTxnId() {
    return providerTxnId;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public LocalDateTime getPaidAt() {
    return paidAt;
  }

  public LocalDateTime getRefundedAt() {
    return refundedAt;
  }

  public String getRemark() {
    return remark;
  }

  public void setPaymentNo(String paymentNo) {
    this.paymentNo = paymentNo;
  }

  public void setBillId(Long billId) {
    this.billId = billId;
  }

  public void setSubscriptionId(Long subscriptionId) {
    this.subscriptionId = subscriptionId;
  }

  public void setAmount(BigDecimal amount) {
    this.amount = amount;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public void setChannel(String channel) {
    this.channel = channel;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public void setProviderTxnId(String providerTxnId) {
    this.providerTxnId = providerTxnId;
  }

  public void setIdempotencyKey(String idempotencyKey) {
    this.idempotencyKey = idempotencyKey;
  }

  public void setPaidAt(LocalDateTime paidAt) {
    this.paidAt = paidAt;
  }

  public void setRefundedAt(LocalDateTime refundedAt) {
    this.refundedAt = refundedAt;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
