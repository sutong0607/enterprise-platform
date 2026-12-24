package com.enterprise.platform.crm.service;

import com.enterprise.platform.crm.dto.CrmDtos.ApprovalView;
import com.enterprise.platform.crm.dto.CrmDtos.ContactView;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerView;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpView;
import com.enterprise.platform.crm.dto.CrmDtos.ImportErrorView;
import com.enterprise.platform.crm.dto.CrmDtos.JobView;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityView;
import com.enterprise.platform.crm.dto.CrmDtos.StageLogView;
import com.enterprise.platform.crm.dto.CrmDtos.TransferView;
import com.enterprise.platform.crm.entity.CrmAsyncJobEntity;
import com.enterprise.platform.crm.entity.CrmContactEntity;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.entity.CrmCustomerTransferEntity;
import com.enterprise.platform.crm.entity.CrmFollowUpEntity;
import com.enterprise.platform.crm.entity.CrmImportErrorEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityApprovalEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityStageLogEntity;

/** Entity → view conversions (name enrichment is resolved by the callers via batch lookups). */
public final class CrmViews {

  private CrmViews() {}

  public static CustomerView customer(CrmCustomerEntity e, String ownerName, String deptName) {
    return new CustomerView(
        e.getId(),
        e.getCustomerNo(),
        e.getCustomerName(),
        e.getShortName(),
        e.getCustomerType(),
        e.getIndustry(),
        e.getCustomerLevel(),
        e.getCustomerSource(),
        e.getPhone(),
        e.getEmail(),
        e.getWebsite(),
        e.getAddress(),
        e.getOwnerId(),
        ownerName,
        e.getDeptId(),
        deptName,
        e.getStatus(),
        e.getLastContactAt(),
        e.getRemark(),
        e.getCreatedBy(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static ContactView contact(CrmContactEntity e, String customerName) {
    return new ContactView(
        e.getId(),
        e.getCustomerId(),
        customerName,
        e.getContactName(),
        e.getTitle(),
        e.getMobile(),
        e.getEmail(),
        e.getGender(),
        e.getIsPrimary(),
        e.getRemark(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static OpportunityView opportunity(
      CrmOpportunityEntity e, String customerName, String ownerName, String deptName) {
    return new OpportunityView(
        e.getId(),
        e.getCustomerId(),
        customerName,
        e.getOpportunityNo(),
        e.getOpportunityName(),
        e.getOwnerId(),
        ownerName,
        e.getDeptId(),
        deptName,
        e.getStage(),
        e.getAmount(),
        e.getCurrency(),
        e.getWinRate(),
        e.getExpectedCloseAt(),
        e.getStatus(),
        e.getDescription(),
        e.getNextFollowAt(),
        e.getDiscountRate(),
        e.getContractNo(),
        e.getContractAmount(),
        e.getApprovalStatus(),
        e.getApprovalInstanceId(),
        e.getCreatedBy(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static FollowUpView followUp(
      CrmFollowUpEntity e,
      String customerName,
      String contactName,
      String opportunityName,
      String followUserName) {
    return new FollowUpView(
        e.getId(),
        e.getCustomerId(),
        customerName,
        e.getContactId(),
        contactName,
        e.getOpportunityId(),
        opportunityName,
        e.getFollowUserId(),
        followUserName,
        e.getFollowType(),
        e.getContent(),
        e.getNextFollowAt(),
        e.getResult(),
        e.getCreatedBy(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static TransferView transfer(
      CrmCustomerTransferEntity e,
      String fromOwnerName,
      String toOwnerName,
      String fromDeptName,
      String toDeptName,
      String createdByName) {
    return new TransferView(
        e.getId(),
        e.getCustomerId(),
        e.getTransferType(),
        e.getFromOwnerId(),
        fromOwnerName,
        e.getToOwnerId(),
        toOwnerName,
        e.getFromDeptId(),
        fromDeptName,
        e.getToDeptId(),
        toDeptName,
        e.getReason(),
        e.getCreatedBy(),
        createdByName,
        e.getCreatedAt());
  }

  public static StageLogView stageLog(CrmOpportunityStageLogEntity e, String operatorName) {
    return new StageLogView(
        e.getId(),
        e.getOpportunityId(),
        e.getFromStage(),
        e.getToStage(),
        e.getFromStatus(),
        e.getToStatus(),
        e.getRemark(),
        e.getOperatorId(),
        operatorName,
        e.getCreatedAt());
  }

  public static ApprovalView approval(CrmOpportunityApprovalEntity e, String createdByName) {
    return new ApprovalView(
        e.getId(),
        e.getOpportunityId(),
        e.getInstanceId(),
        e.getDefKey(),
        e.getFormKey(),
        e.getBusinessKey(),
        e.getDiscountRate(),
        e.getContractNo(),
        e.getContractAmount(),
        e.getStatus(),
        e.getRemark(),
        e.getCreatedBy(),
        createdByName,
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static JobView job(CrmAsyncJobEntity e, String createdByName) {
    int total = nz(e.getTotalRows());
    int processed = nz(e.getProcessedRows());
    int progress;
    if ("SUCCESS".equals(e.getStatus())) {
      progress = 100;
    } else if (total <= 0) {
      progress = 0;
    } else {
      progress = Math.min(100, (int) (processed * 100L / total));
    }
    return new JobView(
        e.getId(),
        e.getJobType(),
        e.getStatus(),
        e.getFileName(),
        e.getResultFileName(),
        total,
        processed,
        nz(e.getSuccessRows()),
        nz(e.getFailedRows()),
        progress,
        e.getErrorMessage(),
        e.getCreatedBy(),
        createdByName,
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static ImportErrorView importError(CrmImportErrorEntity e) {
    return new ImportErrorView(
        e.getId(),
        e.getJobId(),
        e.getRowNo(),
        e.getFieldName(),
        e.getMessage(),
        e.getRawRow(),
        e.getCreatedAt());
  }

  private static int nz(Integer value) {
    return value == null ? 0 : value;
  }
}
