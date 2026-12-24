package com.enterprise.platform.crm.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("crm_opportunity_stage_log")
public class CrmOpportunityStageLogEntity extends BaseCrmEntity {

  private Long opportunityId;
  private String fromStage;
  private String toStage;
  private String fromStatus;
  private String toStatus;
  private String remark;
  private Long operatorId;

  public Long getOpportunityId() {
    return opportunityId;
  }

  public void setOpportunityId(Long opportunityId) {
    this.opportunityId = opportunityId;
  }

  public String getFromStage() {
    return fromStage;
  }

  public void setFromStage(String fromStage) {
    this.fromStage = fromStage;
  }

  public String getToStage() {
    return toStage;
  }

  public void setToStage(String toStage) {
    this.toStage = toStage;
  }

  public String getFromStatus() {
    return fromStatus;
  }

  public void setFromStatus(String fromStatus) {
    this.fromStatus = fromStatus;
  }

  public String getToStatus() {
    return toStatus;
  }

  public void setToStatus(String toStatus) {
    this.toStatus = toStatus;
  }

  public String getRemark() {
    return remark;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }

  public Long getOperatorId() {
    return operatorId;
  }

  public void setOperatorId(Long operatorId) {
    this.operatorId = operatorId;
  }
}
