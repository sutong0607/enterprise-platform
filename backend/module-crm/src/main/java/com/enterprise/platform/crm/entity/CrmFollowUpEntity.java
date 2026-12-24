package com.enterprise.platform.crm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("crm_follow_up")
public class CrmFollowUpEntity extends BaseCrmEntity {

  private Long customerId;
  private Long contactId;
  private Long opportunityId;
  private Long followUserId;
  private String followType;
  private String content;
  private LocalDateTime nextFollowAt;
  private String result;

  public Long getCustomerId() {
    return customerId;
  }

  public void setCustomerId(Long customerId) {
    this.customerId = customerId;
  }

  public Long getContactId() {
    return contactId;
  }

  public void setContactId(Long contactId) {
    this.contactId = contactId;
  }

  public Long getOpportunityId() {
    return opportunityId;
  }

  public void setOpportunityId(Long opportunityId) {
    this.opportunityId = opportunityId;
  }

  public Long getFollowUserId() {
    return followUserId;
  }

  public void setFollowUserId(Long followUserId) {
    this.followUserId = followUserId;
  }

  public String getFollowType() {
    return followType;
  }

  public void setFollowType(String followType) {
    this.followType = followType;
  }

  public String getContent() {
    return content;
  }

  public void setContent(String content) {
    this.content = content;
  }

  public LocalDateTime getNextFollowAt() {
    return nextFollowAt;
  }

  public void setNextFollowAt(LocalDateTime nextFollowAt) {
    this.nextFollowAt = nextFollowAt;
  }

  public String getResult() {
    return result;
  }

  public void setResult(String result) {
    this.result = result;
  }
}
