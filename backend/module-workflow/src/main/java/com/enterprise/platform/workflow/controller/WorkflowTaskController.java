package com.enterprise.platform.workflow.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceDetailView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskActionRequest;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskCountsView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskFormDataRequest;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskTargetRequest;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskView;
import com.enterprise.platform.workflow.service.WorkflowEngineService;
import com.enterprise.platform.workflow.service.WorkflowQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/workflow/tasks")
@Tag(name = "Workflow Tasks", description = "Todo/done tasks, counts and approval actions")
public class WorkflowTaskController {

  private final WorkflowEngineService engineService;
  private final WorkflowQueryService queryService;

  public WorkflowTaskController(
      WorkflowEngineService engineService, WorkflowQueryService queryService) {
    this.engineService = engineService;
    this.queryService = queryService;
  }

  @GetMapping("/todo")
  @PreAuthorize("hasAuthority('workflow:task:list')")
  @Operation(
      summary = "My pending tasks on RUNNING instances (paged, keyword on title/businessKey/node)")
  public Result<PageResult<TaskView>> todo(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword) {
    return Result.success(queryService.todo(page, size, keyword));
  }

  @GetMapping("/done")
  @PreAuthorize("hasAuthority('workflow:task:list')")
  @Operation(summary = "My handled tasks (APPROVED/REJECTED/TRANSFERRED, paged)")
  public Result<PageResult<TaskView>> done(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword) {
    return Result.success(queryService.done(page, size, keyword));
  }

  @GetMapping("/counts")
  @PreAuthorize("hasAuthority('workflow:task:list')")
  public Result<TaskCountsView> counts() {
    return Result.success(queryService.counts());
  }

  @PostMapping("/{id}/approve")
  @PreAuthorize("hasAuthority('workflow:task:approve')")
  @AuditLog(module = "workflow", action = "task-approve", resource = "wf_task")
  @Operation(
      summary =
          "Approve a PENDING task (conditional update + instance lock; ALL node needs all approvals, ANY one)")
  public Result<InstanceDetailView> approve(
      @PathVariable long id, @RequestBody(required = false) TaskActionRequest request) {
    return Result.success(engineService.approve(id, request == null ? null : request.comment()));
  }

  @PostMapping("/{id}/reject")
  @PreAuthorize("hasAuthority('workflow:task:reject')")
  @AuditLog(module = "workflow", action = "task-reject", resource = "wf_task")
  @Operation(
      summary =
          "Reject a PENDING task; policy TO_STARTER ends instance REJECTED, TO_PREVIOUS re-opens the previous approval node")
  public Result<InstanceDetailView> reject(
      @PathVariable long id, @RequestBody(required = false) TaskActionRequest request) {
    return Result.success(engineService.reject(id, request == null ? null : request.comment()));
  }

  @PostMapping("/{id}/transfer")
  @PreAuthorize("hasAuthority('workflow:task:transfer')")
  @AuditLog(module = "workflow", action = "task-transfer", resource = "wf_task")
  @Operation(
      summary =
          "Transfer my task to another active user: old task TRANSFERRED, new PENDING task for target in same node")
  public Result<InstanceDetailView> transfer(
      @PathVariable long id, @Valid @RequestBody TaskTargetRequest request) {
    return Result.success(engineService.transfer(id, request.targetUserId(), request.comment()));
  }

  @PostMapping("/{id}/add-sign")
  @PreAuthorize("hasAuthority('workflow:task:addsign')")
  @AuditLog(module = "workflow", action = "task-add-sign", resource = "wf_task")
  @Operation(
      summary =
          "后加签: approve my task and add a mandatory ADD_SIGN task for target in the same node")
  public Result<InstanceDetailView> addSign(
      @PathVariable long id, @Valid @RequestBody TaskTargetRequest request) {
    return Result.success(engineService.addSign(id, request.targetUserId(), request.comment()));
  }

  @PostMapping("/{id}/withdraw")
  @PreAuthorize("hasAuthority('workflow:task:withdraw')")
  @AuditLog(module = "workflow", action = "task-withdraw", resource = "wf_task")
  @Operation(
      summary =
          "Starter withdraws the instance of this task (CANCELED); only the starter can withdraw")
  public Result<InstanceDetailView> withdraw(
      @PathVariable long id, @RequestBody(required = false) TaskActionRequest request) {
    return Result.success(
        engineService.withdrawTask(id, request == null ? null : request.comment()));
  }

  @PutMapping("/{id}/form-data")
  @PreAuthorize("hasAuthority('workflow:task:editform')")
  @AuditLog(module = "workflow", action = "task-edit-form", resource = "wf_task")
  @Operation(
      summary =
          "Edit bound form data from my PENDING task; only when the recorded form version has settings.taskEditable=true; revalidated against that version")
  public Result<InstanceDetailView> updateFormData(
      @PathVariable long id, @Valid @RequestBody TaskFormDataRequest request) {
    return Result.success(engineService.updateTaskFormData(id, request.formData()));
  }
}
