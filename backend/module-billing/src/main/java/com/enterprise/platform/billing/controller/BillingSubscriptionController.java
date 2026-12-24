package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionCancelRequest;
import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionChangePlanRequest;
import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionCreateRequest;
import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionView;
import com.enterprise.platform.billing.service.BillingSubscriptionService;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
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
@RequestMapping("/billing/subscriptions")
@Tag(
    name = "Billing Subscriptions",
    description = "Tenant subscriptions: open, renew, change, cancel")
public class BillingSubscriptionController {

  private final BillingSubscriptionService subscriptionService;

  public BillingSubscriptionController(BillingSubscriptionService subscriptionService) {
    this.subscriptionService = subscriptionService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:subscription:list')")
  @Operation(summary = "Page subscriptions")
  public Result<PageResult<SubscriptionView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Long planId,
      @RequestParam(required = false) String keyword) {
    return Result.success(subscriptionService.list(page, size, status, planId, keyword));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('billing:subscription:list')")
  @Operation(summary = "Subscription detail with quota snapshots")
  public Result<SubscriptionView> get(@PathVariable long id) {
    return Result.success(subscriptionService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('billing:subscription:create')")
  @AuditLog(module = "billing", action = "subscription-create", resource = "billing_subscription")
  @Operation(summary = "Open a subscription (startAt in the future -> PENDING, otherwise ACTIVE)")
  public Result<SubscriptionView> create(@Valid @RequestBody SubscriptionCreateRequest request) {
    return Result.success(subscriptionService.create(request));
  }

  @PostMapping("/{id}/activate")
  @PreAuthorize("hasAuthority('billing:subscription:update')")
  @AuditLog(module = "billing", action = "subscription-activate", resource = "billing_subscription")
  @Operation(summary = "PENDING -> ACTIVE")
  public Result<SubscriptionView> activate(@PathVariable long id) {
    return Result.success(subscriptionService.activate(id));
  }

  @PostMapping("/{id}/renew")
  @PreAuthorize("hasAuthority('billing:subscription:update')")
  @AuditLog(module = "billing", action = "subscription-renew", resource = "billing_subscription")
  @Operation(summary = "Renew an ACTIVE subscription by one cycle")
  public Result<SubscriptionView> renew(@PathVariable long id) {
    return Result.success(subscriptionService.renew(id));
  }

  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasAuthority('billing:subscription:update')")
  @AuditLog(module = "billing", action = "subscription-cancel", resource = "billing_subscription")
  @Operation(summary = "PENDING/ACTIVE -> CANCELLED")
  public Result<SubscriptionView> cancel(
      @PathVariable long id, @RequestBody(required = false) SubscriptionCancelRequest request) {
    return Result.success(subscriptionService.cancel(id, request));
  }

  @PutMapping("/{id}/plan")
  @PreAuthorize("hasAuthority('billing:subscription:update')")
  @AuditLog(module = "billing", action = "subscription-change", resource = "billing_subscription")
  @Operation(summary = "Change plan: new plan version snapshot and reset quota counters")
  public Result<SubscriptionView> changePlan(
      @PathVariable long id, @Valid @RequestBody SubscriptionChangePlanRequest request) {
    return Result.success(subscriptionService.changePlan(id, request.planId()));
  }
}
