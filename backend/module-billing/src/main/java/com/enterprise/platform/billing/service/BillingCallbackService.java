package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.billing.config.BillingProperties;
import com.enterprise.platform.billing.dto.BillingDtos.CallbackResult;
import com.enterprise.platform.billing.dto.BillingDtos.PaymentCallbackPayload;
import com.enterprise.platform.billing.entity.BillingBillEntity;
import com.enterprise.platform.billing.entity.BillingPaymentCallbackLogEntity;
import com.enterprise.platform.billing.entity.BillingPaymentEntity;
import com.enterprise.platform.billing.entity.BillingSubscriptionEntity;
import com.enterprise.platform.billing.mapper.BillingBillMapper;
import com.enterprise.platform.billing.mapper.BillingPaymentCallbackLogMapper;
import com.enterprise.platform.billing.mapper.BillingPaymentMapper;
import com.enterprise.platform.billing.mapper.BillingSubscriptionMapper;
import com.enterprise.platform.billing.support.BillingCrypto;
import com.enterprise.platform.billing.support.BillingMoney;
import com.enterprise.platform.billing.support.BillingReplayStore;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Public payment callback pipeline:
 *
 * <ol>
 *   <li>HMAC-SHA256 over {@code timestamp.nonce.rawBody} + a bounded timestamp window;
 *   <li>nonce replay guard bound to the callbackId (same callback retry allowed, other callback
 *       with the same nonce rejected);
 *   <li>unique {@code paymentNo:callbackId} callback-log key: the first call processes the payment,
 *       later calls only bump duplicate_count;
 *   <li>payment/bill/subscription update + billing_event ledger in one transaction.
 * </ol>
 *
 * Rejected attempts are also kept in the raw callback log with a unique {@code rejected:UUID} key.
 */
@Service
public class BillingCallbackService {

  private static final Logger log = LoggerFactory.getLogger(BillingCallbackService.class);

  private final BillingPaymentMapper paymentMapper;
  private final BillingPaymentCallbackLogMapper callbackLogMapper;
  private final BillingBillMapper billMapper;
  private final BillingSubscriptionMapper subscriptionMapper;
  private final BillingEventService eventService;
  private final BillingReplayStore replayStore;
  private final BillingProperties properties;
  private final JsonMapper jsonMapper;
  private final TransactionTemplate tx;

  public BillingCallbackService(
      BillingPaymentMapper paymentMapper,
      BillingPaymentCallbackLogMapper callbackLogMapper,
      BillingBillMapper billMapper,
      BillingSubscriptionMapper subscriptionMapper,
      BillingEventService eventService,
      BillingReplayStore replayStore,
      BillingProperties properties,
      JsonMapper jsonMapper,
      PlatformTransactionManager transactionManager) {
    this.paymentMapper = paymentMapper;
    this.callbackLogMapper = callbackLogMapper;
    this.billMapper = billMapper;
    this.subscriptionMapper = subscriptionMapper;
    this.eventService = eventService;
    this.replayStore = replayStore;
    this.properties = properties;
    this.jsonMapper = jsonMapper;
    this.tx = new TransactionTemplate(transactionManager);
  }

