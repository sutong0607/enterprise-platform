package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("billing_usage")
public class BillingUsageEntity extends BaseBillingEntity {

  private Long subscriptionId;
  private String metricCode;
  private String metricName;
  private BigDecimal quantity;
  private LocalDateTime periodStart;
  private LocalDateTime periodEnd;
  private String source;
  private String sourceEventId;
  private String dedupeKey;
  private LocalDateTime occurredAt;
  private String remark;

  public Long getSubscriptionId() {
    return subscriptionId;
  }

  public String getMetricCode() {
    return metricCode;
  }

  public String getMetricName() {
    return metricName;
  }

  public BigDecimal getQuantity() {
    return quantity;
  }

  public LocalDateTime getPeriodStart() {
    return periodStart;
  }

  public LocalDateTime getPeriodEnd() {
    return periodEnd;
  }

  public String getSource() {
    return source;
  }

  public String getSourceEventId() {
    return sourceEventId;
  }

  public String getDedupeKey() {
    return dedupeKey;
  }

  public LocalDateTime getOccurredAt() {
    return occurredAt;
  }

  public String getRemark() {
    return remark;
  }

  public void setSubscriptionId(Long subscriptionId) {
    this.subscriptionId = subscriptionId;
  }

  public void setMetricCode(String metricCode) {
    this.metricCode = metricCode;
  }

  public void setMetricName(String metricName) {
    this.metricName = metricName;
  }

  public void setQuantity(BigDecimal quantity) {
    this.quantity = quantity;
  }

  public void setPeriodStart(LocalDateTime periodStart) {
    this.periodStart = periodStart;
  }

  public void setPeriodEnd(LocalDateTime periodEnd) {
    this.periodEnd = periodEnd;
  }

  public void setSource(String source) {
    this.source = source;
  }

  public void setSourceEventId(String sourceEventId) {
    this.sourceEventId = sourceEventId;
  }

  public void setDedupeKey(String dedupeKey) {
    this.dedupeKey = dedupeKey;
  }

  public void setOccurredAt(LocalDateTime occurredAt) {
    this.occurredAt = occurredAt;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
