package com.enterprise.platform.billing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

@TableName("billing_bill_item")
public class BillingBillItemEntity extends BaseBillingEntity {

  private Long billId;
  private String itemType;
  private String metricCode;
  private String metricName;
  private BigDecimal quantity;
  private BigDecimal unitPrice;
  private BigDecimal amount;
  private String description;
  private Integer sortNo;

  public Long getBillId() {
    return billId;
  }

  public String getItemType() {
    return itemType;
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

  public BigDecimal getUnitPrice() {
    return unitPrice;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public String getDescription() {
    return description;
  }

  public Integer getSortNo() {
    return sortNo;
  }

  public void setBillId(Long billId) {
    this.billId = billId;
  }

  public void setItemType(String itemType) {
    this.itemType = itemType;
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

  public void setUnitPrice(BigDecimal unitPrice) {
    this.unitPrice = unitPrice;
  }

  public void setAmount(BigDecimal amount) {
    this.amount = amount;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public void setSortNo(Integer sortNo) {
    this.sortNo = sortNo;
  }
}
