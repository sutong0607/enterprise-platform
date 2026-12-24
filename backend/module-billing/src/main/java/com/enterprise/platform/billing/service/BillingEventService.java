package com.enterprise.platform.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.billing.entity.BillingEventEntity;
import com.enterprise.platform.billing.mapper.BillingEventMapper;
import com.enterprise.platform.common.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Append-only funds/event ledger. Every funds action writes one event with a tenant-unique bizKey,
 * so a retried action cannot double-post.
 */
@Service
public class BillingEventService {

  private final BillingEventMapper eventMapper;
  private final JsonMapper jsonMapper;

  public BillingEventService(BillingEventMapper eventMapper, JsonMapper jsonMapper) {
    this.eventMapper = eventMapper;
    this.jsonMapper = jsonMapper;
  }

  public void record(
      String eventType,
      String bizType,
      Long bizId,
      String bizKey,
      BigDecimal amount,
      String currency,
      Map<String, Object> detail) {
    BillingEventEntity existing =
        eventMapper.selectOne(
            new QueryWrapper<BillingEventEntity>().eq("biz_key", bizKey).last("LIMIT 1"));
    if (existing != null) {
      return;
    }
    BillingEventEntity entity = new BillingEventEntity();
    entity.setTenantId(TenantContext.getTenantId() == null ? 0L : TenantContext.getTenantId());
    entity.setEventType(eventType);
    entity.setBizType(bizType);
    entity.setBizId(bizId);
    entity.setBizKey(bizKey);
    entity.setAmount(amount);
    entity.setCurrency(currency);
    entity.setOperatorId(TenantContext.getUserId() == null ? 0L : TenantContext.getUserId());
    entity.setOccurredAt(LocalDateTime.now());
    Map<String, Object> safeDetail =
        detail == null ? new LinkedHashMap<>() : new LinkedHashMap<>(detail);
    entity.setDetailJson(jsonMapper.writeValueAsString(safeDetail));
    try {
      eventMapper.insert(entity);
    } catch (DuplicateKeyException ignored) {
      // Concurrent duplicate: the unique biz_key already owns this ledger entry.
    }
  }

  public List<BillingEventEntity> byBiz(String bizType, Long bizId) {
    return eventMapper.selectList(
        new QueryWrapper<BillingEventEntity>()
            .eq("biz_type", bizType)
            .eq("biz_id", bizId)
            .orderByAsc("id"));
  }
}