  public CallbackResult handle(
      String rawBody, String signature, String timestampHeader, String nonce) {
    long nowEpoch = Instant.now().getEpochSecond();
    if (rawBody == null || rawBody.isBlank()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "回调报文不能为空");
    }
    if (isBlank(signature) || isBlank(timestampHeader) || isBlank(nonce)) {
      throw new BusinessException(
          ErrorCode.FORBIDDEN, "缺少回调验签头（X-Billing-Signature/Timestamp/Nonce）");
    }
    PaymentCallbackPayload payload;
    try {
      payload = jsonMapper.readValue(rawBody, PaymentCallbackPayload.class);
    } catch (RuntimeException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "回调报文不是合法 JSON");
    }
    if (payload == null
        || isBlank(payload.paymentNo())
        || isBlank(payload.callbackId())
        || isBlank(payload.status())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "回调报文缺少 paymentNo/callbackId/status");
    }
    long timestamp;
    try {
      timestamp = Long.parseLong(timestampHeader.trim());
    } catch (NumberFormatException ex) {
      rejectLog(payload, rawBody, signature, null, nonce, "EXPIRED", "回调时间戳格式非法");
      throw new BusinessException(ErrorCode.FORBIDDEN, "回调时间戳格式非法");
    }
    if (Math.abs(nowEpoch - timestamp) > Math.max(1, properties.getTimestampToleranceSeconds())) {
      rejectLog(payload, rawBody, signature, timestamp, nonce, "EXPIRED", "回调时间戳已过期");
      throw new BusinessException(ErrorCode.FORBIDDEN, "回调时间戳已过期（超过允许时间窗）");
    }
    if (!BillingCrypto.verify(
        properties.getCallbackSecret(), timestampHeader.trim(), nonce, rawBody, signature)) {
      rejectLog(payload, rawBody, signature, timestamp, nonce, "INVALID", "回调签名校验失败");
      throw new BusinessException(ErrorCode.FORBIDDEN, "回调签名校验失败");
    }
    BillingReplayStore.NonceState nonceState =
        replayStore.consume(
            nonce, payload.callbackId(), Math.max(60, properties.getNonceTtlSeconds()));
    if (nonceState == BillingReplayStore.NonceState.REPLAY) {
      rejectLog(payload, rawBody, signature, timestamp, nonce, "REPLAY", "回调 nonce 已使用（重放）");
      throw new BusinessException(ErrorCode.FORBIDDEN, "回调重放被拒绝（nonce 已绑定其他回调）");
    }
    Long tenantId = paymentMapper.findTenantIdByPaymentNo(payload.paymentNo());
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "支付单不存在");
    }
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(0L, tenantId, "payment-callback"));
    try {
      CallbackResult result = processInTx(tenantId, payload, rawBody, signature, timestamp, nonce);
      if (!result.accepted()) {
        throw new BusinessException(
            ErrorCode.BUSINESS_ERROR, result.message() == null ? "支付回调被拒绝" : result.message());
      }
      return result;
    } catch (DuplicateKeyException ex) {
      // Concurrent delivery of the same paymentNo+callbackId: the unique index wins, we only count.
      return duplicateInTx(payload, rawBody, signature, timestamp, nonce);
    } finally {
      TenantContext.set(previous);
    }
  }

  private CallbackResult processInTx(
      long tenantId,
      PaymentCallbackPayload payload,
      String rawBody,
      String signature,
      long timestamp,
      String nonce) {
    return tx.execute(
        status -> {
          String idemKey = payload.paymentNo() + ":" + payload.callbackId();
          BillingPaymentCallbackLogEntity existing =
              callbackLogMapper.selectOne(
                  new QueryWrapper<BillingPaymentCallbackLogEntity>()
                      .eq("idempotency_key", idemKey)
                      .last("LIMIT 1"));
          if (existing != null) {
            existing.setDuplicateCount(
                (existing.getDuplicateCount() == null ? 0 : existing.getDuplicateCount()) + 1);
            callbackLogMapper.updateById(existing);
            BillingPaymentEntity payment = findPayment(payload.paymentNo());
            BillingBillEntity bill =
                payment == null ? null : billMapper.selectById(payment.getBillId());
            return new CallbackResult(
                existing.getId(),
                payload.paymentNo(),
                payload.callbackId(),
                true,
                true,
                payment == null ? null : payment.getStatus(),
                bill == null ? null : bill.getStatus(),
                "重复回调，幂等忽略（未重复记账）");
          }
          LocalDateTime now = LocalDateTime.now();
          BillingPaymentCallbackLogEntity callbackLog = new BillingPaymentCallbackLogEntity();
          callbackLog.setTenantId(tenantId);
          callbackLog.setPaymentNo(payload.paymentNo());
          callbackLog.setCallbackId(payload.callbackId());
          callbackLog.setProviderTxnId(payload.providerTxnId());
          callbackLog.setIdempotencyKey(idemKey);
          callbackLog.setRawBody(rawBody);
          callbackLog.setSignature(signature);
          callbackLog.setTimestampEpoch(timestamp);
          callbackLog.setNonce(nonce);
          callbackLog.setVerifyResult("VALID");
          callbackLog.setProcessStatus("RECEIVED");
          callbackLog.setDuplicateCount(0);
          callbackLog.setAmount(payload.amount());
          callbackLog.setReceivedAt(now);
          callbackLog.setVersion(0);
          callbackLogMapper.insert(callbackLog);

          BillingPaymentEntity payment = findPayment(payload.paymentNo());
          if (payment == null) {
            return failLog(callbackLog, payment, null, "支付单不存在");
          }
          if (payload.amount() == null
              || payment.getAmount() == null
              || payload.amount().compareTo(payment.getAmount()) != 0) {
            return failLog(callbackLog, payment, null, "回调金额与支付单金额不一致");
          }
          if (payload.currency() != null
              && !payload.currency().isBlank()
              && !payload.currency().equalsIgnoreCase(payment.getCurrency())) {
            return failLog(callbackLog, payment, null, "回调币种与支付单币种不一致");
          }
          if (!"SUCCESS".equals(payload.status()) && !"FAILED".equals(payload.status())) {
            return failLog(callbackLog, payment, null, "不支持的回调状态：" + payload.status());
          }
          if (!"PENDING".equals(payment.getStatus())) {
            if ("SUCCESS".equals(payment.getStatus()) && "SUCCESS".equals(payload.status())) {
              callbackLog.setProcessStatus("PROCESSED");
              callbackLog.setProcessedAt(now);
              callbackLog.setErrorMessage("支付单已成功，重复回调幂等忽略");
              callbackLogMapper.updateById(callbackLog);
              BillingBillEntity bill = billMapper.selectById(payment.getBillId());
              return new CallbackResult(
                  callbackLog.getId(),
                  payload.paymentNo(),
                  payload.callbackId(),
                  true,
                  true,
                  payment.getStatus(),
                  bill == null ? null : bill.getStatus(),
                  "支付单此前已成功，重复回调幂等忽略");
            }
            return failLog(
                callbackLog,
                payment,
                null,
                "支付单当前状态 " + payment.getStatus() + " 不允许该回调状态 " + payload.status());
          }
          if ("FAILED".equals(payload.status())) {
            payment.setStatus("FAILED");
            int rows = paymentMapper.updateById(payment);
            if (rows == 0) {
              return failLog(callbackLog, payment, null, "支付单状态已被并发修改");
            }
            callbackLog.setProcessStatus("PROCESSED");
            callbackLog.setProcessedAt(now);
            callbackLogMapper.updateById(callbackLog);
            eventService.record(
                "PAYMENT_FAILED",
                "PAYMENT",
                payment.getId(),
                "PAYMENT_FAILED:" + payment.getPaymentNo(),
                payment.getAmount(),
                payment.getCurrency(),
                detail("paymentNo", payment.getPaymentNo(), "callbackId", payload.callbackId()));
            BillingBillEntity bill = billMapper.selectById(payment.getBillId());
            return new CallbackResult(
                callbackLog.getId(),
                payload.paymentNo(),
                payload.callbackId(),
                true,
                false,
                payment.getStatus(),
                bill == null ? null : bill.getStatus(),
                "支付失败已回写");
          }
          // SUCCESS: validate provider txn uniqueness before mutating.
          String providerTxnId =
              isBlank(payload.providerTxnId())
                  ? "TXN" + UUID.randomUUID().toString().replace("-", "").substring(0, 16)
                  : payload.providerTxnId().trim();
          BillingPaymentEntity providerConflict =
              paymentMapper.selectOne(
                  new QueryWrapper<BillingPaymentEntity>()
                      .eq("tenant_id", tenantId)
                      .eq("channel", payment.getChannel())
                      .eq("provider_txn_id", providerTxnId)
                      .ne("id", payment.getId())
                      .last("LIMIT 1"));
          if (providerConflict != null) {
            return failLog(callbackLog, payment, null, "渠道交易号已被其他支付单使用：" + providerTxnId);
          }
          BillingBillEntity bill = billMapper.selectById(payment.getBillId());
          if (bill == null) {
            return failLog(callbackLog, payment, null, "支付单关联账单不存在");
          }
          if ("VOID".equals(bill.getStatus())) {
            return failLog(callbackLog, payment, null, "账单已作废，不能入账");
          }
          BigDecimal paid = BillingMoney.add(bill.getPaidAmount(), payment.getAmount());
          if (paid.compareTo(bill.getTotalAmount()) > 0) {
            return failLog(callbackLog, payment, null, "回写金额超过账单应收（数据异常）");
          }
          payment.setStatus("SUCCESS");
          payment.setProviderTxnId(providerTxnId);
          payment.setPaidAt(payload.paidAt() == null ? now : payload.paidAt());
          int rows = paymentMapper.updateById(payment);
          if (rows == 0) {
            return failLog(callbackLog, payment, null, "支付单状态已被并发修改");
          }
          bill.setPaidAmount(paid);
          if (paid.compareTo(bill.getTotalAmount()) >= 0) {
            bill.setStatus("PAID");
            bill.setPaidAt(now);
          }
          if (billMapper.updateById(bill) == 0) {
            // Roll back the whole callback (including the payment update) on bill conflict.
            throw new BusinessException(ErrorCode.BUSINESS_ERROR, "账单状态已被并发修改，回调未入账");
          }
          BillingSubscriptionEntity subscription =
              subscriptionMapper.selectById(payment.getSubscriptionId());
          if (subscription != null) {
            subscription.setLastPaidAt(now);
            if ("PENDING".equals(subscription.getStatus())) {
              subscription.setStatus("ACTIVE");
              subscription.setActiveFlag(1);
            }
            subscriptionMapper.updateById(subscription);
          }
          callbackLog.setProcessStatus("PROCESSED");
          callbackLog.setProcessedAt(now);
          callbackLog.setProviderTxnId(providerTxnId);
          callbackLogMapper.updateById(callbackLog);
          Map<String, Object> eventDetail = new LinkedHashMap<>();
          eventDetail.put("paymentNo", payment.getPaymentNo());
          eventDetail.put("billId", bill.getId());
          eventDetail.put("billNo", bill.getBillNo());
          eventDetail.put("callbackId", payload.callbackId());
          eventDetail.put("providerTxnId", providerTxnId);
          eventDetail.put("billStatus", bill.getStatus());
          eventService.record(
              "PAYMENT_SUCCEEDED",
              "PAYMENT",
              payment.getId(),
              "PAYMENT_SUCCEEDED:" + payment.getPaymentNo(),
              payment.getAmount(),
              payment.getCurrency(),
              eventDetail);
          if ("PAID".equals(bill.getStatus())) {
            eventService.record(
                "BILL_PAID",
                "BILL",
                bill.getId(),
                "BILL_PAID:" + bill.getBillNo(),
                bill.getTotalAmount(),
                bill.getCurrency(),
                eventDetail);
          }
          return new CallbackResult(
              callbackLog.getId(),
              payload.paymentNo(),
              payload.callbackId(),
              true,
              false,
              payment.getStatus(),
              bill.getStatus(),
              "支付成功已入账");
        });
  }

  private CallbackResult duplicateInTx(
      PaymentCallbackPayload payload,
      String rawBody,
      String signature,
      long timestamp,
      String nonce) {
    String idemKey = payload.paymentNo() + ":" + payload.callbackId();
    return tx.execute(
        status -> {
          BillingPaymentCallbackLogEntity existing =
              callbackLogMapper.selectOne(
                  new QueryWrapper<BillingPaymentCallbackLogEntity>()
                      .eq("idempotency_key", idemKey)
                      .last("LIMIT 1"));
          if (existing != null) {
            existing.setDuplicateCount(
                (existing.getDuplicateCount() == null ? 0 : existing.getDuplicateCount()) + 1);
            callbackLogMapper.updateById(existing);
            BillingPaymentEntity payment = findPayment(payload.paymentNo());
            BillingBillEntity bill =
                payment == null ? null : billMapper.selectById(payment.getBillId());
            return new CallbackResult(
                existing.getId(),
                payload.paymentNo(),
                payload.callbackId(),
                true,
                true,
                payment == null ? null : payment.getStatus(),
                bill == null ? null : bill.getStatus(),
                "并发重复回调，幂等忽略（未重复记账）");
          }
          // The unique violation came from something else (e.g. provider txn race): reject safely.
          BillingPaymentCallbackLogEntity callbackLog = new BillingPaymentCallbackLogEntity();
          callbackLog.setTenantId(TenantContext.getTenantId());
          callbackLog.setPaymentNo(payload.paymentNo());
          callbackLog.setCallbackId(payload.callbackId());
          callbackLog.setProviderTxnId(payload.providerTxnId());
          callbackLog.setIdempotencyKey(idemKey + ":failed:" + UUID.randomUUID());
          callbackLog.setRawBody(rawBody);
          callbackLog.setSignature(signature);
          callbackLog.setTimestampEpoch(timestamp);
          callbackLog.setNonce(nonce);
          callbackLog.setVerifyResult("VALID");
          callbackLog.setProcessStatus("FAILED");
          callbackLog.setDuplicateCount(0);
          callbackLog.setErrorMessage("并发冲突，未入账");
          callbackLog.setReceivedAt(LocalDateTime.now());
          callbackLog.setVersion(0);
          callbackLogMapper.insert(callbackLog);
          return new CallbackResult(
              callbackLog.getId(),
              payload.paymentNo(),
              payload.callbackId(),
              false,
              false,
              null,
              null,
              "并发冲突，未入账");
        });
  }

  private CallbackResult failLog(
      BillingPaymentCallbackLogEntity callbackLog,
      BillingPaymentEntity payment,
      BillingBillEntity bill,
      String message) {
    callbackLog.setProcessStatus("FAILED");
    callbackLog.setErrorMessage(message);
    callbackLog.setProcessedAt(LocalDateTime.now());
    callbackLogMapper.updateById(callbackLog);
    return new CallbackResult(
        callbackLog.getId(),
        callbackLog.getPaymentNo(),
        callbackLog.getCallbackId(),
        false,
        false,
        payment == null ? null : payment.getStatus(),
        bill == null ? null : bill.getStatus(),
        message);
  }

  private BillingPaymentEntity findPayment(String paymentNo) {
    return paymentMapper.selectOne(
        new QueryWrapper<BillingPaymentEntity>().eq("payment_no", paymentNo).last("LIMIT 1"));
  }

  /**
   * Persists a rejected raw callback (signature/timestamp/nonce failure) without touching funds.
   */
  private void rejectLog(
      PaymentCallbackPayload payload,
      String rawBody,
      String signature,
      Long timestamp,
      String nonce,
      String verifyResult,
      String reason) {
    CurrentUser previous = TenantContext.get();
    try {
      TenantContext.set(new CurrentUser(0L, 0L, "callback-reject"));
      BillingPaymentCallbackLogEntity entity = new BillingPaymentCallbackLogEntity();
      entity.setTenantId(0L);
      entity.setPaymentNo(payload == null ? null : payload.paymentNo());
      entity.setCallbackId(payload == null ? null : payload.callbackId());
      entity.setProviderTxnId(payload == null ? null : payload.providerTxnId());
      entity.setIdempotencyKey("rejected:" + UUID.randomUUID());
      entity.setRawBody(rawBody);
      entity.setSignature(signature);
      entity.setTimestampEpoch(timestamp);
      entity.setNonce(nonce);
      entity.setVerifyResult(verifyResult);
      entity.setProcessStatus("REJECTED");
      entity.setDuplicateCount(0);
      entity.setErrorMessage(reason);
      entity.setAmount(payload == null ? null : payload.amount());
      entity.setReceivedAt(LocalDateTime.now());
      entity.setVersion(0);
      callbackLogMapper.insert(entity);
    } catch (RuntimeException ex) {
      log.warn("Could not persist rejected billing callback: {}", ex.getMessage());
    } finally {
      TenantContext.set(previous);
    }
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  private Map<String, Object> detail(Object... pairs) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int i = 0; i + 1 < pairs.length; i += 2) {
      map.put(String.valueOf(pairs[i]), pairs[i + 1]);
    }
    return map;
  }
}
