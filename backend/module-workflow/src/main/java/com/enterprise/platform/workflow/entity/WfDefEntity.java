package com.enterprise.platform.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("wf_def")
public class WfDefEntity extends BaseWorkflowEntity {

  private String defKey;
  private String defName;
  private Integer defVersion;
  private String status;
  private String activeKey;
  private String definitionJson;
  private String remark;

  public String getDefKey() {
    return defKey;
  }

  public void setDefKey(String defKey) {
    this.defKey = defKey;
  }

  public String getDefName() {
    return defName;
  }

  public void setDefName(String defName) {
    this.defName = defName;
  }

  public Integer getDefVersion() {
    return defVersion;
  }

  public void setDefVersion(Integer defVersion) {
    this.defVersion = defVersion;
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

  public String getDefinitionJson() {
    return definitionJson;
  }

  public void setDefinitionJson(String definitionJson) {
    this.definitionJson = definitionJson;
  }

  public String getRemark() {
    return remark;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
