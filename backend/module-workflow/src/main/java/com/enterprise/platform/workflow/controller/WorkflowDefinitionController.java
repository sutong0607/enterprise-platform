package com.enterprise.platform.workflow.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.workflow.dto.WorkflowDtos.DefinitionSaveRequest;
import com.enterprise.platform.workflow.dto.WorkflowDtos.DefinitionView;
import com.enterprise.platform.workflow.service.WorkflowDefinitionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/workflow/definitions")
@Tag(
    name = "Workflow Definitions",
    description = "Workflow definition versions (DRAFT editable, ACTIVE immutable)")
public class WorkflowDefinitionController {

  private final WorkflowDefinitionService definitionService;

  public WorkflowDefinitionController(WorkflowDefinitionService definitionService) {
    this.definitionService = definitionService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('workflow:definition:list')")
  @Operation(
      summary =
          "Page definitions with defKey/keyword/status filters; list rows omit the definition body")
  public Result<PageResult<DefinitionView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String defKey,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String status) {
    return Result.success(definitionService.list(page, size, defKey, keyword, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('workflow:definition:list')")
  public Result<DefinitionView> get(@PathVariable long id) {
    return Result.success(definitionService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('workflow:definition:create')")
  @AuditLog(module = "workflow", action = "definition-create", resource = "wf_def")
  public Result<DefinitionView> create(@Valid @RequestBody DefinitionSaveRequest request) {
    return Result.success(definitionService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('workflow:definition:update')")
  @AuditLog(module = "workflow", action = "definition-update", resource = "wf_def")
  public Result<DefinitionView> update(
      @PathVariable long id, @Valid @RequestBody DefinitionSaveRequest request) {
    return Result.success(definitionService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('workflow:definition:delete')")
  @AuditLog(module = "workflow", action = "definition-delete", resource = "wf_def")
  public Result<Void> delete(@PathVariable long id) {
    definitionService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/publish")
  @PreAuthorize("hasAuthority('workflow:definition:publish')")
  @AuditLog(module = "workflow", action = "definition-publish", resource = "wf_def")
  @Operation(
      summary =
          "Publish a DRAFT: archive the previous ACTIVE of the same defKey and activate this version; immutable afterwards")
  public Result<DefinitionView> publish(@PathVariable long id) {
    return Result.success(definitionService.publish(id));
  }

  @PostMapping("/{id}/disable")
  @PreAuthorize("hasAuthority('workflow:definition:publish')")
  @AuditLog(module = "workflow", action = "definition-disable", resource = "wf_def")
  @Operation(
      summary =
          "Disable the ACTIVE version of a definition (ARCHIVED); existing instances keep their snapshot")
  public Result<DefinitionView> disable(@PathVariable long id) {
    return Result.success(definitionService.disable(id));
  }
}
