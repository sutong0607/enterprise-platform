package com.enterprise.platform.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("wf_instance")
public class WfInstanceEntity extends BaseWorkflowEntity {

  private Long defId;
  private String defKey;
  private Integer defVersion;
  private String businessKey;
  private String businessType;
  private String title;
  private String status;
  private String currentNodeKey;
  private String currentNodeName;
  private String formData;
  private String variablesJson;
  private String formKey;
  private Integer formVersion;
  private Long formInstanceId;
  private Long startedBy;
  private LocalDateTime startedAt;
  private LocalDateTime endedAt;

  public Long getDefId() {
    return defId;
  }

  public void setDefId(Long defId) {
    this.defId = defId;
  }

  public String getDefKey() {
    return defKey;
  }

  public void setDefKey(String defKey) {
    this.defKey = defKey;
  }

  public Integer getDefVersion() {
    return defVersion;
  }

  public void setDefVersion(Integer defVersion) {
    this.defVersion = defVersion;
  }

  public String getBusinessKey() {
    return businessKey;
  }

  public void setBusinessKey(String businessKey) {
    this.businessKey = businessKey;
  }

  public String getBusinessType() {
    return businessType;
  }

  public void setBusinessType(String businessType) {
    this.businessType = businessType;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getCurrentNodeKey() {
    return currentNodeKey;
  }

  public void setCurrentNodeKey(String currentNodeKey) {
    this.currentNodeKey = currentNodeKey;
  }

  public String getCurrentNodeName() {
    return currentNodeName;
  }

  public void setCurrentNodeName(String currentNodeName) {
    this.currentNodeName = currentNodeName;
  }

  public String getFormData() {
    return formData;
  }

  public void setFormData(String formData) {
    this.formData = formData;
  }

  public String getVariablesJson() {
    return variablesJson;
  }

  public void setVariablesJson(String variablesJson) {
    this.variablesJson = variablesJson;
  }

  public String getFormKey() {
    return formKey;
  }

  public void setFormKey(String formKey) {
    this.formKey = formKey;
  }

  public Integer getFormVersion() {
    return formVersion;
  }

  public void setFormVersion(Integer formVersion) {
    this.formVersion = formVersion;
  }

  public Long getFormInstanceId() {
    return formInstanceId;
  }

  public void setFormInstanceId(Long formInstanceId) {
    this.formInstanceId = formInstanceId;
  }

  public Long getStartedBy() {
    return startedBy;
  }

  public void setStartedBy(Long startedBy) {
    this.startedBy = startedBy;
  }

  public LocalDateTime getStartedAt() {
    return startedAt;
  }

  public void setStartedAt(LocalDateTime startedAt) {
    this.startedAt = startedAt;
  }

  public LocalDateTime getEndedAt() {
    return endedAt;
  }

  public void setEndedAt(LocalDateTime endedAt) {
    this.endedAt = endedAt;
  }
}
