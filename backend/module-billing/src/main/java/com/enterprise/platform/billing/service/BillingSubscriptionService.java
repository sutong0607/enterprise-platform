package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionCancelRequest;
import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionCreateRequest;
import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionQuotaView;
import com.enterprise.platform.billing.dto.BillingDtos.SubscriptionView;
import com.enterprise.platform.billing.entity.BillingPlanEntity;
import com.enterprise.platform.billing.entity.BillingPlanQuotaEntity;
import com.enterprise.platform.billing.entity.BillingSubscriptionEntity;
import com.enterprise.platform.billing.entity.BillingSubscriptionQuotaEntity;
import com.enterprise.platform.billing.mapper.BillingSubscriptionMapper;
import com.enterprise.platform.billing.mapper.BillingSubscriptionQuotaMapper;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationRequest;
import com.enterprise.platform.message.service.NotificationService;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Subscription lifecycle state machine: PENDING -> ACTIVE -> CANCELLED/EXPIRED. Only one
 * PENDING/ACTIVE subscription is allowed per tenant through the tenant-unique active_flag index.
 */
@Service
public class BillingSubscriptionService {

  private static final Logger log = LoggerFactory.getLogger(BillingSubscriptionService.class);
  private static final DateTimeFormatter NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

  private final BillingSubscriptionMapper subscriptionMapper;
  private final BillingSubscriptionQuotaMapper quotaMapper;
  private final BillingPlanService planService;
  private final BillingEventService eventService;
  private final NotificationService notificationService;

  public BillingSubscriptionService(
      BillingSubscriptionMapper subscriptionMapper,
      BillingSubscriptionQuotaMapper quotaMapper,
      BillingPlanService planService,
      BillingEventService eventService,
      NotificationService notificationService) {
    this.subscriptionMapper = subscriptionMapper;
    this.quotaMapper = quotaMapper;
    this.planService = planService;
    this.eventService = eventService;
    this.notificationService = notificationService;
  }

