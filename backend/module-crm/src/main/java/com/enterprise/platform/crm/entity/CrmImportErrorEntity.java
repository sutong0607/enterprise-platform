package com.enterprise.platform.crm.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("crm_import_error")
public class CrmImportErrorEntity extends BaseCrmEntity {

  private Long jobId;
  private Integer rowNo;
  private String fieldName;
  private String message;
  private String rawRow;

  public Long getJobId() {
    return jobId;
  }

  public void setJobId(Long jobId) {
    this.jobId = jobId;
  }

  public Integer getRowNo() {
    return rowNo;
  }

  public void setRowNo(Integer rowNo) {
    this.rowNo = rowNo;
  }

  public String getFieldName() {
    return fieldName;
  }

  public void setFieldName(String fieldName) {
    this.fieldName = fieldName;
  }

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = message;
  }

  public String getRawRow() {
    return rawRow;
  }

  public void setRawRow(String rawRow) {
    this.rawRow = rawRow;
  }
}
