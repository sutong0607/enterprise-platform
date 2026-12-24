package com.enterprise.platform.open.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("open_webhook_delivery")
public class OpenWebhookDeliveryEntity extends BaseOpenEntity {

  private Long webhookId;
  private String eventId;
  private String eventType;
  private String payloadJson;
  private String status;
  private Integer attempts;
  private Integer maxAttempts;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private LocalDateTime nextRetryAt;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private Integer lastHttpStatus;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String lastError;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String responseBody;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private LocalDateTime deliveredAt;

  public Long getWebhookId() {
    return webhookId;
  }

  public void setWebhookId(Long webhookId) {
    this.webhookId = webhookId;
  }

  public String getEventId() {
    return eventId;
  }

  public void setEventId(String eventId) {
    this.eventId = eventId;
  }

  public String getEventType() {
    return eventType;
  }

  public void setEventType(String eventType) {
    this.eventType = eventType;
  }

  public String getPayloadJson() {
    return payloadJson;
  }

  public void setPayloadJson(String payloadJson) {
    this.payloadJson = payloadJson;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public Integer getAttempts() {
    return attempts;
  }

  public void setAttempts(Integer attempts) {
    this.attempts = attempts;
  }

  public Integer getMaxAttempts() {
    return maxAttempts;
  }

  public void setMaxAttempts(Integer maxAttempts) {
    this.maxAttempts = maxAttempts;
  }

  public LocalDateTime getNextRetryAt() {
    return nextRetryAt;
  }

  public void setNextRetryAt(LocalDateTime nextRetryAt) {
    this.nextRetryAt = nextRetryAt;
  }

  public Integer getLastHttpStatus() {
    return lastHttpStatus;
  }

  public void setLastHttpStatus(Integer lastHttpStatus) {
    this.lastHttpStatus = lastHttpStatus;
  }

  public String getLastError() {
    return lastError;
  }

  public void setLastError(String lastError) {
    this.lastError = lastError;
  }

  public String getResponseBody() {
    return responseBody;
  }

  public void setResponseBody(String responseBody) {
    this.responseBody = responseBody;
  }

  public LocalDateTime getDeliveredAt() {
    return deliveredAt;
  }

  public void setDeliveredAt(LocalDateTime deliveredAt) {
    this.deliveredAt = deliveredAt;
  }
}
