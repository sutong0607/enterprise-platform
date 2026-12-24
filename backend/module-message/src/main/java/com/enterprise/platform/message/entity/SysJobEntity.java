package com.enterprise.platform.message.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("sys_job")
public class SysJobEntity extends BaseMessageEntity {

  private String jobName;
  private String jobGroup;
  private String invokeTarget;
  private String cronExpression;
  private String misfirePolicy;
  private Integer concurrentFlag;
  private Integer status;

  /** Always written on update so disabling a job clears next_run_at. */
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private LocalDateTime nextRunAt;

  private LocalDateTime lastRunAt;
  private Integer retryCount;
  private Integer retryIntervalSeconds;
  private String remark;

  public String getJobName() {
    return jobName;
  }

  public void setJobName(String jobName) {
    this.jobName = jobName;
  }

  public String getJobGroup() {
    return jobGroup;
  }

  public void setJobGroup(String jobGroup) {
    this.jobGroup = jobGroup;
  }

  public String getInvokeTarget() {
    return invokeTarget;
  }

  public void setInvokeTarget(String invokeTarget) {
    this.invokeTarget = invokeTarget;
  }

  public String getCronExpression() {
    return cronExpression;
  }

  public void setCronExpression(String cronExpression) {
    this.cronExpression = cronExpression;
  }

  public String getMisfirePolicy() {
    return misfirePolicy;
  }

  public void setMisfirePolicy(String misfirePolicy) {
    this.misfirePolicy = misfirePolicy;
  }

  public Integer getConcurrentFlag() {
    return concurrentFlag;
  }

  public void setConcurrentFlag(Integer concurrentFlag) {
    this.concurrentFlag = concurrentFlag;
  }

  public Integer getStatus() {
    return status;
  }

  public void setStatus(Integer status) {
    this.status = status;
  }

  public LocalDateTime getNextRunAt() {
    return nextRunAt;
  }

  public void setNextRunAt(LocalDateTime nextRunAt) {
    this.nextRunAt = nextRunAt;
  }

  public LocalDateTime getLastRunAt() {
    return lastRunAt;
  }

  public void setLastRunAt(LocalDateTime lastRunAt) {
    this.lastRunAt = lastRunAt;
  }

  public Integer getRetryCount() {
    return retryCount;
  }

  public void setRetryCount(Integer retryCount) {
    this.retryCount = retryCount;
  }

  public Integer getRetryIntervalSeconds() {
    return retryIntervalSeconds;
  }

  public void setRetryIntervalSeconds(Integer retryIntervalSeconds) {
    this.retryIntervalSeconds = retryIntervalSeconds;
  }

  public String getRemark() {
    return remark;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
