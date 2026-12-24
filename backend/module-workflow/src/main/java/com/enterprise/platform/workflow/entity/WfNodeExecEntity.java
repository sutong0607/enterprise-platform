package com.enterprise.platform.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("wf_node_exec")
public class WfNodeExecEntity extends BaseWorkflowEntity {

  private Long instanceId;
  private String nodeKey;
  private String nodeName;
  private String nodeType;
  private Integer visitNo;
  private String status;
  private String approveMode;
  private Integer requiredCount;
  private Integer approveCount;
  private LocalDateTime enteredAt;
  private LocalDateTime finishedAt;
  private LocalDateTime dueAt;
  private String timeoutAction;
  private LocalDateTime remindedAt;
  private LocalDateTime timeoutAt;
  private String branchTarget;

  public Long getInstanceId() {
    return instanceId;
  }

  public void setInstanceId(Long instanceId) {
    this.instanceId = instanceId;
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

  public String getNodeType() {
    return nodeType;
  }

  public void setNodeType(String nodeType) {
    this.nodeType = nodeType;
  }

  public Integer getVisitNo() {
    return visitNo;
  }

  public void setVisitNo(Integer visitNo) {
    this.visitNo = visitNo;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getApproveMode() {
    return approveMode;
  }

  public void setApproveMode(String approveMode) {
    this.approveMode = approveMode;
  }

  public Integer getRequiredCount() {
    return requiredCount;
  }

  public void setRequiredCount(Integer requiredCount) {
    this.requiredCount = requiredCount;
  }

  public Integer getApproveCount() {
    return approveCount;
  }

  public void setApproveCount(Integer approveCount) {
    this.approveCount = approveCount;
  }

  public LocalDateTime getEnteredAt() {
    return enteredAt;
  }

  public void setEnteredAt(LocalDateTime enteredAt) {
    this.enteredAt = enteredAt;
  }

  public LocalDateTime getFinishedAt() {
    return finishedAt;
  }

  public void setFinishedAt(LocalDateTime finishedAt) {
    this.finishedAt = finishedAt;
  }

  public LocalDateTime getDueAt() {
    return dueAt;
  }

  public void setDueAt(LocalDateTime dueAt) {
    this.dueAt = dueAt;
  }

  public String getTimeoutAction() {
    return timeoutAction;
  }

  public void setTimeoutAction(String timeoutAction) {
    this.timeoutAction = timeoutAction;
  }

  public LocalDateTime getRemindedAt() {
    return remindedAt;
  }

  public void setRemindedAt(LocalDateTime remindedAt) {
    this.remindedAt = remindedAt;
  }

  public LocalDateTime getTimeoutAt() {
    return timeoutAt;
  }

  public void setTimeoutAt(LocalDateTime timeoutAt) {
    this.timeoutAt = timeoutAt;
  }

  public String getBranchTarget() {
    return branchTarget;
  }

  public void setBranchTarget(String branchTarget) {
    this.branchTarget = branchTarget;
  }
}
