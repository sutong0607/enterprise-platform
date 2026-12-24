package com.enterprise.platform.billing.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.billing.dto.BillingDtos.EventView;
import com.enterprise.platform.billing.entity.BillingEventEntity;
import com.enterprise.platform.billing.mapper.BillingEventMapper;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/billing/events")
@Tag(name = "Billing Events", description = "Append-only funds/audit ledger (billing_event)")
public class BillingEventController {

  private final BillingEventMapper eventMapper;

  public BillingEventController(BillingEventMapper eventMapper) {
    this.eventMapper = eventMapper;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('billing:event:list')")
  @Operation(summary = "Page funds/billing events")
  public Result<PageResult<EventView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String eventType,
      @RequestParam(required = false) String bizType,
      @RequestParam(required = false) Long bizId,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime to) {
    QueryWrapper<BillingEventEntity> wrapper =
        new QueryWrapper<BillingEventEntity>().eq("tenant_id", TenantContext.getTenantId());
    if (eventType != null && !eventType.isBlank()) {
      wrapper.eq("event_type", eventType.trim());
    }
    if (bizType != null && !bizType.isBlank()) {
      wrapper.eq("biz_type", bizType.trim());
    }
    if (bizId != null) {
      wrapper.eq("biz_id", bizId);
    }
    if (from != null) {
      wrapper.ge("occurred_at", from);
    }
    if (to != null) {
      wrapper.le("occurred_at", to);
    }
    wrapper.orderByDesc("id");
    Page<BillingEventEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<BillingEventEntity> result = eventMapper.selectPage(query, wrapper);
    return Result.success(
        PageResult.of(
            result.getRecords().stream()
                .map(
                    e ->
                        new EventView(
                            e.getId(),
                            e.getEventType(),
                            e.getBizType(),
                            e.getBizId(),
                            e.getBizKey(),
                            e.getAmount(),
                            e.getCurrency(),
                            e.getDetailJson(),
                            e.getOperatorId(),
                            e.getOccurredAt(),
                            e.getCreatedAt()))
                .toList(),
            result.getTotal(),
            result.getCurrent(),
            result.getSize()));
  }
}
