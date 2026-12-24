package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_payment_callback_log")
public class BillingPaymentCallbackLogEntity extends BaseBillingEntity {

  private String paymentNo;
  private String callbackId;
  private String providerTxnId;
  private String idempotencyKey;
  private String rawBody;
  private String signature;
  private Long timestampEpoch;
  private String nonce;
  private String verifyResult;
  private String processStatus;
  private Integer duplicateCount;
  private String errorMessage;
  private LocalDateTime receivedAt;
  private LocalDateTime processedAt;
  private BigDecimal amount;

  public String getPaymentNo() {
    return paymentNo;
  }

  public String getCallbackId() {
    return callbackId;
  }

  public String getProviderTxnId() {
    return providerTxnId;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public String getRawBody() {
    return rawBody;
  }

  public String getSignature() {
    return signature;
  }

  public Long getTimestampEpoch() {
    return timestampEpoch;
  }

  public String getNonce() {
    return nonce;
  }

  public String getVerifyResult() {
    return verifyResult;
  }

  public String getProcessStatus() {
    return processStatus;
  }

  public Integer getDuplicateCount() {
    return duplicateCount;
  }

  public String getErrorMessage() {
    return errorMessage;
  }

  public LocalDateTime getReceivedAt() {
    return receivedAt;
  }

  public LocalDateTime getProcessedAt() {
    return processedAt;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public void setPaymentNo(String paymentNo) {
    this.paymentNo = paymentNo;
  }

  public void setCallbackId(String callbackId) {
    this.callbackId = callbackId;
  }

  public void setProviderTxnId(String providerTxnId) {
    this.providerTxnId = providerTxnId;
  }

  public void setIdempotencyKey(String idempotencyKey) {
    this.idempotencyKey = idempotencyKey;
  }

  public void setRawBody(String rawBody) {
    this.rawBody = rawBody;
  }

  public void setSignature(String signature) {
    this.signature = signature;
  }

  public void setTimestampEpoch(Long timestampEpoch) {
    this.timestampEpoch = timestampEpoch;
  }

  public void setNonce(String nonce) {
    this.nonce = nonce;
  }

  public void setVerifyResult(String verifyResult) {
    this.verifyResult = verifyResult;
  }

  public void setProcessStatus(String processStatus) {
    this.processStatus = processStatus;
  }

  public void setDuplicateCount(Integer duplicateCount) {
    this.duplicateCount = duplicateCount;
  }

  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }

  public void setReceivedAt(LocalDateTime receivedAt) {
    this.receivedAt = receivedAt;
  }

  public void setProcessedAt(LocalDateTime processedAt) {
    this.processedAt = processedAt;
  }

  public void setAmount(BigDecimal amount) {
    this.amount = amount;
  }
}
