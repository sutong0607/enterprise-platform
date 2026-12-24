package com.enterprise.platform.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("wf_task_record")
public class WfTaskRecordEntity extends BaseWorkflowEntity {

  private Long instanceId;
  private Long taskId;
  private String nodeKey;
  private String nodeName;
  private String action;
  private Long operatorId;
  private String operatorName;
  private String comment;
  private Long targetUserId;
  private String attachmentJson;

  public Long getInstanceId() {
    return instanceId;
  }

  public void setInstanceId(Long instanceId) {
    this.instanceId = instanceId;
  }

  public Long getTaskId() {
    return taskId;
  }

  public void setTaskId(Long taskId) {
    this.taskId = taskId;
  }

  public String getNodeKey() {
    return nodeKey;
  }

  public void setNodeKey(String nodeKey) {
    this.nodeKey = nodeKey;
  }

  public String getNodeName() {
    return nodeName;
  }

  public void setNodeName(String nodeName) {
    this.nodeName = nodeName;
  }

  public String getAction() {
    return action;
  }

  public void setAction(String action) {
    this.action = action;
  }

  public Long getOperatorId() {
    return operatorId;
  }

  public void setOperatorId(Long operatorId) {
    this.operatorId = operatorId;
  }

  public String getOperatorName() {
    return operatorName;
  }

  public void setOperatorName(String operatorName) {
    this.operatorName = operatorName;
  }

  public String getComment() {
    return comment;
  }

  public void setComment(String comment) {
    this.comment = comment;
  }

  public Long getTargetUserId() {
    return targetUserId;
  }

  public void setTargetUserId(Long targetUserId) {
    this.targetUserId = targetUserId;
  }

  public String getAttachmentJson() {
    return attachmentJson;
  }

  public void setAttachmentJson(String attachmentJson) {
    this.attachmentJson = attachmentJson;
  }
}
