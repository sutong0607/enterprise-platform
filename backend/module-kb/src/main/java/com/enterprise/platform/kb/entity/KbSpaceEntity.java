package com.enterprise.platform.kb.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("kb_space")
public class KbSpaceEntity extends BaseKbEntity {

  private String spaceName;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String description;

  private String visibility;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String visibleRolesJson;

  private Long ownerId;

  public String getSpaceName() {
    return spaceName;
  }

  public void setSpaceName(String spaceName) {
    this.spaceName = spaceName;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getVisibility() {
    return visibility;
  }

  public void setVisibility(String visibility) {
    this.visibility = visibility;
  }

  public String getVisibleRolesJson() {
    return visibleRolesJson;
  }

  public void setVisibleRolesJson(String visibleRolesJson) {
    this.visibleRolesJson = visibleRolesJson;
  }

  public Long getOwnerId() {
    return ownerId;
  }

  public void setOwnerId(Long ownerId) {
    this.ownerId = ownerId;
  }
}
