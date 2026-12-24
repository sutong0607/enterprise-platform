package com.enterprise.platform.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("report_snapshot")
public class ReportSnapshotEntity extends BaseReportEntity {

  private Long subscriptionId;
  private String triggerType;
  private String status;
  private String title;
  private String summary;
  private String snapshotJson;
  private Integer recipientCount;
  private Integer notifiedCount;
  private String errorMessage;

  public Long getSubscriptionId() {
    return subscriptionId;
  }

  public void setSubscriptionId(Long subscriptionId) {
    this.subscriptionId = subscriptionId;
  }

  public String getTriggerType() {
    return triggerType;
  }

  public void setTriggerType(String triggerType) {
    this.triggerType = triggerType;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getSummary() {
    return summary;
  }

  public void setSummary(String summary) {
    this.summary = summary;
  }

  public String getSnapshotJson() {
    return snapshotJson;
  }

  public void setSnapshotJson(String snapshotJson) {
    this.snapshotJson = snapshotJson;
  }

  public Integer getRecipientCount() {
    return recipientCount;
  }

  public void setRecipientCount(Integer recipientCount) {
    this.recipientCount = recipientCount;
  }

  public Integer getNotifiedCount() {
    return notifiedCount;
  }

  public void setNotifiedCount(Integer notifiedCount) {
    this.notifiedCount = notifiedCount;
  }

  public String getErrorMessage() {
    return errorMessage;
  }

  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }
}
