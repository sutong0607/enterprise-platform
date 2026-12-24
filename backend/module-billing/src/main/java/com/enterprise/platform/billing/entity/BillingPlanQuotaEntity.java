package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

@TableName("billing_plan_quota")
public class BillingPlanQuotaEntity extends BaseBillingEntity {

  private Long planId;
  private String metricCode;
  private String metricName;
  private BigDecimal includedQuota;
  private BigDecimal overageUnitPrice;
  private Integer sortNo;

  public Long getPlanId() {
    return planId;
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

  public BigDecimal getOverageUnitPrice() {
    return overageUnitPrice;
  }

  public Integer getSortNo() {
    return sortNo;
  }

  public void setPlanId(Long planId) {
    this.planId = planId;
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

  public void setOverageUnitPrice(BigDecimal overageUnitPrice) {
    this.overageUnitPrice = overageUnitPrice;
  }

  public void setSortNo(Integer sortNo) {
    this.sortNo = sortNo;
  }
}
