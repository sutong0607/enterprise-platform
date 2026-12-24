package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.billing.dto.BillingDtos.PaymentCreateRequest;
import com.enterprise.platform.billing.dto.BillingDtos.PaymentRefundRequest;
import com.enterprise.platform.billing.dto.BillingDtos.PaymentView;
import com.enterprise.platform.billing.entity.BillingBillEntity;
import com.enterprise.platform.billing.entity.BillingPaymentEntity;
import com.enterprise.platform.billing.mapper.BillingBillMapper;
import com.enterprise.platform.billing.mapper.BillingPaymentMapper;
import com.enterprise.platform.billing.support.BillingMoney;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payment order API: idempotent creation (idempotency_key unique per tenant), listing and full
 * refund. Provider callbacks are handled separately by {@link BillingCallbackService}.
 */
@Service
public class BillingPaymentService {

  private static final DateTimeFormatter NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

  private final BillingPaymentMapper paymentMapper;
  private final BillingBillMapper billMapper;
  private final BillingBillService billService;
  private final BillingEventService eventService;

  public BillingPaymentService(
      BillingPaymentMapper paymentMapper,
      BillingBillMapper billMapper,
      BillingBillService billService,
      BillingEventService eventService) {
    this.paymentMapper = paymentMapper;
    this.billMapper = billMapper;
    this.billService = billService;
    this.eventService = eventService;
  }

  public PageResult<PaymentView> list(
      long page, long size, String status, Long billId, String keyword) {
    QueryWrapper<BillingPaymentEntity> wrapper =
        new QueryWrapper<BillingPaymentEntity>().eq("tenant_id", tenantId());
    if (status != null && !status.isBlank()) {
      wrapper.eq("status", status.trim().toUpperCase(Locale.ROOT));
    }
    if (billId != null) {
      wrapper.eq("bill_id", billId);
    }
    if (keyword != null && !keyword.isBlank()) {
      String kw = keyword.trim();
      wrapper.and(w -> w.like("payment_no", kw).or().like("provider_txn_id", kw));
    }
    wrapper.orderByDesc("id");
    Page<BillingPaymentEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<BillingPaymentEntity> result = paymentMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public PaymentView get(long id) {
    return view(requirePayment(id));
  }

  public BillingPaymentEntity requirePayment(long id) {
    BillingPaymentEntity payment = paymentMapper.selectById(id);
    if (payment == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "支付单不存在或无权访问");
    }
    return payment;
  }

