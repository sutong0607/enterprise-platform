package com.enterprise.platform.billing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Request/response payloads of the billing module. Money is always BigDecimal. */
public final class BillingDtos {

  private BillingDtos() {}

  // ------------------------------------------------------------------ plans

  public record PlanQuotaSaveRequest(
      @NotBlank(message = "计量指标编码不能为空") @Size(max = 64) String metricCode,
      @NotBlank(message = "计量指标名称不能为空") @Size(max = 128) String metricName,
      @NotNull(message = "包含配额不能为空") @DecimalMin(value = "0", message = "包含配额不能小于 0") BigDecimal includedQuota,
      @NotNull(message = "超额单价不能为空") @DecimalMin(value = "0", message = "超额单价不能小于 0") BigDecimal overageUnitPrice,
      Integer sortNo) {}

  public record PlanSaveRequest(
      @NotBlank(message = "套餐编码不能为空") @Size(max = 64) String planCode,
      @NotBlank(message = "套餐名称不能为空") @Size(max = 128) String planName,
      @Size(max = 500) String description,
      @NotBlank(message = "计费周期不能为空") @Pattern(regexp = "MONTH|YEAR", message = "计费周期只能是 MONTH 或 YEAR") String billingCycle,
      @NotNull(message = "套餐价格不能为空") @DecimalMin(value = "0", message = "套餐价格不能小于 0") BigDecimal price,
      @Size(max = 8) String currency,
      @Pattern(regexp = "REJECT|OVERAGE", message = "超配额策略只能是 REJECT 或 OVERAGE") String overagePolicy,
      @Pattern(regexp = "ENABLED|DISABLED", message = "状态只能是 ENABLED 或 DISABLED") String status,
      @Valid List<PlanQuotaSaveRequest> quotas) {}

  public record PlanQuotaView(
      String metricCode,
      String metricName,
      BigDecimal includedQuota,
      BigDecimal overageUnitPrice,
      Integer sortNo) {}

