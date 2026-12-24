package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.InvoiceApplyRequest;
import com.enterprise.platform.billing.dto.BillingDtos.InvoiceDecisionRequest;
import com.enterprise.platform.billing.dto.BillingDtos.InvoiceView;
import com.enterprise.platform.billing.dto.BillingDtos.SignedUrlView;
import com.enterprise.platform.billing.service.BillingInvoiceService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/billing/invoices")
@Tag(
    name = "Billing Invoices",
    description = "Invoice apply -> issue / reject / cancel, signed PDF download")
public class BillingInvoiceController {

  private final BillingInvoiceService invoiceService;

  public BillingInvoiceController(BillingInvoiceService invoiceService) {
    this.invoiceService = invoiceService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:invoice:list')")
  @Operation(summary = "Page invoices")
  public Result<PageResult<InvoiceView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Long billId,
      @RequestParam(required = false) String keyword) {
    return Result.success(invoiceService.list(page, size, status, billId, keyword));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('billing:invoice:list')")
  @Operation(summary = "Invoice detail")
  public Result<InvoiceView> get(@PathVariable long id) {
    return Result.success(invoiceService.get(id));
  }

  @PostMapping("/apply")
  @PreAuthorize("hasAuthority('billing:invoice:apply')")
  @AuditLog(module = "billing", action = "invoice-apply", resource = "billing_invoice")
  @Operation(summary = "Apply for an invoice for a bill")
  public Result<InvoiceView> apply(@Valid @RequestBody InvoiceApplyRequest request) {
    return Result.success(invoiceService.apply(request));
  }

  @PostMapping("/{id}/issue")
  @PreAuthorize("hasAuthority('billing:invoice:issue')")
  @AuditLog(module = "billing", action = "invoice-issue", resource = "billing_invoice")
  @Operation(summary = "APPLIED -> ISSUED: generate the PDF artifact into FileStorage")
  public Result<InvoiceView> issue(@PathVariable long id) {
    return Result.success(invoiceService.issue(id));
  }

  @PostMapping("/{id}/reject")
  @PreAuthorize("hasAuthority('billing:invoice:update')")
  @AuditLog(module = "billing", action = "invoice-reject", resource = "billing_invoice")
  @Operation(summary = "APPLIED -> REJECTED")
  public Result<InvoiceView> reject(
      @PathVariable long id, @RequestBody(required = false) InvoiceDecisionRequest request) {
    return Result.success(invoiceService.reject(id, request));
  }

  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasAuthority('billing:invoice:update')")
  @AuditLog(module = "billing", action = "invoice-cancel", resource = "billing_invoice")
  @Operation(summary = "APPLIED -> CANCELLED")
  public Result<InvoiceView> cancel(
      @PathVariable long id, @RequestBody(required = false) InvoiceDecisionRequest request) {
    return Result.success(invoiceService.cancel(id, request));
  }

  @GetMapping("/{id}/download-url")
  @PreAuthorize("hasAuthority('billing:invoice:list')")
  @AuditLog(module = "billing", action = "invoice-download-url", resource = "billing_invoice")
  @Operation(summary = "Short-lived signed FileStorage URL for an ISSUED invoice PDF")
  public Result<SignedUrlView> downloadUrl(@PathVariable long id) {
    return Result.success(invoiceService.downloadUrl(id));
  }
}
