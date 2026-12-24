package com.enterprise.platform.open.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("open_oauth_token")
public class OpenOauthTokenEntity extends BaseOpenEntity {

  private Long appId;
  private Long userId;
  private String tokenHash;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String scopes;

  private LocalDateTime expiresAt;
  private Integer revoked;

  public Long getAppId() {
    return appId;
  }

  public void setAppId(Long appId) {
    this.appId = appId;
  }

  public Long getUserId() {
    return userId;
  }

  public void setUserId(Long userId) {
    this.userId = userId;
  }

  public String getTokenHash() {
    return tokenHash;
  }

  public void setTokenHash(String tokenHash) {
    this.tokenHash = tokenHash;
  }

  public String getScopes() {
    return scopes;
  }

  public void setScopes(String scopes) {
    this.scopes = scopes;
  }

  public LocalDateTime getExpiresAt() {
    return expiresAt;
  }

  public void setExpiresAt(LocalDateTime expiresAt) {
    this.expiresAt = expiresAt;
  }

  public Integer getRevoked() {
    return revoked;
  }

  public void setRevoked(Integer revoked) {
    this.revoked = revoked;
  }
}
