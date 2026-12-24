package com.enterprise.platform.open.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("open_webhook")
public class OpenWebhookEntity extends BaseOpenEntity {

  private Long appId;
  private String webhookName;
  private String url;
  private String eventTypes;
  private String secretCipher;
  private String status;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String description;

  public Long getAppId() {
    return appId;
  }

  public void setAppId(Long appId) {
    this.appId = appId;
  }

  public String getWebhookName() {
    return webhookName;
  }

  public void setWebhookName(String webhookName) {
    this.webhookName = webhookName;
  }

  public String getUrl() {
    return url;
  }

  public void setUrl(String url) {
    this.url = url;
  }

  public String getEventTypes() {
    return eventTypes;
  }

  public void setEventTypes(String eventTypes) {
    this.eventTypes = eventTypes;
  }

  public String getSecretCipher() {
    return secretCipher;
  }

  public void setSecretCipher(String secretCipher) {
    this.secretCipher = secretCipher;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }
}
