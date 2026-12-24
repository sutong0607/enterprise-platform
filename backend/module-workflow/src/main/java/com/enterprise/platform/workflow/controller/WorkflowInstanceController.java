package com.enterprise.platform.workflow.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceDetailView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceStartRequest;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceWithdrawRequest;
import com.enterprise.platform.workflow.service.WorkflowEngineService;
import com.enterprise.platform.workflow.service.WorkflowQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/workflow/instances")
@Tag(name = "Workflow Instances", description = "Start/list/detail/withdraw workflow instances")
public class WorkflowInstanceController {

  private final WorkflowEngineService engineService;
  private final WorkflowQueryService queryService;

  public WorkflowInstanceController(
      WorkflowEngineService engineService, WorkflowQueryService queryService) {
    this.engineService = engineService;
    this.queryService = queryService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('workflow:instance:list')")
  @Operation(
      summary =
          "Page instances with status/startedBy/defKey/time/keyword filters; mine=true means startedBy=current user")
  public Result<PageResult<InstanceView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Long startedBy,
      @RequestParam(required = false) Boolean mine,
      @RequestParam(required = false) String defKey,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String startTime,
      @RequestParam(required = false) String endTime) {
    Long filterStartedBy = Boolean.TRUE.equals(mine) ? TenantContext.getUserId() : startedBy;
    return Result.success(
        queryService.listInstances(
            page, size, status, filterStartedBy, defKey, keyword, startTime, endTime));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('workflow:instance:start')")
  @AuditLog(module = "workflow", action = "instance-start", resource = "wf_instance")
  @Operation(
      summary =
          "Start an instance of the ACTIVE definition; (defKey, businessKey) is unique/idempotent")
  public Result<InstanceDetailView> start(@Valid @RequestBody InstanceStartRequest request) {
    return Result.success(engineService.start(request));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('workflow:instance:list')")
  @Operation(
      summary =
          "Instance detail with definition snapshot, node executions, tasks, action records and timeline data")
  public Result<InstanceDetailView> detail(@PathVariable long id) {
    return Result.success(queryService.detail(id));
  }

  @PostMapping("/{id}/withdraw")
  @PreAuthorize("hasAuthority('workflow:instance:cancel')")
  @AuditLog(module = "workflow", action = "instance-withdraw", resource = "wf_instance")
  @Operation(
      summary =
          "Starter withdraws a RUNNING instance (status CANCELED, pending node/tasks CANCELED)")
  public Result<InstanceDetailView> withdraw(
      @PathVariable long id, @RequestBody(required = false) InstanceWithdrawRequest request) {
    return Result.success(
        engineService.withdrawInstance(id, request == null ? null : request.comment()));
  }
}
