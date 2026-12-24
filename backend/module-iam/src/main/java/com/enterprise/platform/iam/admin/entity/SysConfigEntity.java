package com.enterprise.platform.iam.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.enterprise.platform.iam.rbac.entity.BaseTenantEntity;

@TableName("sys_config")
public class SysConfigEntity extends BaseTenantEntity {

  private String configKey;
  private String configValue;
  private String configName;
  private Integer isSystem;
  private String remark;

  public String getConfigKey() {
    return configKey;
  }

  public void setConfigKey(String configKey) {
    this.configKey = configKey;
  }

  public String getConfigValue() {
    return configValue;
  }

  public void setConfigValue(String configValue) {
    this.configValue = configValue;
  }

  public String getConfigName() {
    return configName;
  }

  public void setConfigName(String configName) {
    this.configName = configName;
  }

  public Integer getIsSystem() {
    return isSystem;
  }

  public void setIsSystem(Integer isSystem) {
    this.isSystem = isSystem;
  }

  public String getRemark() {
    return remark;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }
}
