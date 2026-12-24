package com.enterprise.platform.open.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("open_app")
public class OpenAppEntity extends BaseOpenEntity {

  private String appName;
  private String appKey;
  private String secretCipher;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String secretPrefix;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String description;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String redirectUris;

  private String scopes;
  private Integer rateLimitPerMinute;
  private String status;
  private Long ownerId;

  public String getAppName() {
    return appName;
  }

  public void setAppName(String appName) {
    this.appName = appName;
  }

  public String getAppKey() {
    return appKey;
  }

  public void setAppKey(String appKey) {
    this.appKey = appKey;
  }

  public String getSecretCipher() {
    return secretCipher;
  }

  public void setSecretCipher(String secretCipher) {
    this.secretCipher = secretCipher;
  }

  public String getSecretPrefix() {
    return secretPrefix;
  }

  public void setSecretPrefix(String secretPrefix) {
    this.secretPrefix = secretPrefix;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getRedirectUris() {
    return redirectUris;
  }

  public void setRedirectUris(String redirectUris) {
    this.redirectUris = redirectUris;
  }

  public String getScopes() {
    return scopes;
  }

  public void setScopes(String scopes) {
    this.scopes = scopes;
  }

  public Integer getRateLimitPerMinute() {
    return rateLimitPerMinute;
  }

  public void setRateLimitPerMinute(Integer rateLimitPerMinute) {
    this.rateLimitPerMinute = rateLimitPerMinute;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public Long getOwnerId() {
    return ownerId;
  }

  public void setOwnerId(Long ownerId) {
    this.ownerId = ownerId;
  }
}
