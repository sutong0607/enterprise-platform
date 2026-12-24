package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.billing.dto.BillingDtos.UsageReportRequest;
import com.enterprise.platform.billing.dto.BillingDtos.UsageReportResult;
import com.enterprise.platform.billing.dto.BillingDtos.UsageView;
import com.enterprise.platform.billing.entity.BillingSubscriptionEntity;
import com.enterprise.platform.billing.entity.BillingSubscriptionQuotaEntity;
import com.enterprise.platform.billing.entity.BillingUsageEntity;
import com.enterprise.platform.billing.mapper.BillingSubscriptionMapper;
import com.enterprise.platform.billing.mapper.BillingSubscriptionQuotaMapper;
import com.enterprise.platform.billing.mapper.BillingUsageMapper;
import com.enterprise.platform.billing.support.BillingMoney;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Usage metering: idempotent reports, per-subscription quota enforcement (REJECT or OVERAGE) and
 * cycle-aligned aggregation. Report + quota counter update happen in one transaction with
 * the @Version optimistic guard on billing_subscription_quota.
 */
@Service
public class BillingUsageService {

  private final BillingUsageMapper usageMapper;
  private final BillingSubscriptionMapper subscriptionMapper;
  private final BillingSubscriptionQuotaMapper quotaMapper;
  private final BillingSubscriptionService subscriptionService;
  private final BillingEventService eventService;

  public BillingUsageService(
      BillingUsageMapper usageMapper,
      BillingSubscriptionMapper subscriptionMapper,
      BillingSubscriptionQuotaMapper quotaMapper,
      BillingSubscriptionService subscriptionService,
      BillingEventService eventService) {
    this.usageMapper = usageMapper;
    this.subscriptionMapper = subscriptionMapper;
    this.quotaMapper = quotaMapper;
    this.subscriptionService = subscriptionService;
    this.eventService = eventService;
  }

