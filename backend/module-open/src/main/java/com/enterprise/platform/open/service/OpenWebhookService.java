package com.enterprise.platform.open.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.open.dto.OpenDtos.DeliveryView;
import com.enterprise.platform.open.dto.OpenDtos.WebhookCreatedView;
import com.enterprise.platform.open.dto.OpenDtos.WebhookSaveRequest;
import com.enterprise.platform.open.dto.OpenDtos.WebhookView;
import com.enterprise.platform.open.entity.OpenWebhookDeliveryEntity;
import com.enterprise.platform.open.entity.OpenWebhookEntity;
import com.enterprise.platform.open.mapper.OpenWebhookDeliveryMapper;
import com.enterprise.platform.open.mapper.OpenWebhookMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Webhook subscription management, delivery log queries and manual retry. */
@Service
public class OpenWebhookService {

  private static final Pattern EVENT_TYPE =
      Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)*$|^\\*$");

  private final OpenWebhookMapper webhookMapper;
  private final OpenWebhookDeliveryMapper deliveryMapper;
  private final OpenAppService appService;
  private final OpenCryptoService crypto;
  private final WebhookDispatchService dispatchService;

  public OpenWebhookService(
      OpenWebhookMapper webhookMapper,
      OpenWebhookDeliveryMapper deliveryMapper,
      OpenAppService appService,
      OpenCryptoService crypto,
      WebhookDispatchService dispatchService) {
    this.webhookMapper = webhookMapper;
    this.deliveryMapper = deliveryMapper;
    this.appService = appService;
    this.crypto = crypto;
    this.dispatchService = dispatchService;
  }

  public PageResult<WebhookView> list(
      long page, long size, Long appId, String keyword, String status) {
    QueryWrapper<OpenWebhookEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", tenantId());
    if (appId != null) wrapper.eq("app_id", appId);
    String kw = trim(keyword);
    if (kw != null) wrapper.like("webhook_name", kw);
    String st = trim(status);
    if (st != null) wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<OpenWebhookEntity> result =
        webhookMapper.selectPage(
            new Page<>(Math.max(1, page), Math.max(1, Math.min(size, 100))), wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::toView).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public WebhookView get(long id) {
    return toView(require(id));
  }

  @Transactional
  public WebhookCreatedView create(WebhookSaveRequest request) {
    appService.require(request.appId());
    OpenWebhookEntity entity = new OpenWebhookEntity();
    entity.setTenantId(tenantId());
    entity.setAppId(request.appId());
    entity.setWebhookName(requiredName(request.webhookName()));
    entity.setUrl(validateUrl(request.url()));
    entity.setEventTypes(joinEvents(validateEvents(request.eventTypes())));
    entity.setDescription(trim(request.description()));
    entity.setStatus("ENABLED");
    String secret = crypto.randomSecret("whsec_", 24);
    entity.setSecretCipher(crypto.encrypt(secret));
    webhookMapper.insert(entity);
    return new WebhookCreatedView(toView(entity), secret);
  }

  @Transactional
  public WebhookView update(long id, WebhookSaveRequest request) {
    OpenWebhookEntity entity = require(id);
    appService.require(request.appId());
    entity.setAppId(request.appId());
    entity.setWebhookName(requiredName(request.webhookName()));
    entity.setUrl(validateUrl(request.url()));
    entity.setEventTypes(joinEvents(validateEvents(request.eventTypes())));
    entity.setDescription(trim(request.description()));
    webhookMapper.updateById(entity);
    return toView(require(id));
  }

  @Transactional
  public WebhookView changeStatus(long id, String status) {
    OpenWebhookEntity entity = require(id);
    entity.setStatus(status);
    webhookMapper.updateById(entity);
    return toView(require(id));
  }

  @Transactional
  public void delete(long id) {
    OpenWebhookEntity entity = require(id);
    webhookMapper.deleteById(entity.getId());
  }

  public PageResult<DeliveryView> deliveries(long webhookId, long page, long size, String status) {
    require(webhookId);
    QueryWrapper<OpenWebhookDeliveryEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", tenantId()).eq("webhook_id", webhookId);
    String st = trim(status);
    if (st != null) wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<OpenWebhookDeliveryEntity> result =
        deliveryMapper.selectPage(
            new Page<>(Math.max(1, page), Math.max(1, Math.min(size, 100))), wrapper);
    return PageResult.of(
        result.getRecords().stream().map(OpenWebhookService::toDeliveryView).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public DeliveryView retry(long webhookId, long deliveryId) {
    require(webhookId);
    OpenWebhookDeliveryEntity delivery = deliveryMapper.selectById(deliveryId);
    if (delivery == null
        || delivery.getTenantId() == null
        || !delivery.getTenantId().equals(tenantId())
        || !webhookIdEquals(delivery, webhookId)) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "投递记录不存在");
    }
    if ("SUCCESS".equals(delivery.getStatus())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该投递已成功，无需重试");
    }
    return dispatchService.retry(delivery);
  }

  public OpenWebhookEntity require(long id) {
    OpenWebhookEntity entity = webhookMapper.selectById(id);
    if (entity == null
        || entity.getTenantId() == null
        || !entity.getTenantId().equals(tenantId())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "Webhook 不存在");
    }
    return entity;
  }

  public WebhookView toView(OpenWebhookEntity e) {
    return new WebhookView(
        e.getId(),
        e.getAppId(),
        e.getWebhookName(),
        e.getUrl(),
        OpenAppService.split(e.getEventTypes()),
        e.getStatus(),
        e.getDescription(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public static DeliveryView toDeliveryView(OpenWebhookDeliveryEntity e) {
    return new DeliveryView(
        e.getId(),
        e.getWebhookId(),
        e.getEventId(),
        e.getEventType(),
        e.getStatus(),
        e.getAttempts() == null ? 0 : e.getAttempts(),
        e.getMaxAttempts() == null ? 3 : e.getMaxAttempts(),
        e.getNextRetryAt(),
        e.getLastHttpStatus(),
        e.getLastError(),
        e.getResponseBody(),
        e.getDeliveredAt(),
        e.getCreatedAt());
  }

  private boolean webhookIdEquals(OpenWebhookDeliveryEntity d, long webhookId) {
    return d.getWebhookId() != null && d.getWebhookId() == webhookId;
  }

  private String requiredName(String value) {
    String name = trim(value);
    if (name == null) throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅名称不能为空");
    if (name.length() > 128) throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅名称不能超过 128 个字符");
    return name;
  }

  private String validateUrl(String raw) {
    String url = trim(raw);
    if (url == null) throw new BusinessException(ErrorCode.PARAM_ERROR, "Webhook 地址不能为空");
    if (url.length() > 1000) throw new BusinessException(ErrorCode.PARAM_ERROR, "Webhook 地址过长");
    try {
      URI uri = URI.create(url);
      String scheme = uri.getScheme();
      if (scheme == null
          || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
          || uri.getHost() == null) {
        throw new IllegalArgumentException();
      }
    } catch (RuntimeException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "Webhook 地址必须是合法的 http/https URL");
    }
    return url;
  }

  private List<String> validateEvents(List<String> values) {
    if (values == null || values.isEmpty()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "事件类型不能为空");
    }
    Set<String> out = new LinkedHashSet<>();
    for (String raw : values) {
      String value = trim(raw);
      if (value == null) continue;
      String normalized = value.toLowerCase(Locale.ROOT);
      if (normalized.length() > 64 || !EVENT_TYPE.matcher(normalized).matches()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不合法的事件类型：" + value);
      }
      out.add(normalized);
    }
    if (out.isEmpty()) throw new BusinessException(ErrorCode.PARAM_ERROR, "事件类型不能为空");
    if (out.size() > 50) throw new BusinessException(ErrorCode.PARAM_ERROR, "事件类型最多 50 个");
    return new ArrayList<>(out);
  }

  private String joinEvents(List<String> events) {
    return String.join(",", events);
  }

  private String trim(String value) {
    if (value == null) return null;
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenant = TenantContext.getTenantId();
    if (tenant == null) throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    return tenant;
  }
}
