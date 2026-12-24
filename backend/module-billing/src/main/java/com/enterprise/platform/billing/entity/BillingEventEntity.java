package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_event")
public class BillingEventEntity extends BaseBillingEntity {

  private String eventType;
  private String bizType;
  private Long bizId;
  private String bizKey;
  private BigDecimal amount;
  private String currency;
  private String detailJson;
  private Long operatorId;
  private LocalDateTime occurredAt;

  public String getEventType() {
    return eventType;
  }

  public String getBizType() {
    return bizType;
  }

  public Long getBizId() {
    return bizId;
  }

  public String getBizKey() {
    return bizKey;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public String getCurrency() {
    return currency;
  }

  public String getDetailJson() {
    return detailJson;
  }

  public Long getOperatorId() {
    return operatorId;
  }

  public LocalDateTime getOccurredAt() {
    return occurredAt;
  }

  public void setEventType(String eventType) {
    this.eventType = eventType;
  }

  public void setBizType(String bizType) {
    this.bizType = bizType;
  }

  public void setBizId(Long bizId) {
    this.bizId = bizId;
  }

  public void setBizKey(String bizKey) {
    this.bizKey = bizKey;
  }

  public void setAmount(BigDecimal amount) {
    this.amount = amount;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public void setDetailJson(String detailJson) {
    this.detailJson = detailJson;
  }

  public void setOperatorId(Long operatorId) {
    this.operatorId = operatorId;
  }

  public void setOccurredAt(LocalDateTime occurredAt) {
    this.occurredAt = occurredAt;
  }
}
