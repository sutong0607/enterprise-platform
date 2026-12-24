package com.enterprise.platform.message.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_notification_preference")
public class SysNotificationPreferenceEntity extends BaseMessageEntity {

  private Long userId;
  private String notificationType;
  private String channel;
  private Integer enabled;

  public Long getUserId() {
    return userId;
  }

  public void setUserId(Long userId) {
    this.userId = userId;
  }

  public String getNotificationType() {
    return notificationType;
  }

  public void setNotificationType(String notificationType) {
    this.notificationType = notificationType;
  }

  public String getChannel() {
    return channel;
  }

  public void setChannel(String channel) {
    this.channel = channel;
  }

  public Integer getEnabled() {
    return enabled;
  }

  public void setEnabled(Integer enabled) {
    this.enabled = enabled;
  }
}
