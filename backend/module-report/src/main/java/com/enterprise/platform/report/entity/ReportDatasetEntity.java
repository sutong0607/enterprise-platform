package com.enterprise.platform.report.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("report_dataset")
public class ReportDatasetEntity extends BaseReportEntity {

  private String datasetName;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String description;

  private String sqlTemplate;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String paramsJson;

  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String fieldsJson;

  private Integer timeoutSeconds;
  private Integer maxRows;
  private Integer cacheSeconds;

  public String getDatasetName() {
    return datasetName;
  }

  public void setDatasetName(String datasetName) {
    this.datasetName = datasetName;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getSqlTemplate() {
    return sqlTemplate;
  }

  public void setSqlTemplate(String sqlTemplate) {
    this.sqlTemplate = sqlTemplate;
  }

  public String getParamsJson() {
    return paramsJson;
  }

  public void setParamsJson(String paramsJson) {
    this.paramsJson = paramsJson;
  }

  public String getFieldsJson() {
    return fieldsJson;
  }

  public void setFieldsJson(String fieldsJson) {
    this.fieldsJson = fieldsJson;
  }

  public Integer getTimeoutSeconds() {
    return timeoutSeconds;
  }

  public void setTimeoutSeconds(Integer timeoutSeconds) {
    this.timeoutSeconds = timeoutSeconds;
  }

  public Integer getMaxRows() {
    return maxRows;
  }

  public void setMaxRows(Integer maxRows) {
    this.maxRows = maxRows;
  }

  public Integer getCacheSeconds() {
    return cacheSeconds;
  }

  public void setCacheSeconds(Integer cacheSeconds) {
    this.cacheSeconds = cacheSeconds;
  }
}
