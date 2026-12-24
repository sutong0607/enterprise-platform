package com.enterprise.platform.iam.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.enterprise.platform.iam.rbac.entity.BaseTenantEntity;

@TableName("sys_login_log")
public class SysLoginLogEntity extends BaseTenantEntity {

  private Long userId;
  private String username;
  private String loginType;
  private Integer success;
  private String ip;
  private String userAgent;
  private String message;

  public Long getUserId() {
    return userId;
  }

  public void setUserId(Long userId) {
    this.userId = userId;
  }

  public String getUsername() {
    return username;
  }

  public void setUsername(String username) {
    this.username = username;
  }

  public String getLoginType() {
    return loginType;
  }

  public void setLoginType(String loginType) {
    this.loginType = loginType;
  }

  public Integer getSuccess() {
    return success;
  }

  public void setSuccess(Integer success) {
    this.success = success;
  }

  public String getIp() {
    return ip;
  }

  public void setIp(String ip) {
    this.ip = ip;
  }

  public String getUserAgent() {
    return userAgent;
  }

  public void setUserAgent(String userAgent) {
    this.userAgent = userAgent;
  }

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = message;
  }
}