  public PageResult<SubscriptionView> list(
      long page, long size, String status, Long planId, String keyword) {
    QueryWrapper<BillingSubscriptionEntity> wrapper =
        new QueryWrapper<BillingSubscriptionEntity>().eq("tenant_id", tenantId());
    if (status != null && !status.isBlank()) {
      wrapper.eq("status", status.trim().toUpperCase(Locale.ROOT));
    }
    if (planId != null) {
      wrapper.eq("plan_id", planId);
    }
    if (keyword != null && !keyword.isBlank()) {
      String kw = keyword.trim();
      wrapper.and(w -> w.like("subscription_no", kw).or().like("plan_name", kw));
    }
    wrapper.orderByDesc("id");
    Page<BillingSubscriptionEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<BillingSubscriptionEntity> result = subscriptionMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public SubscriptionView get(long id) {
    return view(requireSubscription(id));
  }

  public BillingSubscriptionEntity requireSubscription(long id) {
    BillingSubscriptionEntity entity = subscriptionMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "订阅不存在或无权访问");
    }
    return entity;
  }

  @Transactional
  public SubscriptionView create(SubscriptionCreateRequest request) {
    BillingPlanEntity plan = planService.requirePlan(request.planId());
    if (!"ENABLED".equals(plan.getStatus())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "套餐已停用，不能开通订阅");
    }
    Long active =
        subscriptionMapper.selectCount(
            new QueryWrapper<BillingSubscriptionEntity>()
                .eq("tenant_id", tenantId())
                .eq("active_flag", 1));
    if (active != null && active > 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "当前租户已存在待生效/生效中的订阅；请续费、变更或取消后再开通");
    }
    LocalDateTime now = LocalDateTime.now();
    LocalDateTime startAt =
        (request.startAt() == null ? now : request.startAt())
            .truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    LocalDateTime endAt = startAt.plusMonths(cycleMonths(plan.getBillingCycle()));
    BillingSubscriptionEntity entity = new BillingSubscriptionEntity();
    entity.setTenantId(tenantId());
    entity.setSubscriptionNo(
        "SUB"
            + NO_TIME.format(now)
            + UUID.randomUUID().toString().substring(0, 4).toUpperCase(Locale.ROOT));
    entity.setPlanId(plan.getId());
    entity.setPlanVersion(plan.getPlanVersion());
    entity.setPlanName(plan.getPlanName());
    entity.setBillingCycle(plan.getBillingCycle());
    entity.setStatus(startAt.isAfter(now) ? "PENDING" : "ACTIVE");
    entity.setStartAt(startAt);
    entity.setEndAt(endAt);
    entity.setAutoRenew(Boolean.TRUE.equals(request.autoRenew()) ? 1 : 0);
    entity.setCurrency(plan.getCurrency());
    entity.setPrice(plan.getPrice());
    entity.setOveragePolicy(plan.getOveragePolicy());
    entity.setActiveFlag(1);
    entity.setRemark(request.remark());
    entity.setVersion(0);
    subscriptionMapper.insert(entity);
    insertQuotasFromPlan(entity.getId(), plan);
    eventService.record(
        "SUBSCRIPTION_CREATED",
        "SUBSCRIPTION",
        entity.getId(),
        "SUBSCRIPTION_CREATED:" + entity.getSubscriptionNo(),
        entity.getPrice(),
        entity.getCurrency(),
        detail(
            "subscriptionNo",
            entity.getSubscriptionNo(),
            "planId",
            plan.getId(),
            "planVersion",
            plan.getPlanVersion(),
            "status",
            entity.getStatus()));
    return view(entity);
  }

  /** PENDING -> ACTIVE. */
  @Transactional
  public SubscriptionView activate(long id) {
    BillingSubscriptionEntity entity = requireSubscription(id);
    if (!"PENDING".equals(entity.getStatus())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "仅待生效订阅可激活，当前状态：" + entity.getStatus());
    }
    if (entity.getStartAt().isAfter(LocalDateTime.now())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "尚未到订阅生效时间，不能提前激活");
    }
    entity.setStatus("ACTIVE");
    entity.setActiveFlag(1);
    int rows = subscriptionMapper.updateById(entity);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "订阅状态已被并发修改，请刷新后重试");
    }
    eventService.record(
        "SUBSCRIPTION_ACTIVATED",
        "SUBSCRIPTION",
        entity.getId(),
        "SUBSCRIPTION_ACTIVATED:" + entity.getId(),
        entity.getPrice(),
        entity.getCurrency(),
        detail("subscriptionNo", entity.getSubscriptionNo()));
    return view(entity);
  }

  /** ACTIVE/PENDING -> CANCELLED; releases the tenant active slot. */
  @Transactional
  public SubscriptionView cancel(long id, SubscriptionCancelRequest request) {
    BillingSubscriptionEntity entity = requireSubscription(id);
    requireStatus(entity, "PENDING", "ACTIVE");
    LocalDateTime now = LocalDateTime.now();
    entity.setStatus("CANCELLED");
    entity.setActiveFlag(null);
    entity.setCancelAt(now);
    entity.setCancelledAt(now);
    if (request != null && request.reason() != null) {
      entity.setRemark(request.reason());
    }
    int rows = subscriptionMapper.updateById(entity);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "订阅状态已被并发修改，请刷新后重试");
    }
    eventService.record(
        "SUBSCRIPTION_CANCELLED",
        "SUBSCRIPTION",
        entity.getId(),
        "SUBSCRIPTION_CANCELLED:" + entity.getId(),
        entity.getPrice(),
        entity.getCurrency(),
        detail("subscriptionNo", entity.getSubscriptionNo(), "reason", entity.getRemark()));
    return view(entity);
  }

  /** Extends end_at by one cycle while ACTIVE. */
  @Transactional
  public SubscriptionView renew(long id) {
    BillingSubscriptionEntity entity = requireSubscription(id);
    if (!"ACTIVE".equals(entity.getStatus())) {
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR, "仅生效中的订阅可续费，当前状态：" + entity.getStatus());
    }
    LocalDateTime newEnd = entity.getEndAt().plusMonths(cycleMonths(entity.getBillingCycle()));
    entity.setEndAt(newEnd);
    int rows = subscriptionMapper.updateById(entity);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "订阅状态已被并发修改，请刷新后重试");
    }
    eventService.record(
        "SUBSCRIPTION_RENEWED",
        "SUBSCRIPTION",
        entity.getId(),
        "SUBSCRIPTION_RENEWED:" + entity.getId() + ":" + newEnd,
        entity.getPrice(),
        entity.getCurrency(),
        detail("subscriptionNo", entity.getSubscriptionNo(), "newEndAt", newEnd.toString()));
    notifyUser(
        entity.getCreatedBy(),
        "订阅已续费",
        "订阅 " + entity.getSubscriptionNo() + " 已续费，新到期时间：" + newEnd,
        "/billing/subscription");
    return view(entity);
  }

  /** PENDING/ACTIVE -> new plan snapshot; quotas reset to the new plan version. */
  @Transactional
  public SubscriptionView changePlan(long id, long planId) {
    BillingSubscriptionEntity entity = requireSubscription(id);
    requireStatus(entity, "PENDING", "ACTIVE");
    BillingPlanEntity plan = planService.requirePlan(planId);
    if (!"ENABLED".equals(plan.getStatus())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "目标套餐已停用，不能变更");
    }
    entity.setPlanId(plan.getId());
    entity.setPlanVersion(plan.getPlanVersion());
    entity.setPlanName(plan.getPlanName());
    entity.setBillingCycle(plan.getBillingCycle());
    entity.setPrice(plan.getPrice());
    entity.setCurrency(plan.getCurrency());
    entity.setOveragePolicy(plan.getOveragePolicy());
    entity.setEndAt(entity.getStartAt().plusMonths(cycleMonths(plan.getBillingCycle())));
    int rows = subscriptionMapper.updateById(entity);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "订阅状态已被并发修改，请刷新后重试");
    }
    quotaMapper.delete(
        new QueryWrapper<BillingSubscriptionQuotaEntity>()
            .eq("tenant_id", tenantId())
            .eq("subscription_id", id));
    insertQuotasFromPlan(id, plan);
    eventService.record(
        "SUBSCRIPTION_CHANGED",
        "SUBSCRIPTION",
        entity.getId(),
        "SUBSCRIPTION_CHANGED:" + entity.getId() + ":v" + entity.getVersion(),
        entity.getPrice(),
        entity.getCurrency(),
        detail(
            "subscriptionNo",
            entity.getSubscriptionNo(),
            "planId",
            plan.getId(),
            "planVersion",
            plan.getPlanVersion()));
    return view(entity);
  }

  /**
   * Periodic tick driven by the reused JobScheduler: activates due PENDING subscriptions, renews
   * auto-renew ACTIVE subscriptions and expires the rest. Returns counts for the job log.
   */
  @Transactional
  public DueResult processDue() {
    LocalDateTime now = LocalDateTime.now();
    int activated = 0;
    int renewed = 0;
    int expired = 0;
    List<BillingSubscriptionEntity> pending =
        subscriptionMapper.selectList(
            new QueryWrapper<BillingSubscriptionEntity>()
                .eq("tenant_id", tenantId())
                .eq("status", "PENDING")
                .le("start_at", now));
    for (BillingSubscriptionEntity entity : pending) {
      entity.setStatus("ACTIVE");
      entity.setActiveFlag(1);
      if (subscriptionMapper.updateById(entity) > 0) {
        activated++;
        eventService.record(
            "SUBSCRIPTION_ACTIVATED",
            "SUBSCRIPTION",
            entity.getId(),
            "SUBSCRIPTION_ACTIVATED:" + entity.getId(),
            entity.getPrice(),
            entity.getCurrency(),
            detail("subscriptionNo", entity.getSubscriptionNo(), "trigger", "SCHEDULE"));
      }
    }
    List<BillingSubscriptionEntity> due =
        subscriptionMapper.selectList(
            new QueryWrapper<BillingSubscriptionEntity>()
                .eq("tenant_id", tenantId())
                .eq("status", "ACTIVE")
                .le("end_at", now));
    for (BillingSubscriptionEntity entity : due) {
      if (Integer.valueOf(1).equals(entity.getAutoRenew())) {
        LocalDateTime newEnd = entity.getEndAt().plusMonths(cycleMonths(entity.getBillingCycle()));
        entity.setEndAt(newEnd);
        if (subscriptionMapper.updateById(entity) > 0) {
          renewed++;
          eventService.record(
              "SUBSCRIPTION_AUTO_RENEWED",
              "SUBSCRIPTION",
              entity.getId(),
              "SUBSCRIPTION_AUTO_RENEWED:" + entity.getId() + ":" + newEnd,
              entity.getPrice(),
              entity.getCurrency(),
              detail("subscriptionNo", entity.getSubscriptionNo(), "newEndAt", newEnd.toString()));
        }
      } else {
        entity.setStatus("EXPIRED");
        entity.setActiveFlag(null);
        if (subscriptionMapper.updateById(entity) > 0) {
          expired++;
          eventService.record(
              "SUBSCRIPTION_EXPIRED",
              "SUBSCRIPTION",
              entity.getId(),
              "SUBSCRIPTION_EXPIRED:" + entity.getId() + ":" + entity.getEndAt(),
              entity.getPrice(),
              entity.getCurrency(),
              detail("subscriptionNo", entity.getSubscriptionNo()));
          notifyUser(
              entity.getCreatedBy(),
              "订阅已到期",
              "订阅 " + entity.getSubscriptionNo() + " 已到期，请及时续费或重新开通。",
              "/billing/subscription");
        }
      }
    }
    return new DueResult(activated, renewed, expired);
  }

  public List<BillingSubscriptionQuotaEntity> quotasOf(long subscriptionId) {
    return quotaMapper.selectList(
        new QueryWrapper<BillingSubscriptionQuotaEntity>()
            .eq("tenant_id", tenantId())
            .eq("subscription_id", subscriptionId)
            .orderByAsc("id"));
  }

  public SubscriptionView view(BillingSubscriptionEntity entity) {
    List<SubscriptionQuotaView> quotas =
        quotasOf(entity.getId()).stream()
            .map(
                q ->
                    new SubscriptionQuotaView(
                        q.getMetricCode(),
                        q.getMetricName(),
                        q.getIncludedQuota(),
                        q.getUsedQuota(),
                        q.getOverageQuantity(),
                        q.getOverageUnitPrice(),
                        q.getOveragePolicy()))
            .toList();
    return new SubscriptionView(
        entity.getId(),
        entity.getSubscriptionNo(),
        entity.getPlanId(),
        entity.getPlanVersion(),
        entity.getPlanName(),
        entity.getStatus(),
        entity.getStartAt(),
        entity.getEndAt(),
        Integer.valueOf(1).equals(entity.getAutoRenew()),
        entity.getCancelAt(),
        entity.getCancelledAt(),
        entity.getLastPaidAt(),
        entity.getCurrency(),
        entity.getPrice(),
        entity.getOveragePolicy(),
        quotas,
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }

  private void insertQuotasFromPlan(long subscriptionId, BillingPlanEntity plan) {
    for (BillingPlanQuotaEntity planQuota : planService.quotasOf(plan.getId())) {
      BillingSubscriptionQuotaEntity quota = new BillingSubscriptionQuotaEntity();
      quota.setTenantId(tenantId());
      quota.setSubscriptionId(subscriptionId);
      quota.setMetricCode(planQuota.getMetricCode());
      quota.setMetricName(planQuota.getMetricName());
      quota.setIncludedQuota(planQuota.getIncludedQuota());
      quota.setUsedQuota(java.math.BigDecimal.ZERO.setScale(4));
      quota.setOverageQuantity(java.math.BigDecimal.ZERO.setScale(4));
      quota.setOverageUnitPrice(planQuota.getOverageUnitPrice());
      quota.setOveragePolicy(plan.getOveragePolicy());
      quota.setVersion(0);
      quotaMapper.insert(quota);
    }
  }

  private void requireStatus(BillingSubscriptionEntity entity, String... allowed) {
    for (String status : allowed) {
      if (status.equals(entity.getStatus())) {
        return;
      }
    }
    throw new BusinessException(
        ErrorCode.BUSINESS_ERROR, "非法的订阅状态流转：" + entity.getStatus() + " -> 不允许该操作");
  }

  public static int cycleMonths(String cycle) {
    return "YEAR".equalsIgnoreCase(cycle) ? 12 : 1;
  }

  private void notifyUser(long receiverId, String title, String content, String linkUrl) {
    if (receiverId <= 0) {
      return;
    }
    try {
      notificationService.send(
          new SendNotificationRequest(
              receiverId, "SYSTEM", title, content, List.of("SITE"), null, null, linkUrl));
    } catch (RuntimeException ex) {
      log.warn("Billing notification failed (non-fatal): {}", ex.getMessage());
    }
  }

  private Map<String, Object> detail(Object... pairs) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int i = 0; i + 1 < pairs.length; i += 2) {
      map.put(String.valueOf(pairs[i]), pairs[i + 1]);
    }
    return map;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    return tenantId;
  }

  public record DueResult(int activated, int renewed, int expired) {}
}
