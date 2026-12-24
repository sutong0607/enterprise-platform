package com.enterprise.platform.crm.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Request/response payloads for the CRM module. Long ids are serialized as strings globally. */
public final class CrmDtos {

  private CrmDtos() {}

  // ------------------------------------------------------------------ customer

  public record CustomerFilter(
      String keyword,
      Long ownerId,
      Long deptId,
      String customerLevel,
      Integer customerType,
      String industry,
      String customerSource,
      Integer status,
      String createdStart,
      String createdEnd,
      String lastContactStart,
      String lastContactEnd,
      String sortBy,
      String sortOrder,
      Integer page,
      Integer size) {}

  public record CustomerSaveRequest(
      @Size(max = 64, message = "客户编号不能超过 64 个字符") String customerNo,
      @NotBlank(message = "客户名称不能为空") @Size(max = 255, message = "客户名称不能超过 255 个字符") String customerName,
      @Size(max = 128, message = "客户简称不能超过 128 个字符") String shortName,
      Integer customerType,
      @Size(max = 64, message = "所属行业不能超过 64 个字符") String industry,
      @Size(max = 16, message = "客户级别不能超过 16 个字符") String customerLevel,
      @Size(max = 64, message = "客户来源不能超过 64 个字符") String customerSource,
      @Size(max = 32, message = "联系电话不能超过 32 个字符") String phone,
      @Email(message = "邮箱格式不正确") @Size(max = 128, message = "邮箱不能超过 128 个字符") String email,
      @Size(max = 255, message = "网站不能超过 255 个字符") String website,
      @Size(max = 500, message = "联系地址不能超过 500 个字符") String address,
      Long ownerId,
      Long deptId,
      Integer status,
      @Size(max = 1000, message = "备注不能超过 1000 个字符") String remark) {}

