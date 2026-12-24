package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.billing.dto.BillingDtos.PlanQuotaSaveRequest;
import com.enterprise.platform.billing.dto.BillingDtos.PlanQuotaView;
import com.enterprise.platform.billing.dto.BillingDtos.PlanSaveRequest;
import com.enterprise.platform.billing.dto.BillingDtos.PlanView;
import com.enterprise.platform.billing.entity.BillingPlanEntity;
import com.enterprise.platform.billing.entity.BillingPlanQuotaEntity;
import com.enterprise.platform.billing.entity.BillingSubscriptionEntity;
import com.enterprise.platform.billing.mapper.BillingPlanMapper;
import com.enterprise.platform.billing.mapper.BillingPlanQuotaMapper;
import com.enterprise.platform.billing.mapper.BillingSubscriptionMapper;
import com.enterprise.platform.billing.support.BillingMoney;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Plan CRUD with quota items. Every update bumps plan_version so subscriptions keep snapshots. */
@Service
public class BillingPlanService {

  private final BillingPlanMapper planMapper;
  private final BillingPlanQuotaMapper quotaMapper;
  private final BillingSubscriptionMapper subscriptionMapper;
  private final BillingEventService eventService;

  public BillingPlanService(
      BillingPlanMapper planMapper,
      BillingPlanQuotaMapper quotaMapper,
      BillingSubscriptionMapper subscriptionMapper,
      BillingEventService eventService) {
    this.planMapper = planMapper;
    this.quotaMapper = quotaMapper;
    this.subscriptionMapper = subscriptionMapper;
    this.eventService = eventService;
  }

  public PageResult<PlanView> list(long page, long size, String keyword, String status) {
    QueryWrapper<BillingPlanEntity> wrapper =
        new QueryWrapper<BillingPlanEntity>().eq("tenant_id", tenantId());
    if (keyword != null && !keyword.isBlank()) {
      String kw = keyword.trim();
      wrapper.and(w -> w.like("plan_name", kw).or().like("plan_code", kw));
    }
    if (status != null && !status.isBlank()) {
      wrapper.eq("status", status.trim().toUpperCase(Locale.ROOT));
    }
    wrapper.orderByDesc("id");
    Page<BillingPlanEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<BillingPlanEntity> result = planMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public PlanView get(long id) {
    return view(requirePlan(id));
  }

  public BillingPlanEntity requirePlan(long id) {
    BillingPlanEntity plan = planMapper.selectById(id);
    if (plan == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "套餐不存在或无权访问");
    }
    return plan;
  }

  public List<BillingPlanQuotaEntity> quotasOf(long planId) {
    return quotaMapper.selectList(
        new QueryWrapper<BillingPlanQuotaEntity>()
            .eq("tenant_id", tenantId())
            .eq("plan_id", planId)
            .orderByAsc("sort_no")
            .orderByAsc("id"));
  }