  @Transactional
  public PaymentView create(PaymentCreateRequest request) {
    BillingBillEntity bill = billService.requireBill(request.billId());
    String channel =
        request.channel() == null || request.channel().isBlank()
            ? "MOCK"
            : request.channel().trim().toUpperCase(Locale.ROOT);
    BigDecimal outstanding = BillingMoney.subtract(bill.getTotalAmount(), bill.getPaidAmount());
    BigDecimal amount;
    try {
      amount =
          request.amount() == null ? outstanding : BillingMoney.parse(request.amount(), "支付金额");
    } catch (IllegalArgumentException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, ex.getMessage());
    }
    if (amount.signum() <= 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "账单已结清，无需创建支付单");
    }
    if (amount.compareTo(outstanding) > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "支付金额超过账单未结金额");
    }
    if ("VOID".equals(bill.getStatus()) || "PAID".equals(bill.getStatus())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "账单状态不允许支付：" + bill.getStatus());
    }
    String idempotencyKey =
        request.idempotencyKey() == null || request.idempotencyKey().isBlank()
            ? "auto:" + UUID.randomUUID()
            : request.idempotencyKey().trim();
    BillingPaymentEntity existing =
        paymentMapper.selectOne(
            new QueryWrapper<BillingPaymentEntity>()
                .eq("tenant_id", tenantId())
                .eq("idempotency_key", idempotencyKey)
                .last("LIMIT 1"));
    if (existing != null) {
      if (!existing.getBillId().equals(bill.getId())
          || existing.getAmount().compareTo(amount) != 0
          || !existing.getChannel().equals(channel)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "幂等键已存在且请求内容不一致");
      }
      return view(existing);
    }
    LocalDateTime now = LocalDateTime.now();
    BillingPaymentEntity entity = new BillingPaymentEntity();
    entity.setTenantId(tenantId());
    entity.setPaymentNo(
        "PAY"
            + NO_TIME.format(now)
            + UUID.randomUUID().toString().substring(0, 4).toUpperCase(Locale.ROOT));
    entity.setBillId(bill.getId());
    entity.setSubscriptionId(bill.getSubscriptionId());
    entity.setAmount(amount);
    entity.setCurrency(bill.getCurrency());
    entity.setChannel(channel);
    entity.setStatus("PENDING");
    entity.setIdempotencyKey(idempotencyKey);
    entity.setRemark(request.remark());
    entity.setVersion(0);
    try {
      paymentMapper.insert(entity);
    } catch (DuplicateKeyException ex) {
      BillingPaymentEntity raced =
          paymentMapper.selectOne(
              new QueryWrapper<BillingPaymentEntity>()
                  .eq("tenant_id", tenantId())
                  .eq("idempotency_key", idempotencyKey)
                  .last("LIMIT 1"));
      if (raced != null
          && raced.getBillId().equals(bill.getId())
          && raced.getAmount().compareTo(amount) == 0
          && raced.getChannel().equals(channel)) {
        return view(raced);
      }
      throw new BusinessException(ErrorCode.PARAM_ERROR, "幂等键已存在且请求内容不一致");
    }
    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("paymentNo", entity.getPaymentNo());
    detail.put("billId", bill.getId());
    detail.put("billNo", bill.getBillNo());
    detail.put("idempotencyKey", idempotencyKey);
    detail.put("channel", channel);
    eventService.record(
        "PAYMENT_CREATED",
        "PAYMENT",
        entity.getId(),
        "PAYMENT_CREATED:" + entity.getPaymentNo(),
        entity.getAmount(),
        entity.getCurrency(),
        detail);
    return view(entity);
  }

  /** Full refund of a SUCCESS payment; releases the bill paid amount and reverts PAID -> ISSUED. */
  @Transactional
  public PaymentView refund(long id, PaymentRefundRequest request) {
    BillingPaymentEntity payment = requirePayment(id);
    if (!"SUCCESS".equals(payment.getStatus())) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR, "仅支付成功的支付单可退款，当前状态：" + payment.getStatus());
    }
    BillingBillEntity bill = billService.requireBill(payment.getBillId());
    BigDecimal newPaid = BillingMoney.subtract(bill.getPaidAmount(), payment.getAmount());
    if (newPaid.signum() < 0) {
      newPaid = BigDecimal.ZERO.setScale(BillingMoney.SCALE);
    }
    bill.setPaidAmount(newPaid);
    if ("PAID".equals(bill.getStatus()) && newPaid.compareTo(bill.getTotalAmount()) < 0) {
      bill.setStatus("ISSUED");
      bill.setPaidAt(null);
    }
    if (billMapper.updateById(bill) == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "账单状态已被并发修改，请刷新后重试");
    }
    payment.setStatus("REFUNDED");
    payment.setRefundedAt(LocalDateTime.now());
    if (request != null && request.remark() != null) {
      payment.setRemark(request.remark());
    }
    int rows = paymentMapper.updateById(payment);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "支付单状态已被并发修改，请刷新后重试");
    }
    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("paymentNo", payment.getPaymentNo());
    detail.put("billId", bill.getId());
    detail.put("billStatus", bill.getStatus());
    detail.put("reason", payment.getRemark());
    eventService.record(
        "PAYMENT_REFUNDED",
        "PAYMENT",
        payment.getId(),
        "PAYMENT_REFUNDED:" + payment.getPaymentNo(),
        payment.getAmount(),
        payment.getCurrency(),
        detail);
    return view(payment);
  }

  public PaymentView view(BillingPaymentEntity e) {
    return new PaymentView(
        e.getId(),
        e.getPaymentNo(),
        e.getBillId(),
        e.getSubscriptionId(),
        e.getAmount(),
        e.getCurrency(),
        e.getChannel(),
        e.getStatus(),
        e.getProviderTxnId(),
        e.getIdempotencyKey(),
        e.getPaidAt(),
        e.getRefundedAt(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    return tenantId;
  }
}
