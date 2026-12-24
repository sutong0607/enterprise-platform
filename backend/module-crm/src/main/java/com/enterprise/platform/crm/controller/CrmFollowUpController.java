package com.enterprise.platform.crm.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpFilter;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpSaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpView;
import com.enterprise.platform.crm.service.CrmFollowUpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/crm/followups")
@Tag(name = "CRM Follow-ups", description = "Follow-up records and the customer timeline")
public class CrmFollowUpController {

  private final CrmFollowUpService followUpService;

  public CrmFollowUpController(CrmFollowUpService followUpService) {
    this.followUpService = followUpService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('crm:followup:list')")
  public Result<PageResult<FollowUpView>> list(@ModelAttribute FollowUpFilter filter) {
    return Result.success(followUpService.list(filter));
  }

  @GetMapping("/timeline")
  @PreAuthorize("hasAuthority('crm:followup:list')")
  @Operation(summary = "Customer follow-up timeline, newest first, paged")
  public Result<PageResult<FollowUpView>> timeline(
      @RequestParam long customerId,
      @RequestParam(defaultValue = "1") Integer page,
      @RequestParam(defaultValue = "10") Integer size) {
    return Result.success(followUpService.timeline(customerId, page, size));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:followup:list')")
  public Result<FollowUpView> get(@PathVariable long id) {
    return Result.success(followUpService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('crm:followup:create')")
  @AuditLog(module = "crm", action = "followup-create", resource = "crm_follow_up")
  public Result<FollowUpView> create(@Valid @RequestBody FollowUpSaveRequest request) {
    return Result.success(followUpService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:followup:update')")
  @AuditLog(module = "crm", action = "followup-update", resource = "crm_follow_up")
  public Result<FollowUpView> update(
      @PathVariable long id, @Valid @RequestBody FollowUpSaveRequest request) {
    return Result.success(followUpService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:followup:delete')")
  @AuditLog(module = "crm", action = "followup-delete", resource = "crm_follow_up")
  public Result<Void> delete(@PathVariable long id) {
    followUpService.delete(id);
    return Result.success();
  }
}
