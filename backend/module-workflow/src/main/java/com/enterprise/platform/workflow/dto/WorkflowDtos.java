package com.enterprise.platform.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Request/response payloads of the Stage 8 workflow engine. */
public final class WorkflowDtos {

  private WorkflowDtos() {}

  public record DefinitionView(
      Long id,
      String defKey,
      String defName,
      Integer defVersion,
      String status,
      Object definition,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record DefinitionSaveRequest(
      @NotBlank(message = "defKey 不能为空") @Pattern(regexp = "^[A-Za-z0-9_-]{1,64}$", message = "defKey 只能包含字母、数字、下划线和中划线（1~64 位）") String defKey,
      @NotBlank(message = "defName 不能为空") @Size(max = 128, message = "defName 不能超过 128 个字符") String defName,
      @NotNull(message = "definition 不能为空") Object definition,
      @Size(max = 500, message = "remark 不能超过 500 个字符") String remark) {}

  public record DefinitionStatusView(Long id, String defKey, Integer defVersion, String status) {}

  public record InstanceStartRequest(
      @NotBlank(message = "defKey 不能为空") @Size(max = 64) String defKey,
      @NotBlank(message = "businessKey 不能为空") @Size(max = 128, message = "businessKey 不能超过 128 个字符") String businessKey,
      @Size(max = 64, message = "businessType 不能超过 64 个字符") String businessType,
      @Size(max = 255, message = "title 不能超过 255 个字符") String title,
      Map<String, Object> formData,
      Map<String, Object> variables,
      @Size(max = 64, message = "formKey 不能超过 64 个字符") String formKey,
      Integer formVersion) {}

  public record InstanceView(
      Long id,
      Long defId,
      String defKey,
      Integer defVersion,
      String businessKey,
      String businessType,
      String title,
      String status,
      String currentNodeKey,
      String currentNodeName,
      Object formData,
      Object variables,
      String formKey,
      Integer formVersion,
      Long formInstanceId,
      Long startedBy,
      String startedByName,
      LocalDateTime startedAt,
      LocalDateTime endedAt,
      LocalDateTime createdAt) {}

  public record NodeExecView(
      Long id,
      String nodeKey,
      String nodeName,
      String nodeType,
      Integer visitNo,
      String status,
      String approveMode,
      Integer requiredCount,
      Integer approveCount,
      LocalDateTime enteredAt,
      LocalDateTime finishedAt,
      LocalDateTime dueAt,
      String timeoutAction,
      LocalDateTime remindedAt,
      LocalDateTime timeoutAt,
      String branchTarget) {}

  public record TaskView(
      Long id,
      Long instanceId,
      Long nodeExecId,
      String nodeKey,
      String nodeName,
      String taskName,
      Long assigneeId,
      String assigneeName,
      String assigneeType,
      String approveMode,
      Integer approveCount,
      Integer requiredCount,
      String status,
      LocalDateTime dueAt,
      LocalDateTime finishedAt,
      LocalDateTime createdAt,
      String instanceTitle,
      String instanceStatus,
      String instanceBusinessKey,
      String defKey) {}

  public record TaskRecordView(
      Long id,
      Long instanceId,
      Long taskId,
      String nodeKey,
      String nodeName,
      String action,
      Long operatorId,
      String operatorName,
      String comment,
      Long targetUserId,
      LocalDateTime createdAt) {}

  public record InstanceDetailView(
      InstanceView instance,
      Object definition,
      List<NodeExecView> nodes,
      List<TaskView> tasks,
      List<TaskRecordView> records,
      Object formSchema,
      Object formLayout) {}

  public record TaskCountsView(long todo, long done) {}

  public record TaskActionRequest(
      @Size(max = 1000, message = "comment 不能超过 1000 个字符") String comment) {}

  public record TaskTargetRequest(
      @NotNull(message = "targetUserId 不能为空") Long targetUserId,
      @Size(max = 1000, message = "comment 不能超过 1000 个字符") String comment) {}

  public record InstanceWithdrawRequest(@Size(max = 1000) String comment) {}

  public record TaskFormDataRequest(
      @NotNull(message = "formData 不能为空") Map<String, Object> formData) {}
}
