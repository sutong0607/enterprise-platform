package com.enterprise.platform.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("report_access_rule")
public class ReportAccessRuleEntity extends BaseReportEntity {

  private Long datasetId;
  private Long roleId;
  private String ruleType;
  private String rowColumn;
  private String filterExpr;
  private String hiddenColumns;

  public Long getDatasetId() {
    return datasetId;
  }

  public void setDatasetId(Long datasetId) {
    this.datasetId = datasetId;
  }

  public Long getRoleId() {
    return roleId;
  }

  public void setRoleId(Long roleId) {
    this.roleId = roleId;
  }

  public String getRuleType() {
    return ruleType;
  }

  public void setRuleType(String ruleType) {
    this.ruleType = ruleType;
  }

  public String getRowColumn() {
    return rowColumn;
  }

  public void setRowColumn(String rowColumn) {
    this.rowColumn = rowColumn;
  }

  public String getFilterExpr() {
    return filterExpr;
  }

  public void setFilterExpr(String filterExpr) {
    this.filterExpr = filterExpr;
  }

  public String getHiddenColumns() {
    return hiddenColumns;
  }

  public void setHiddenColumns(String hiddenColumns) {
    this.hiddenColumns = hiddenColumns;
  }
}
