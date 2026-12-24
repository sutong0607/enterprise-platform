package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.PaymentCreateRequest;
import com.enterprise.platform.billing.dto.BillingDtos.PaymentRefundRequest;
import com.enterprise.platform.billing.dto.BillingDtos.PaymentView;
import com.enterprise.platform.billing.service.BillingPaymentService;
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
@RequestMapping("/billing/payments")
@Tag(
    name = "Billing Payments",
    description = "Payment orders (callback endpoint is /billing/public/payment-callback)")
public class BillingPaymentController {

  private final BillingPaymentService paymentService;

  public BillingPaymentController(BillingPaymentService paymentService) {
    this.paymentService = paymentService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:payment:list')")
  @Operation(summary = "Page payment orders")
  public Result<PageResult<PaymentView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Long billId,
      @RequestParam(required = false) String keyword) {
    return Result.success(paymentService.list(page, size, status, billId, keyword));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('billing:payment:list')")
  @Operation(summary = "Payment order detail")
  public Result<PaymentView> get(@PathVariable long id) {
    return Result.success(paymentService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('billing:payment:create')")
  @AuditLog(module = "billing", action = "payment-create", resource = "billing_payment")
  @Operation(summary = "Create a payment order (idempotencyKey unique per tenant)")
  public Result<PaymentView> create(@Valid @RequestBody PaymentCreateRequest request) {
    return Result.success(paymentService.create(request));
  }

  @PostMapping("/{id}/refund")
  @PreAuthorize("hasAuthority('billing:payment:refund')")
  @AuditLog(module = "billing", action = "payment-refund", resource = "billing_payment")
  @Operation(summary = "Full refund of a SUCCESS payment; restores bill paid amount")
  public Result<PaymentView> refund(
      @PathVariable long id, @RequestBody(required = false) PaymentRefundRequest request) {
    return Result.success(paymentService.refund(id, request));
  }
}