  public PageResult<UsageView> list(
      long page,
      long size,
      Long subscriptionId,
      String metricCode,
      String source,
      LocalDateTime from,
      LocalDateTime to) {
    QueryWrapper<BillingUsageEntity> wrapper =
        new QueryWrapper<BillingUsageEntity>().eq("tenant_id", tenantId());
    if (subscriptionId != null) {
      wrapper.eq("subscription_id", subscriptionId);
    }
    if (metricCode != null && !metricCode.isBlank()) {
      wrapper.eq("metric_code", metricCode.trim());
    }
    if (source != null && !source.isBlank()) {
      wrapper.eq("source", source.trim().toUpperCase(java.util.Locale.ROOT));
    }
    if (from != null) {
      wrapper.ge("occurred_at", from);
    }
    if (to != null) {
      wrapper.le("occurred_at", to);
    }
    wrapper.orderByDesc("id");
    Page<BillingUsageEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<BillingUsageEntity> result = usageMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  @Transactional
  public UsageReportResult report(UsageReportRequest request) {
    BillingSubscriptionEntity subscription;
    if (request.subscriptionId() == null) {
      subscription =
          subscriptionMapper.selectOne(
              new QueryWrapper<BillingSubscriptionEntity>()
                  .eq("tenant_id", tenantId())
                  .eq("status", "ACTIVE")
                  .eq("active_flag", 1)
                  .last("LIMIT 1"));
      if (subscription == null) {
        throw new BusinessException(ErrorCode.BUSINESS_ERROR, "当前租户没有生效中的订阅");
      }
    } else {
      subscription = subscriptionService.requireSubscription(request.subscriptionId());
    }
    if (!"ACTIVE".equals(subscription.getStatus())) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR, "订阅未生效，不能上报用量（当前状态：" + subscription.getStatus() + "）");
    }
    LocalDateTime now = LocalDateTime.now();
    LocalDateTime occurredAt =
        (request.occurredAt() == null ? now : request.occurredAt())
            .truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    if (occurredAt.isBefore(subscription.getStartAt())
        || !occurredAt.isBefore(subscription.getEndAt())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "用量发生时间不在订阅有效期内");
    }
    String dedupeKey = normalizeDedupeKey(request);
    BillingUsageEntity existing =
        usageMapper.selectOne(
            new QueryWrapper<BillingUsageEntity>()
                .eq("tenant_id", tenantId())
                .eq("dedupe_key", dedupeKey)
                .last("LIMIT 1"));
    if (existing != null) {
      if (!existing.getSubscriptionId().equals(subscription.getId())
          || !existing.getMetricCode().equals(request.metricCode().trim())
          || existing.getQuantity().compareTo(request.quantity()) != 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "幂等键已存在且请求内容不一致");
      }
      return new UsageReportResult(view(existing), true);
    }
    String metricCode = request.metricCode().trim();
    BillingSubscriptionQuotaEntity quota =
        quotaMapper.selectOne(
            new QueryWrapper<BillingSubscriptionQuotaEntity>()
                .eq("tenant_id", tenantId())
                .eq("subscription_id", subscription.getId())
                .eq("metric_code", metricCode)
                .last("LIMIT 1"));
    if (quota == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅未配置计量指标：" + metricCode);
    }
    BigDecimal quantity;
    try {
      quantity = BillingMoney.parse(request.quantity(), "用量");
    } catch (IllegalArgumentException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, ex.getMessage());
    }
    if (quantity.signum() <= 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "用量必须大于 0");
    }
    BigDecimal newUsed = BillingMoney.add(quota.getUsedQuota(), quantity);
    BigDecimal included =
        quota.getIncludedQuota() == null ? BigDecimal.ZERO : quota.getIncludedQuota();
    BigDecimal overage =
        newUsed.compareTo(included) > 0
            ? BillingMoney.subtract(newUsed, included)
            : BigDecimal.ZERO;
    String policy = quota.getOveragePolicy() == null ? "REJECT" : quota.getOveragePolicy();
    if (overage.signum() > 0 && "REJECT".equals(policy)) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR,
          "用量超出套餐配额：指标 "
              + metricCode
              + " 配额 "
              + included.stripTrailingZeros().toPlainString()
              + "，已用 "
              + quota.getUsedQuota().stripTrailingZeros().toPlainString()
              + "，本次 "
              + quantity.stripTrailingZeros().toPlainString()
              + "；超配额策略为 REJECT，已拒绝");
    }
    LocalDateTime[] period = periodOf(subscription, occurredAt);
    BillingUsageEntity entity = new BillingUsageEntity();
    entity.setTenantId(tenantId());
    entity.setSubscriptionId(subscription.getId());
    entity.setMetricCode(metricCode);
    entity.setMetricName(quota.getMetricName());
    entity.setQuantity(quantity);
    entity.setPeriodStart(period[0]);
    entity.setPeriodEnd(period[1]);
    entity.setSource(
        request.source() == null || request.source().isBlank() ? "API" : request.source());
    entity.setSourceEventId(request.sourceEventId());
    entity.setDedupeKey(dedupeKey);
    entity.setOccurredAt(occurredAt);
    entity.setRemark(request.remark());
    entity.setVersion(0);
    try {
      usageMapper.insert(entity);
    } catch (DuplicateKeyException ex) {
      BillingUsageEntity raced =
          usageMapper.selectOne(
              new QueryWrapper<BillingUsageEntity>()
                  .eq("tenant_id", tenantId())
                  .eq("dedupe_key", dedupeKey)
                  .last("LIMIT 1"));
      if (raced != null) {
        return new UsageReportResult(view(raced), true);
      }
      throw ex;
    }
    quota.setUsedQuota(newUsed);
    quota.setOverageQuantity(overage);
    int rows = quotaMapper.updateById(quota);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "用量配额被并发修改，请重试");
    }
    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("dedupeKey", dedupeKey);
    detail.put("metricCode", metricCode);
    detail.put("quantity", quantity.toPlainString());
    detail.put("periodStart", period[0].toString());
    detail.put("periodEnd", period[1].toString());
    detail.put("overageQuantity", overage.toPlainString());
    detail.put("policy", policy);
    eventService.record(
        "USAGE_REPORTED",
        "USAGE",
        entity.getId(),
        "USAGE_REPORTED:" + dedupeKey,
        null,
        subscription.getCurrency(),
        detail);
    return new UsageReportResult(view(entity), false);
  }

  /** Cycle window [start, end) of a usage occurrence inside the subscription's cycle. */
  public LocalDateTime[] periodOf(
      BillingSubscriptionEntity subscription, LocalDateTime occurredAt) {
    int cycle = BillingSubscriptionService.cycleMonths(subscription.getBillingCycle());
    long months = ChronoUnit.MONTHS.between(subscription.getStartAt(), occurredAt);
    long index = Math.max(0, months / cycle);
    LocalDateTime periodStart = subscription.getStartAt().plusMonths(index * cycle);
    return new LocalDateTime[] {periodStart, periodStart.plusMonths(cycle)};
  }

  public List<BillingUsageEntity> usageInWindow(
      long subscriptionId, LocalDateTime from, LocalDateTime to) {
    return usageMapper.selectList(
        new QueryWrapper<BillingUsageEntity>()
            .eq("tenant_id", tenantId())
            .eq("subscription_id", subscriptionId)
            .ge("occurred_at", from)
            .lt("occurred_at", to)
            .orderByAsc("id"));
  }

  public UsageView view(BillingUsageEntity e) {
    return new UsageView(
        e.getId(),
        e.getSubscriptionId(),
        e.getMetricCode(),
        e.getMetricName(),
        e.getQuantity(),
        e.getPeriodStart(),
        e.getPeriodEnd(),
        e.getSource(),
        e.getSourceEventId(),
        e.getDedupeKey(),
        e.getOccurredAt(),
        e.getCreatedAt());
  }

  private String normalizeDedupeKey(UsageReportRequest request) {
    if (request.dedupeKey() != null && !request.dedupeKey().isBlank()) {
      return request.dedupeKey().trim();
    }
    if (request.sourceEventId() != null && !request.sourceEventId().isBlank()) {
      return "event:" + request.sourceEventId().trim();
    }
    return "auto:" + UUID.randomUUID();
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    return tenantId;
  }
}
