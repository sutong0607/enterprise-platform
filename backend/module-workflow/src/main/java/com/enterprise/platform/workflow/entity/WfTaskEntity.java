package com.enterprise.platform.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("wf_task")
public class WfTaskEntity extends BaseWorkflowEntity {

  private Long instanceId;
  private Long nodeExecId;
  private Long defId;
  private String nodeKey;
  private String nodeName;
  private String taskName;
  private Long assigneeId;
  private String assigneeType;
  private String candidateJson;
  private String approveMode;
  private Integer approveCount;
  private Integer requiredCount;
  private String status;
  private LocalDateTime dueAt;
  private LocalDateTime finishedAt;

  public Long getInstanceId() {
    return instanceId;
  }

  public void setInstanceId(Long instanceId) {
    this.instanceId = instanceId;
  }

  public Long getNodeExecId() {
    return nodeExecId;
  }

  public void setNodeExecId(Long nodeExecId) {
    this.nodeExecId = nodeExecId;
  }

  public Long getDefId() {
    return defId;
  }

  public void setDefId(Long defId) {
    this.defId = defId;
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

  public String getTaskName() {
    return taskName;
  }

  public void setTaskName(String taskName) {
    this.taskName = taskName;
  }

  public Long getAssigneeId() {
    return assigneeId;
  }

  public void setAssigneeId(Long assigneeId) {
    this.assigneeId = assigneeId;
  }

  public String getAssigneeType() {
    return assigneeType;
  }

  public void setAssigneeType(String assigneeType) {
    this.assigneeType = assigneeType;
  }

  public String getCandidateJson() {
    return candidateJson;
  }

  public void setCandidateJson(String candidateJson) {
    this.candidateJson = candidateJson;
  }

  public String getApproveMode() {
    return approveMode;
  }

  public void setApproveMode(String approveMode) {
    this.approveMode = approveMode;
  }

  public Integer getApproveCount() {
    return approveCount;
  }

  public void setApproveCount(Integer approveCount) {
    this.approveCount = approveCount;
  }

  public Integer getRequiredCount() {
    return requiredCount;
  }

  public void setRequiredCount(Integer requiredCount) {
    this.requiredCount = requiredCount;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public LocalDateTime getDueAt() {
    return dueAt;
  }

  public void setDueAt(LocalDateTime dueAt) {
    this.dueAt = dueAt;
  }

  public LocalDateTime getFinishedAt() {
    return finishedAt;
  }

  public void setFinishedAt(LocalDateTime finishedAt) {
    this.finishedAt = finishedAt;
  }
}