  public record PlanView(
      Long id,
      String planCode,
      String planName,
      String description,
      String billingCycle,
      BigDecimal price,
      String currency,
      String overagePolicy,
      String status,
      Integer planVersion,
      List<PlanQuotaView> quotas,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record BillingJobView(
      Long jobId, String jobName, String invokeTarget, String cronExpression, Integer status) {}

  // ------------------------------------------------------------------ subscriptions

  public record SubscriptionCreateRequest(
      @NotNull(message = "套餐不能为空") Long planId,
      LocalDateTime startAt,
      Boolean autoRenew,
      @Size(max = 500) String remark) {}

  public record SubscriptionCancelRequest(@Size(max = 500) String reason) {}

  public record SubscriptionChangePlanRequest(@NotNull(message = "套餐不能为空") Long planId) {}

  public record SubscriptionQuotaView(
      String metricCode,
      String metricName,
      BigDecimal includedQuota,
      BigDecimal usedQuota,
      BigDecimal overageQuantity,
      BigDecimal overageUnitPrice,
      String overagePolicy) {}

  public record SubscriptionView(
      Long id,
      String subscriptionNo,
      Long planId,
      Integer planVersion,
      String planName,
      String status,
      LocalDateTime startAt,
      LocalDateTime endAt,
      Boolean autoRenew,
      LocalDateTime cancelAt,
      LocalDateTime cancelledAt,
      LocalDateTime lastPaidAt,
      String currency,
      BigDecimal price,
      String overagePolicy,
      List<SubscriptionQuotaView> quotas,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  // ------------------------------------------------------------------ usage

  public record UsageReportRequest(
      Long subscriptionId,
      @NotBlank(message = "计量指标不能为空") @Size(max = 64) String metricCode,
      @NotNull(message = "用量不能为空") @DecimalMin(value = "0.0001", message = "用量必须大于 0") BigDecimal quantity,
      @Pattern(regexp = "API|EVENT", message = "来源只能是 API 或 EVENT") String source,
      @Size(max = 128) String sourceEventId,
      @Size(max = 191) String dedupeKey,
      LocalDateTime occurredAt,
      @Size(max = 500) String remark) {}

  public record UsageView(
      Long id,
      Long subscriptionId,
      String metricCode,
      String metricName,
      BigDecimal quantity,
      LocalDateTime periodStart,
      LocalDateTime periodEnd,
      String source,
      String sourceEventId,
      String dedupeKey,
      LocalDateTime occurredAt,
      LocalDateTime createdAt) {}

  public record UsageReportResult(UsageView usage, boolean duplicate) {}

  // ------------------------------------------------------------------ bills

  public record BillGenerateRequest(Long subscriptionId, LocalDateTime periodStart) {}

  public record BillItemView(
      Long id,
      String itemType,
      String metricCode,
      String metricName,
      BigDecimal quantity,
      BigDecimal unitPrice,
      BigDecimal amount,
      String description,
      Integer sortNo) {}

  public record BillView(
      Long id,
      String billNo,
      Long subscriptionId,
      Long planId,
      String planName,
      LocalDateTime periodStart,
      LocalDateTime periodEnd,
      String currency,
      BigDecimal subtotal,
      BigDecimal totalAmount,
      BigDecimal paidAmount,
      BigDecimal outstandingAmount,
      String status,
      LocalDateTime generatedAt,
      LocalDateTime dueAt,
      LocalDateTime paidAt,
      List<BillItemView> items,
      LocalDateTime createdAt) {}

  // ------------------------------------------------------------------ invoices

  public record InvoiceApplyRequest(
      @NotNull(message = "账单不能为空") Long billId,
      @NotBlank(message = "发票抬头不能为空") @Size(max = 255) String title,
      @Size(max = 64) String taxNo,
      @Size(max = 128) String email,
      @Size(max = 500) String remark) {}

  public record InvoiceDecisionRequest(@Size(max = 500) String remark) {}

  public record InvoiceView(
      Long id,
      String invoiceNo,
      Long billId,
      Long subscriptionId,
      String title,
      String taxNo,
      String email,
      BigDecimal amount,
      String currency,
      String status,
      String remark,
      LocalDateTime appliedAt,
      LocalDateTime issuedAt,
      LocalDateTime closedAt,
      Long fileSize,
      LocalDateTime createdAt) {}

  public record SignedUrlView(
      String url, long expiresEpochSeconds, long expiresInSeconds, String variant) {}

  // ------------------------------------------------------------------ payments

  public record PaymentCreateRequest(
      @NotNull(message = "账单不能为空") Long billId,
      @DecimalMin(value = "0.0001", message = "支付金额必须大于 0") BigDecimal amount,
      @Size(max = 32) String channel,
      @Size(max = 128, message = "幂等键不能超过 128 个字符") String idempotencyKey,
      @Size(max = 500) String remark) {}

  public record PaymentRefundRequest(@Size(max = 500) String remark) {}

  public record PaymentView(
      Long id,
      String paymentNo,
      Long billId,
      Long subscriptionId,
      BigDecimal amount,
      String currency,
      String channel,
      String status,
      String providerTxnId,
      String idempotencyKey,
      LocalDateTime paidAt,
      LocalDateTime refundedAt,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record PaymentCallbackPayload(
      String paymentNo,
      String callbackId,
      String providerTxnId,
      BigDecimal amount,
      String currency,
      String status,
      LocalDateTime paidAt) {}

  public record CallbackResult(
      Long logId,
      String paymentNo,
      String callbackId,
      boolean accepted,
      boolean duplicate,
      String paymentStatus,
      String billStatus,
      String message) {}

  // ------------------------------------------------------------------ events

  public record EventView(
      Long id,
      String eventType,
      String bizType,
      Long bizId,
      String bizKey,
      BigDecimal amount,
      String currency,
      String detailJson,
      Long operatorId,
      LocalDateTime occurredAt,
      LocalDateTime createdAt) {}
}
