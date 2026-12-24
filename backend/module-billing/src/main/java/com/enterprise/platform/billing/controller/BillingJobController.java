package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.BillingJobView;
import com.enterprise.platform.billing.service.BillingJobService;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/billing/jobs")
@Tag(
    name = "Billing Jobs",
    description = "Ensure/read the two billing cycle jobs on the reused JobScheduler")
public class BillingJobController {

  private final BillingJobService jobService;

  public BillingJobController(BillingJobService jobService) {
    this.jobService = jobService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:job:manage')")
  @Operation(summary = "List this tenant's billing jobs")
  public Result<List<BillingJobView>> list() {
    return Result.success(jobService.list());
  }

  @PostMapping("/ensure")
  @PreAuthorize("hasAuthority('billing:job:manage')")
  @AuditLog(module = "billing", action = "job-ensure", resource = "sys_job")
  @Operation(
      summary =
          "Create the billing.subscription.cycle / billing.bill.cycle sys_job rows if missing")
  public Result<List<BillingJobView>> ensure() {
    return Result.success(jobService.ensure());
  }
}