  public record CustomerView(
      Long id,
      String customerNo,
      String customerName,
      String shortName,
      Integer customerType,
      String industry,
      String customerLevel,
      String customerSource,
      String phone,
      String email,
      String website,
      String address,
      Long ownerId,
      String ownerName,
      Long deptId,
      String deptName,
      Integer status,
      LocalDateTime lastContactAt,
      String remark,
      Long createdBy,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record CustomerDetailView(
      CustomerView customer,
      List<ContactView> contacts,
      List<FollowUpView> followUps,
      List<OpportunityView> opportunities,
      List<TransferView> transfers) {}

  public record CustomerOption(
      Long id, String customerNo, String customerName, Long ownerId, Long deptId) {}

  public record AssignRequest(
      @NotNull(message = "ownerId 不能为空") @Positive(message = "ownerId 必须为正数") Long ownerId,
      Long deptId,
      @Size(max = 255, message = "原因不能超过 255 个字符") String reason) {}

  public record BatchAssignRequest(
      @NotEmpty(message = "ids 不能为空") @Size(max = 500, message = "单次批量最多 500 条") List<Long> ids,
      @NotNull(message = "ownerId 不能为空") @Positive(message = "ownerId 必须为正数") Long ownerId,
      Long deptId,
      @Size(max = 255, message = "原因不能超过 255 个字符") String reason) {}

  public record BatchIdsRequest(
      @NotEmpty(message = "ids 不能为空") @Size(max = 500, message = "单次批量最多 500 条") List<Long> ids) {}

  public record BatchFailure(Long id, String message) {}

  public record BatchResult(int successCount, List<BatchFailure> failures) {}

  public record TransferView(
      Long id,
      Long customerId,
      String transferType,
      Long fromOwnerId,
      String fromOwnerName,
      Long toOwnerId,
      String toOwnerName,
      Long fromDeptId,
      String fromDeptName,
      Long toDeptId,
      String toDeptName,
      String reason,
      Long createdBy,
      String createdByName,
      LocalDateTime createdAt) {}

  // ------------------------------------------------------------------ contact

  public record ContactFilter(
      String keyword, Long customerId, Integer isPrimary, Integer page, Integer size) {}

  public record ContactSaveRequest(
      @NotNull(message = "customerId 不能为空") Long customerId,
      @NotBlank(message = "联系人姓名不能为空") @Size(max = 128, message = "联系人姓名不能超过 128 个字符") String contactName,
      @Size(max = 64, message = "职位不能超过 64 个字符") String title,
      @Size(max = 32, message = "手机号不能超过 32 个字符") String mobile,
      @Email(message = "邮箱格式不正确") @Size(max = 128, message = "邮箱不能超过 128 个字符") String email,
      Integer gender,
      Integer isPrimary,
      @Size(max = 500, message = "备注不能超过 500 个字符") String remark) {}

  public record ContactView(
      Long id,
      Long customerId,
      String customerName,
      String contactName,
      String title,
      String mobile,
      String email,
      Integer gender,
      Integer isPrimary,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  // ------------------------------------------------------------------ opportunity

  public record OpportunityFilter(
      String keyword,
      Long customerId,
      String stage,
      String status,
      Long ownerId,
      Long deptId,
      String expectedCloseStart,
      String expectedCloseEnd,
      BigDecimal amountMin,
      BigDecimal amountMax,
      String createdStart,
      String createdEnd,
      String sortBy,
      String sortOrder,
      Integer page,
      Integer size) {}

  public record OpportunitySaveRequest(
      @NotNull(message = "customerId 不能为空") Long customerId,
      @Size(max = 64, message = "商机编号不能超过 64 个字符") String opportunityNo,
      @NotBlank(message = "商机名称不能为空") @Size(max = 255, message = "商机名称不能超过 255 个字符") String opportunityName,
      Long ownerId,
      @Size(max = 32, message = "阶段不能超过 32 个字符") String stage,
      @DecimalMin(value = "0", message = "预计金额不能为负数") BigDecimal amount,
      @Size(min = 3, max = 3, message = "币种必须为 3 位字母代码") String currency,
      @Min(value = 0, message = "赢单概率必须在 0-100 之间") @Max(value = 100, message = "赢单概率必须在 0-100 之间") Integer winRate,
      String expectedCloseAt,
      @Size(max = 5000, message = "商机描述不能超过 5000 个字符") String description,
      String nextFollowAt,
      @DecimalMin(value = "0", message = "折扣率不能小于 0") @DecimalMax(value = "100", message = "折扣率不能大于 100") BigDecimal discountRate,
      @Size(max = 64, message = "合同编号不能超过 64 个字符") String contractNo,
      @DecimalMin(value = "0", message = "合同金额不能为负数") BigDecimal contractAmount) {}

  public record OpportunityView(
      Long id,
      Long customerId,
      String customerName,
      String opportunityNo,
      String opportunityName,
      Long ownerId,
      String ownerName,
      Long deptId,
      String deptName,
      String stage,
      BigDecimal amount,
      String currency,
      Integer winRate,
      LocalDateTime expectedCloseAt,
      String status,
      String description,
      LocalDateTime nextFollowAt,
      BigDecimal discountRate,
      String contractNo,
      BigDecimal contractAmount,
      String approvalStatus,
      Long approvalInstanceId,
      Long createdBy,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record OpportunityDetailView(
      OpportunityView opportunity,
      List<StageLogView> stageLogs,
      List<ApprovalView> approvals,
      List<FollowUpView> followUps) {}

  public record StageMoveRequest(
      @NotBlank(message = "stage 不能为空") @Size(max = 32) String stage,
      @Size(max = 255, message = "流转说明不能超过 255 个字符") String remark,
      @Min(value = 0, message = "赢单概率必须在 0-100 之间") @Max(value = 100, message = "赢单概率必须在 0-100 之间") Integer winRate,
      String expectedCloseAt) {}

  public record StageLogView(
      Long id,
      Long opportunityId,
      String fromStage,
      String toStage,
      String fromStatus,
      String toStatus,
      String remark,
      Long operatorId,
      String operatorName,
      LocalDateTime createdAt) {}

  public record BoardFilter(
      String keyword,
      Long ownerId,
      Long deptId,
      String status,
      String stage,
      Integer limitPerStage) {}

  public record BoardStageView(
      String stage, long count, BigDecimal amountSum, List<OpportunityView> items) {}

  public record BoardView(List<BoardStageView> stages, long totalCount, BigDecimal totalAmount) {}

  public record ApprovalSubmitRequest(
      @NotBlank(message = "defKey 不能为空") @Size(max = 64) String defKey,
      @NotBlank(message = "formKey 不能为空") @Size(max = 64) String formKey,
      Integer formVersion,
      @DecimalMin(value = "0", message = "折扣率不能小于 0") @DecimalMax(value = "100", message = "折扣率不能大于 100") BigDecimal discountRate,
      @Size(max = 64, message = "合同编号不能超过 64 个字符") String contractNo,
      @DecimalMin(value = "0", message = "合同金额不能为负数") BigDecimal contractAmount,
      @Size(max = 500, message = "申请说明不能超过 500 个字符") String remark,
      Map<String, Object> formData) {}

  public record ApprovalView(
      Long id,
      Long opportunityId,
      Long instanceId,
      String defKey,
      String formKey,
      String businessKey,
      BigDecimal discountRate,
      String contractNo,
      BigDecimal contractAmount,
      String status,
      String remark,
      Long createdBy,
      String createdByName,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  // ------------------------------------------------------------------ follow-up

  public record FollowUpFilter(
      String keyword,
      Long customerId,
      Long opportunityId,
      Long followUserId,
      String followType,
      String createdStart,
      String createdEnd,
      Integer page,
      Integer size) {}

  public record FollowUpSaveRequest(
      @NotNull(message = "customerId 不能为空") Long customerId,
      Long contactId,
      Long opportunityId,
      Long followUserId,
      @Size(max = 32, message = "跟进方式不能超过 32 个字符") String followType,
      @NotBlank(message = "跟进内容不能为空") @Size(max = 5000, message = "跟进内容不能超过 5000 个字符") String content,
      String nextFollowAt,
      @Size(max = 500, message = "跟进结果不能超过 500 个字符") String result) {}

  public record FollowUpView(
      Long id,
      Long customerId,
      String customerName,
      Long contactId,
      String contactName,
      Long opportunityId,
      String opportunityName,
      Long followUserId,
      String followUserName,
      String followType,
      String content,
      LocalDateTime nextFollowAt,
      String result,
      Long createdBy,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  // ------------------------------------------------------------------ async jobs / options

  public record JobView(
      Long id,
      String jobType,
      String status,
      String fileName,
      String resultFileName,
      Integer totalRows,
      Integer processedRows,
      Integer successRows,
      Integer failedRows,
      Integer progress,
      String errorMessage,
      Long createdBy,
      String createdByName,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record ImportErrorView(
      Long id,
      Long jobId,
      Integer rowNo,
      String fieldName,
      String message,
      String rawRow,
      LocalDateTime createdAt) {}

  public record JobFile(byte[] bytes, String fileName, String contentType) {}

  public record UserOption(Long id, String name, Long deptId) {}

  public record DeptOption(Long id, String name, Long parentId) {}

  public record UserDeptOptions(List<UserOption> users, List<DeptOption> depts) {}
}
