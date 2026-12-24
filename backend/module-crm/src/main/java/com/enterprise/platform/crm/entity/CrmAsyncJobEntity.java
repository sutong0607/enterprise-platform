package com.enterprise.platform.crm.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("crm_async_job")
public class CrmAsyncJobEntity extends BaseCrmEntity {

  private String jobType;
  private String status;
  private String fileName;
  private String resultFileName;
  private Integer totalRows;
  private Integer processedRows;
  private Integer successRows;
  private Integer failedRows;
  private String paramsJson;
  private String errorMessage;

  @TableField(select = false)
  private byte[] fileData;

  public String getJobType() {
    return jobType;
  }

  public void setJobType(String jobType) {
    this.jobType = jobType;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public String getFileName() {
    return fileName;
  }

  public void setFileName(String fileName) {
    this.fileName = fileName;
  }

  public String getResultFileName() {
    return resultFileName;
  }

  public void setResultFileName(String resultFileName) {
    this.resultFileName = resultFileName;
  }

  public Integer getTotalRows() {
    return totalRows;
  }

  public void setTotalRows(Integer totalRows) {
    this.totalRows = totalRows;
  }

  public Integer getProcessedRows() {
    return processedRows;
  }

  public void setProcessedRows(Integer processedRows) {
    this.processedRows = processedRows;
  }

  public Integer getSuccessRows() {
    return successRows;
  }

  public void setSuccessRows(Integer successRows) {
    this.successRows = successRows;
  }

  public Integer getFailedRows() {
    return failedRows;
  }

  public void setFailedRows(Integer failedRows) {
    this.failedRows = failedRows;
  }

  public String getParamsJson() {
    return paramsJson;
  }

  public void setParamsJson(String paramsJson) {
    this.paramsJson = paramsJson;
  }

  public String getErrorMessage() {
    return errorMessage;
  }

  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }

  public byte[] getFileData() {
    return fileData;
  }

  public void setFileData(byte[] fileData) {
    this.fileData = fileData;
  }
}