  @Transactional
  public PlanView create(PlanSaveRequest request) {
    String planCode = request.planCode().trim();
    Long exists =
        planMapper.selectCount(
            new QueryWrapper<BillingPlanEntity>()
                .eq("tenant_id", tenantId())
                .eq("plan_code", planCode));
    if (exists != null && exists > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "套餐编码已存在");
    }
    List<PlanQuotaSaveRequest> quotas = validatedQuotas(request.quotas());
    BillingPlanEntity entity = new BillingPlanEntity();
    entity.setTenantId(tenantId());
    entity.setPlanCode(planCode);
    apply(entity, request);
    entity.setPlanVersion(1);
    planMapper.insert(entity);
    insertQuotas(entity.getId(), quotas);
    eventService.record(
        "PLAN_CREATED",
        "PLAN",
        entity.getId(),
        "PLAN_CREATED:" + entity.getId(),
        entity.getPrice(),
        entity.getCurrency(),
        detail("planCode", entity.getPlanCode(), "planVersion", entity.getPlanVersion()));
    return view(entity);
  }

  @Transactional
  public PlanView update(long id, PlanSaveRequest request) {
    BillingPlanEntity entity = requirePlan(id);
    String planCode = request.planCode().trim();
    if (!planCode.equals(entity.getPlanCode())) {
      Long exists =
          planMapper.selectCount(
              new QueryWrapper<BillingPlanEntity>()
                  .eq("tenant_id", tenantId())
                  .eq("plan_code", planCode)
                  .ne("id", id));
      if (exists != null && exists > 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "套餐编码已存在");
      }
    }
    List<PlanQuotaSaveRequest> quotas = validatedQuotas(request.quotas());
    apply(entity, request);
    entity.setPlanCode(planCode);
    entity.setPlanVersion((entity.getPlanVersion() == null ? 1 : entity.getPlanVersion()) + 1);
    int rows = planMapper.updateById(entity);
    if (rows == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "套餐已被修改，请刷新后重试");
    }
    // Replace quota items wholesale; existing subscriptions keep their own quota snapshots.
    quotaMapper.delete(
        new QueryWrapper<BillingPlanQuotaEntity>().eq("tenant_id", tenantId()).eq("plan_id", id));
    insertQuotas(id, quotas);
    eventService.record(
        "PLAN_UPDATED",
        "PLAN",
        entity.getId(),
        "PLAN_UPDATED:" + entity.getId() + ":v" + entity.getPlanVersion(),
        entity.getPrice(),
        entity.getCurrency(),
        detail("planCode", entity.getPlanCode(), "planVersion", entity.getPlanVersion()));
    return view(entity);
  }

  @Transactional
  public void delete(long id) {
    BillingPlanEntity entity = requirePlan(id);
    Long active =
        subscriptionMapper.selectCount(
            new QueryWrapper<BillingSubscriptionEntity>()
                .eq("tenant_id", tenantId())
                .eq("plan_id", id)
                .in("status", "PENDING", "ACTIVE"));
    if (active != null && active > 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "套餐存在待生效/生效中的订阅，不能删除；请先取消或变更订阅");
    }
    planMapper.deleteById(id);
    quotaMapper.delete(
        new QueryWrapper<BillingPlanQuotaEntity>().eq("tenant_id", tenantId()).eq("plan_id", id));
    eventService.record(
        "PLAN_DELETED",
        "PLAN",
        entity.getId(),
        "PLAN_DELETED:" + entity.getId(),
        entity.getPrice(),
        entity.getCurrency(),
        detail("planCode", entity.getPlanCode()));
  }

  // ------------------------------------------------------------------ helpers

  private void apply(BillingPlanEntity entity, PlanSaveRequest request) {
    entity.setPlanName(request.planName().trim());
    entity.setDescription(request.description());
    entity.setBillingCycle(request.billingCycle());
    entity.setPrice(BillingMoney.amount(request.price()));
    entity.setCurrency(
        request.currency() == null || request.currency().isBlank()
            ? "CNY"
            : request.currency().trim().toUpperCase(Locale.ROOT));
    entity.setOveragePolicy(
        request.overagePolicy() == null || request.overagePolicy().isBlank()
            ? "REJECT"
            : request.overagePolicy());
    entity.setStatus(
        request.status() == null || request.status().isBlank() ? "ENABLED" : request.status());
  }

  private List<PlanQuotaSaveRequest> validatedQuotas(List<PlanQuotaSaveRequest> quotas) {
    if (quotas == null) {
      return List.of();
    }
    Set<String> seen = new HashSet<>();
    List<PlanQuotaSaveRequest> result = new ArrayList<>();
    for (PlanQuotaSaveRequest quota : quotas) {
      String code = quota.metricCode().trim();
      if (!seen.add(code)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "计量指标重复：" + code);
      }
      result.add(
          new PlanQuotaSaveRequest(
              code,
              quota.metricName().trim(),
              BillingMoney.amount(quota.includedQuota()),
              BillingMoney.amount(quota.overageUnitPrice()),
              quota.sortNo() == null ? result.size() : quota.sortNo()));
    }
    return result;
  }

  private void insertQuotas(long planId, List<PlanQuotaSaveRequest> quotas) {
    int index = 0;
    for (PlanQuotaSaveRequest quota : quotas) {
      BillingPlanQuotaEntity entity = new BillingPlanQuotaEntity();
      entity.setTenantId(tenantId());
      entity.setPlanId(planId);
      entity.setMetricCode(quota.metricCode());
      entity.setMetricName(quota.metricName());
      entity.setIncludedQuota(quota.includedQuota());
      entity.setOverageUnitPrice(quota.overageUnitPrice());
      entity.setSortNo(quota.sortNo() == null ? index : quota.sortNo());
      entity.setVersion(0);
      quotaMapper.insert(entity);
      index++;
    }
  }

  private PlanView view(BillingPlanEntity entity) {
    List<PlanQuotaView> quotas =
        quotasOf(entity.getId()).stream()
            .map(
                q ->
                    new PlanQuotaView(
                        q.getMetricCode(),
                        q.getMetricName(),
                        q.getIncludedQuota(),
                        q.getOverageUnitPrice(),
                        q.getSortNo()))
            .toList();
    return new PlanView(
        entity.getId(),
        entity.getPlanCode(),
        entity.getPlanName(),
        entity.getDescription(),
        entity.getBillingCycle(),
        entity.getPrice(),
        entity.getCurrency(),
        entity.getOveragePolicy(),
        entity.getStatus(),
        entity.getPlanVersion(),
        quotas,
        entity.getCreatedAt(),
        entity.getUpdatedAt());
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
}
