package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

@TableName("billing_plan")
public class BillingPlanEntity extends BaseBillingEntity {

  private String planCode;
  private String planName;
  private String description;
  private String billingCycle;
  private BigDecimal price;
  private String currency;
  private String overagePolicy;
  private String status;
  private Integer planVersion;

  public String getPlanCode() {
    return planCode;
  }

  public String getPlanName() {
    return planName;
  }

  public String getDescription() {
    return description;
  }

  public String getBillingCycle() {
    return billingCycle;
  }

  public BigDecimal getPrice() {
    return price;
  }

  public String getCurrency() {
    return currency;
  }

  public String getOveragePolicy() {
    return overagePolicy;
  }

  public String getStatus() {
    return status;
  }

  public Integer getPlanVersion() {
    return planVersion;
  }

  public void setPlanCode(String planCode) {
    this.planCode = planCode;
  }

  public void setPlanName(String planName) {
    this.planName = planName;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public void setBillingCycle(String billingCycle) {
    this.billingCycle = billingCycle;
  }

  public void setPrice(BigDecimal price) {
    this.price = price;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public void setOveragePolicy(String overagePolicy) {
    this.overagePolicy = overagePolicy;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public void setPlanVersion(Integer planVersion) {
    this.planVersion = planVersion;
  }
}
