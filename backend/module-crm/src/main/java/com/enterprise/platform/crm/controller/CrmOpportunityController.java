package com.enterprise.platform.crm.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.crm.dto.CrmDtos.ApprovalSubmitRequest;
import com.enterprise.platform.crm.dto.CrmDtos.ApprovalView;
import com.enterprise.platform.crm.dto.CrmDtos.BoardFilter;
import com.enterprise.platform.crm.dto.CrmDtos.BoardView;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityDetailView;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityFilter;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunitySaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityView;
import com.enterprise.platform.crm.dto.CrmDtos.StageMoveRequest;
import com.enterprise.platform.crm.service.CrmApprovalService;
import com.enterprise.platform.crm.service.CrmOpportunityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/crm/opportunities")
@Tag(
    name = "CRM Opportunities",
    description = "Opportunities: CRUD, kanban board, stage moves, approvals")
public class CrmOpportunityController {

  private final CrmOpportunityService opportunityService;
  private final CrmApprovalService approvalService;

  public CrmOpportunityController(
      CrmOpportunityService opportunityService, CrmApprovalService approvalService) {
    this.opportunityService = opportunityService;
    this.approvalService = approvalService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('crm:opportunity:list')")
  public Result<PageResult<OpportunityView>> list(@ModelAttribute OpportunityFilter filter) {
    return Result.success(opportunityService.list(filter));
  }

  @GetMapping("/board")
  @PreAuthorize("hasAuthority('crm:opportunity:list')")
  @Operation(
      summary = "Kanban data grouped by stage (count + amount sum + cards), data scope applied")
  public Result<BoardView> board(@ModelAttribute BoardFilter filter) {
    return Result.success(opportunityService.board(filter));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:opportunity:list')")
  public Result<OpportunityDetailView> get(@PathVariable long id) {
    return Result.success(opportunityService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('crm:opportunity:create')")
  @AuditLog(module = "crm", action = "opportunity-create", resource = "crm_opportunity")
  public Result<OpportunityView> create(@Valid @RequestBody OpportunitySaveRequest request) {
    return Result.success(opportunityService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:opportunity:update')")
  @AuditLog(module = "crm", action = "opportunity-update", resource = "crm_opportunity")
  public Result<OpportunityView> update(
      @PathVariable long id, @Valid @RequestBody OpportunitySaveRequest request) {
    return Result.success(opportunityService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:opportunity:delete')")
  @AuditLog(module = "crm", action = "opportunity-delete", resource = "crm_opportunity")
  public Result<Void> delete(@PathVariable long id) {
    opportunityService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/stage")
  @PreAuthorize("hasAuthority('crm:opportunity:stage')")
  @AuditLog(
      module = "crm",
      action = "opportunity-stage-move",
      resource = "crm_opportunity_stage_log")
  @Operation(summary = "Drag/drop stage transition with status sync and a stage log row")
  public Result<OpportunityView> moveStage(
      @PathVariable long id, @Valid @RequestBody StageMoveRequest request) {
    return Result.success(opportunityService.moveStage(id, request));
  }

  @GetMapping("/{id}/approvals")
  @PreAuthorize("hasAuthority('crm:opportunity:list')")
  public Result<List<ApprovalView>> approvals(@PathVariable long id) {
    return Result.success(approvalService.listByOpportunity(id));
  }

  @PostMapping("/{id}/approvals")
  @PreAuthorize("hasAuthority('crm:opportunity:approval')")
  @AuditLog(
      module = "crm",
      action = "opportunity-approval-submit",
      resource = "crm_opportunity_approval")
  @Operation(summary = "Start a contract/discount approval workflow (formKey + businessKey)")
  public Result<ApprovalView> submitApproval(
      @PathVariable long id, @Valid @RequestBody ApprovalSubmitRequest request) {
    return Result.success(approvalService.submit(id, request));
  }
}
