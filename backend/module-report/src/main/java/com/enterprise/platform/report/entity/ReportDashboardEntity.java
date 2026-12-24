package com.enterprise.platform.report.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

@TableName("report_dashboard")
public class ReportDashboardEntity extends BaseReportEntity {

  private String dashboardName;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String description;

  private Integer gridCols;
  private String status;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String visibleRolesJson;

  private Integer shareEnabled;
  private String shareToken;
  private Integer refreshSeconds;
  private Integer cacheSeconds;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private LocalDateTime publishedAt;

  public String getDashboardName() {
    return dashboardName;
  }

  public void setDashboardName(String dashboardName) {
    this.dashboardName = dashboardName;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public Integer getGridCols() {
    return gridCols;
  }

  public void setGridCols(Integer gridCols) {
    this.gridCols = gridCols;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getVisibleRolesJson() {
    return visibleRolesJson;
  }

  public void setVisibleRolesJson(String visibleRolesJson) {
    this.visibleRolesJson = visibleRolesJson;
  }

  public Integer getShareEnabled() {
    return shareEnabled;
  }

  public void setShareEnabled(Integer shareEnabled) {
    this.shareEnabled = shareEnabled;
  }

  public String getShareToken() {
    return shareToken;
  }

  public void setShareToken(String shareToken) {
    this.shareToken = shareToken;
  }

  public Integer getRefreshSeconds() {
    return refreshSeconds;
  }

  public void setRefreshSeconds(Integer refreshSeconds) {
    this.refreshSeconds = refreshSeconds;
  }

  public Integer getCacheSeconds() {
    return cacheSeconds;
  }

  public void setCacheSeconds(Integer cacheSeconds) {
    this.cacheSeconds = cacheSeconds;
  }

  public LocalDateTime getPublishedAt() {
    return publishedAt;
  }

  public void setPublishedAt(LocalDateTime publishedAt) {
    this.publishedAt = publishedAt;
  }
}
