package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

@TableName("billing_subscription_quota")
public class BillingSubscriptionQuotaEntity extends BaseBillingEntity {

  private Long subscriptionId;
  private String metricCode;
  private String metricName;
  private BigDecimal includedQuota;
  private BigDecimal usedQuota;
  private BigDecimal overageQuantity;
  private BigDecimal overageUnitPrice;
  private String overagePolicy;

  public Long getSubscriptionId() {
    return subscriptionId;
  }

  public String getMetricCode() {
    return metricCode;
  }

  public String getMetricName() {
    return metricName;
  }

  public BigDecimal getIncludedQuota() {
    return includedQuota;
  }

  public BigDecimal getUsedQuota() {
    return usedQuota;
  }

  public BigDecimal getOverageQuantity() {
    return overageQuantity;
  }

  public BigDecimal getOverageUnitPrice() {
    return overageUnitPrice;
  }

  public String getOveragePolicy() {
    return overagePolicy;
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

  public void setIncludedQuota(BigDecimal includedQuota) {
    this.includedQuota = includedQuota;
  }

  public void setUsedQuota(BigDecimal usedQuota) {
    this.usedQuota = usedQuota;
  }

  public void setOverageQuantity(BigDecimal overageQuantity) {
    this.overageQuantity = overageQuantity;
  }

  public void setOverageUnitPrice(BigDecimal overageUnitPrice) {
    this.overageUnitPrice = overageUnitPrice;
  }

  public void setOveragePolicy(String overagePolicy) {
    this.overagePolicy = overagePolicy;
  }
}
