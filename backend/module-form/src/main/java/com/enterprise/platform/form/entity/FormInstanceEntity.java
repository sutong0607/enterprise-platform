package com.enterprise.platform.form.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("form_instance")
public class FormInstanceEntity extends BaseFormEntity {

  private String formKey;
  private String formName;
  private Integer formVersion;
  private String businessKey;
  private String dataJson;
  private String status;
  private Long wfInstanceId;

  public String getFormKey() {
    return formKey;
  }

  public void setFormKey(String formKey) {
    this.formKey = formKey;
  }

  public String getFormName() {
    return formName;
  }

  public void setFormName(String formName) {
    this.formName = formName;
  }

  public Integer getFormVersion() {
    return formVersion;
  }

  public void setFormVersion(Integer formVersion) {
    this.formVersion = formVersion;
  }

  public String getBusinessKey() {
    return businessKey;
  }

  public void setBusinessKey(String businessKey) {
    this.businessKey = businessKey;
  }

  public String getDataJson() {
    return dataJson;
  }

  public void setDataJson(String dataJson) {
    this.dataJson = dataJson;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public Long getWfInstanceId() {
    return wfInstanceId;
  }

  public void setWfInstanceId(Long wfInstanceId) {
    this.wfInstanceId = wfInstanceId;
  }
}
