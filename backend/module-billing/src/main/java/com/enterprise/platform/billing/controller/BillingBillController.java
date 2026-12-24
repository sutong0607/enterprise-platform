package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.BillGenerateRequest;
import com.enterprise.platform.billing.dto.BillingDtos.BillView;
import com.enterprise.platform.billing.dto.BillingDtos.SignedUrlView;
import com.enterprise.platform.billing.service.BillingBillService;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/billing/bills")
@Tag(name = "Billing Bills", description = "Bills: period generation, aggregation, signed download")
public class BillingBillController {

  private final BillingBillService billService;

  public BillingBillController(BillingBillService billService) {
    this.billService = billService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:bill:list')")
  @Operation(summary = "Page bills")
  public Result<PageResult<BillView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Long subscriptionId,
      @RequestParam(required = false) String keyword) {
    return Result.success(billService.list(page, size, status, subscriptionId, keyword));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('billing:bill:list')")
  @Operation(summary = "Bill detail with items")
  public Result<BillView> get(@PathVariable long id) {
    return Result.success(billService.get(id));
  }

  @PostMapping("/generate")
  @PreAuthorize("hasAuthority('billing:bill:generate')")
  @AuditLog(module = "billing", action = "bill-generate", resource = "billing_bill")
  @Operation(summary = "Generate a bill for a completed period, or run the due-period generation")
  public Result<BillView> generate(@RequestBody(required = false) BillGenerateRequest request) {
    return Result.success(billService.generate(request));
  }

  @GetMapping("/{id}/download-url")
  @PreAuthorize("hasAuthority('billing:bill:download')")
  @AuditLog(module = "billing", action = "bill-download-url", resource = "billing_bill")
  @Operation(summary = "Short-lived signed FileStorage URL for the bill artifact")
  public Result<SignedUrlView> downloadUrl(@PathVariable long id) {
    return Result.success(billService.downloadUrl(id));
  }
}
