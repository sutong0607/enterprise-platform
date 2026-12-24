package com.enterprise.platform.report.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.report.dto.ReportDtos.RunResult;
import com.enterprise.platform.report.dto.ReportDtos.SnapshotView;
import com.enterprise.platform.report.dto.ReportDtos.SubscriptionSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.SubscriptionView;
import com.enterprise.platform.report.service.ReportSubscriptionService;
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
@RequestMapping("/report/subscriptions")
@Tag(
    name = "Report Subscriptions",
    description = "Scheduled report subscriptions via sys_job + notification centre")
public class ReportSubscriptionController {

  private final ReportSubscriptionService subscriptionService;

  public ReportSubscriptionController(ReportSubscriptionService subscriptionService) {
    this.subscriptionService = subscriptionService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('rpt:subscription:list')")
  @Operation(summary = "Page report subscriptions")
  public Result<PageResult<SubscriptionView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String targetType,
      @RequestParam(required = false) Integer enabled) {
    return Result.success(subscriptionService.list(page, size, keyword, targetType, enabled));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:subscription:list')")
  @Operation(summary = "Subscription detail")
  public Result<SubscriptionView> get(@PathVariable long id) {
    return Result.success(subscriptionService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('rpt:subscription:create')")
  @AuditLog(module = "report", action = "subscription-create", resource = "report_subscription")
  @Operation(summary = "Create a subscription (creates its sys_job row through JobService)")
  public Result<SubscriptionView> create(@Valid @RequestBody SubscriptionSaveRequest request) {
    return Result.success(subscriptionService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:subscription:update')")
  @AuditLog(module = "report", action = "subscription-update", resource = "report_subscription")
  @Operation(summary = "Update a subscription and its sys_job cron/status")
  public Result<SubscriptionView> update(
      @PathVariable long id, @Valid @RequestBody SubscriptionSaveRequest request) {
    return Result.success(subscriptionService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:subscription:delete')")
  @AuditLog(module = "report", action = "subscription-delete", resource = "report_subscription")
  @Operation(summary = "Delete a subscription and its sys_job row")
  public Result<Void> delete(@PathVariable long id) {
    subscriptionService.delete(id);
    return Result.success();
  }

  @GetMapping("/{id}/runs")
  @PreAuthorize("hasAuthority('rpt:subscription:list')")
  @Operation(summary = "Snapshot/run history of a subscription")
  public Result<PageResult<SnapshotView>> runs(
      @PathVariable long id,
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size) {
    return Result.success(subscriptionService.runs(id, page, size));
  }

  @PostMapping("/{id}/run")
  @PreAuthorize("hasAuthority('rpt:subscription:run')")
  @AuditLog(module = "report", action = "subscription-run", resource = "report_subscription")
  @Operation(summary = "Run a subscription now via the existing JobService (writes sys_job_log)")
  public Result<RunResult> run(@PathVariable long id) {
    return Result.success(subscriptionService.runNow(id));
  }
}
