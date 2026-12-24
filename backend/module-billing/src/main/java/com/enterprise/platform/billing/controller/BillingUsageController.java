package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.UsageReportRequest;
import com.enterprise.platform.billing.dto.BillingDtos.UsageReportResult;
import com.enterprise.platform.billing.dto.BillingDtos.UsageView;
import com.enterprise.platform.billing.service.BillingUsageService;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/billing/usage")
@Tag(
    name = "Billing Usage",
    description = "Usage metering, idempotent reports and quota enforcement")
public class BillingUsageController {

  private final BillingUsageService usageService;

  public BillingUsageController(BillingUsageService usageService) {
    this.usageService = usageService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:usage:list')")
  @Operation(summary = "Page usage records")
  public Result<PageResult<UsageView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) Long subscriptionId,
      @RequestParam(required = false) String metricCode,
      @RequestParam(required = false) String source,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime to) {
    return Result.success(
        usageService.list(page, size, subscriptionId, metricCode, source, from, to));
  }

  @PostMapping("/report")
  @PreAuthorize("hasAuthority('billing:usage:report')")
  @AuditLog(module = "billing", action = "usage-report", resource = "billing_usage")
  @Operation(summary = "Report usage (API/EVENT) with dedupe key and quota policy enforcement")
  public Result<UsageReportResult> report(@Valid @RequestBody UsageReportRequest request) {
    return Result.success(usageService.report(request));
  }
}
