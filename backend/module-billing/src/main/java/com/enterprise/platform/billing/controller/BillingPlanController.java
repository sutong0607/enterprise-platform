package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.PlanSaveRequest;
import com.enterprise.platform.billing.dto.BillingDtos.PlanView;
import com.enterprise.platform.billing.service.BillingPlanService;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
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
@RequestMapping("/billing/plans")
@Tag(name = "Billing Plans", description = "Billing plans: quotas, price, cycle and currency")
public class BillingPlanController {

  private final BillingPlanService planService;

  public BillingPlanController(BillingPlanService planService) {
    this.planService = planService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:plan:list')")
  @Operation(summary = "Page billing plans")
  public Result<PageResult<PlanView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String status) {
    return Result.success(planService.list(page, size, keyword, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('billing:plan:list')")
  @Operation(summary = "Plan detail with quota items")
  public Result<PlanView> get(@PathVariable long id) {
    return Result.success(planService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('billing:plan:create')")
  @AuditLog(module = "billing", action = "plan-create", resource = "billing_plan")
  @Operation(summary = "Create a plan")
  public Result<PlanView> create(@Valid @RequestBody PlanSaveRequest request) {
    return Result.success(planService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('billing:plan:update')")
  @AuditLog(module = "billing", action = "plan-update", resource = "billing_plan")
  @Operation(summary = "Update a plan (bumps plan_version; subscriptions keep snapshots)")
  public Result<PlanView> update(
      @PathVariable long id, @Valid @RequestBody PlanSaveRequest request) {
    return Result.success(planService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('billing:plan:delete')")
  @AuditLog(module = "billing", action = "plan-delete", resource = "billing_plan")
  @Operation(summary = "Delete a plan when no PENDING/ACTIVE subscription references it")
  public Result<Void> delete(@PathVariable long id) {
    planService.delete(id);
    return Result.success();
  }
}
