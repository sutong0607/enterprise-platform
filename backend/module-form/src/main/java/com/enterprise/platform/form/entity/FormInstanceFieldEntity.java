package com.enterprise.platform.form.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("form_instance_field")
public class FormInstanceFieldEntity extends BaseFormEntity {

  private Long instanceId;
  private String fieldKey;
  private String valueText;
  private BigDecimal valueNumber;
  private LocalDateTime valueDate;

  public Long getInstanceId() {
    return instanceId;
  }

  public void setInstanceId(Long instanceId) {
    this.instanceId = instanceId;
  }

  public String getFieldKey() {
    return fieldKey;
  }

  public void setFieldKey(String fieldKey) {
    this.fieldKey = fieldKey;
  }

  public String getValueText() {
    return valueText;
  }

  public void setValueText(String valueText) {
    this.valueText = valueText;
  }

  public BigDecimal getValueNumber() {
    return valueNumber;
  }

  public void setValueNumber(BigDecimal valueNumber) {
    this.valueNumber = valueNumber;
  }

  public LocalDateTime getValueDate() {
    return valueDate;
  }

  public void setValueDate(LocalDateTime valueDate) {
    this.valueDate = valueDate;
  }
}
