package com.enterprise.platform.kb.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("kb_doc")
public class KbDocEntity extends BaseKbEntity {

  private Long spaceId;
  private Long parentId;
  private String docName;
  private String docType;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String content;

  private String visibility;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String visibleRolesJson;

  private String status;
  private Integer currentVersion;
  private Integer publishedVersion;
  private Integer sortNo;

  public Long getSpaceId() {
    return spaceId;
  }

  public void setSpaceId(Long spaceId) {
    this.spaceId = spaceId;
  }

  public Long getParentId() {
    return parentId;
  }

  public void setParentId(Long parentId) {
    this.parentId = parentId;
  }

  public String getDocName() {
    return docName;
  }

  public void setDocName(String docName) {
    this.docName = docName;
  }

  public String getDocType() {
    return docType;
  }

  public void setDocType(String docType) {
    this.docType = docType;
  }

  public String getContent() {
    return content;
  }

  public void setContent(String content) {
    this.content = content;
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

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public Integer getCurrentVersion() {
    return currentVersion;
  }

  public void setCurrentVersion(Integer currentVersion) {
    this.currentVersion = currentVersion;
  }

  public Integer getPublishedVersion() {
    return publishedVersion;
  }

  public void setPublishedVersion(Integer publishedVersion) {
    this.publishedVersion = publishedVersion;
  }

  public Integer getSortNo() {
    return sortNo;
  }

  public void setSortNo(Integer sortNo) {
    this.sortNo = sortNo;
  }
}
