package com.enterprise.platform.form.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("wf_form_def")
public class WfFormDefEntity extends BaseFormEntity {

  private String formKey;
  private String formName;
  private Integer formVersion;
  private String status;
  private String activeKey;
  private String schemaJson;
  private String layoutJson;
  private String remark;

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

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getActiveKey() {
    return activeKey;
  }

  public void setActiveKey(String activeKey) {
    this.activeKey = activeKey;
  }

  public String getSchemaJson() {
    return schemaJson;
  }

  public void setSchemaJson(String schemaJson) {
    this.schemaJson = schemaJson;
  }

  public String getLayoutJson() {
    return layoutJson;
  }

  public void setLayoutJson(String layoutJson) {
    this.layoutJson = layoutJson;
  }

  public String getRemark() {
    return remark;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
