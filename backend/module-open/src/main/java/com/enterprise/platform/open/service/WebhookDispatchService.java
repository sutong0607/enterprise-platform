package com.enterprise.platform.open.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.event.BusinessEvent;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.open.config.OpenProperties;
import com.enterprise.platform.open.dto.OpenDtos.DeliveryView;
import com.enterprise.platform.open.entity.OpenWebhookDeliveryEntity;
import com.enterprise.platform.open.entity.OpenWebhookEntity;
import com.enterprise.platform.open.mapper.OpenWebhookDeliveryMapper;
import com.enterprise.platform.open.mapper.OpenWebhookMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creates one delivery per subscribed webhook when a BusinessEvent commits, pushes a signed HTTP
 * request synchronously, and records the outcome. Failures stay PENDING until max attempts with an
 * increasing backoff; after that they become FAILED but remain manually retryable. A scheduled
 * worker retries due deliveries.
 */
@Service
public class WebhookDispatchService {

  private static final Logger log = LoggerFactory.getLogger(WebhookDispatchService.class);
  private static final String SIGNATURE_HEADER = "X-Webhook-Signature";

  private final OpenWebhookMapper webhookMapper;
  private final OpenWebhookDeliveryMapper deliveryMapper;
  private final OpenCryptoService crypto;
  private final OpenProperties properties;
  private final JsonMapper jsonMapper;
  private final JdbcTemplate jdbc;
  private final HttpClient httpClient =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

  public WebhookDispatchService(
      OpenWebhookMapper webhookMapper,
      OpenWebhookDeliveryMapper deliveryMapper,
      OpenCryptoService crypto,
      OpenProperties properties,
      JsonMapper jsonMapper,
      JdbcTemplate jdbc) {
    this.webhookMapper = webhookMapper;
    this.deliveryMapper = deliveryMapper;
    this.crypto = crypto;
    this.properties = properties;
    this.jsonMapper = jsonMapper;
    this.jdbc = jdbc;
  }

  public void onBusinessEvent(BusinessEvent event) {
    CurrentUser previous = TenantContext.get();
    boolean switched = previous == null || previous.tenantId() != event.tenantId();
    if (switched) {
      TenantContext.set(new CurrentUser(0L, event.tenantId(), "open-webhook"));
    }
    try {
      List<OpenWebhookEntity> webhooks =
          webhookMapper.selectList(
              new QueryWrapper<OpenWebhookEntity>()
                  .eq("tenant_id", event.tenantId())
                  .eq("status", "ENABLED"));
      for (OpenWebhookEntity webhook : webhooks) {
        if (!subscribed(webhook, event.eventType())) continue;
        createAndAttempt(event, webhook);
      }
    } finally {
      if (switched) TenantContext.set(previous);
    }
  }

  private boolean subscribed(OpenWebhookEntity webhook, String eventType) {
    for (String item : OpenAppService.split(webhook.getEventTypes())) {
      if ("*".equals(item) || item.equalsIgnoreCase(eventType)) return true;
    }
    return false;
  }

  private void createAndAttempt(BusinessEvent event, OpenWebhookEntity webhook) {
    String eventId = UUID.randomUUID().toString();
    Map<String, Object> envelope = new LinkedHashMap<>();
    envelope.put("id", eventId);
    envelope.put("type", event.eventType());
    envelope.put("occurredAt", event.occurredAt().toString());
    envelope.put("aggregateType", event.aggregateType());
    envelope.put("aggregateId", event.aggregateId());
    envelope.put("title", event.title());
    envelope.put("summary", event.summary());
    envelope.put("data", event.payload());
    OpenWebhookDeliveryEntity delivery = new OpenWebhookDeliveryEntity();
    delivery.setTenantId(event.tenantId());
    delivery.setWebhookId(webhook.getId());
    delivery.setEventId(eventId);
    delivery.setEventType(event.eventType());
    delivery.setPayloadJson(jsonMapper.writeValueAsString(envelope));
    delivery.setStatus("PENDING");
    delivery.setAttempts(0);
    delivery.setMaxAttempts(properties.getWebhookMaxAttempts());
    delivery.setNextRetryAt(LocalDateTime.now());
    deliveryMapper.insert(delivery);
    attempt(delivery, webhook);
  }

  /** Manual retry from the management API; allowed for PENDING and FAILED deliveries. */
  public DeliveryView retry(OpenWebhookDeliveryEntity delivery) {
    OpenWebhookEntity webhook = webhookMapper.selectById(delivery.getWebhookId());
    if (webhook == null) throw new BusinessException(ErrorCode.NOT_FOUND, "Webhook 不存在");
    delivery.setNextRetryAt(LocalDateTime.now());
    deliveryMapper.updateById(delivery);
    OpenWebhookDeliveryEntity updated = deliveryMapper.selectById(delivery.getId());
    attempt(updated, webhook);
    return OpenWebhookService.toDeliveryView(deliveryMapper.selectById(delivery.getId()));
  }

  /** Called by the scheduled worker; the tenant was selected without a tenant interceptor. */
  public void retryDue() {
    List<Map<String, Object>> due =
        jdbc.queryForList(
            "SELECT id, tenant_id FROM open_webhook_delivery WHERE deleted = 0 AND status = 'PENDING' "
                + "AND next_retry_at IS NOT NULL AND next_retry_at <= CURRENT_TIMESTAMP(3) "
                + "AND attempts < max_attempts ORDER BY next_retry_at LIMIT ?",
            properties.getWebhookRetryBatchSize());
    for (Map<String, Object> row : due) {
      long id = ((Number) row.get("id")).longValue();
      long tenant = ((Number) row.get("tenant_id")).longValue();
      CurrentUser previous = TenantContext.get();
      TenantContext.set(new CurrentUser(0L, tenant, "open-webhook-scheduler"));
      try {
        OpenWebhookDeliveryEntity delivery = deliveryMapper.selectById(id);
        if (delivery == null || !"PENDING".equals(delivery.getStatus())) continue;
        if (delivery.getNextRetryAt() != null
            && delivery.getNextRetryAt().isAfter(LocalDateTime.now())) {
          continue;
        }
        OpenWebhookEntity webhook = webhookMapper.selectById(delivery.getWebhookId());
        if (webhook == null) continue;
        attempt(delivery, webhook);
      } catch (RuntimeException ex) {
        log.warn("Retry of webhook delivery {} failed unexpectedly: {}", id, ex.getMessage());
      } finally {
        TenantContext.set(previous);
      }
    }
  }

  @Scheduled(
      fixedDelayString = "${platform.open.webhook-retry-interval-ms:30000}",
      initialDelayString = "${platform.open.webhook-retry-interval-ms:30000}")
  public void scheduledRetry() {
    try {
      retryDue();
    } catch (RuntimeException ex) {
      log.warn("Webhook retry scan failed: {}", ex.getMessage());
    }
  }

  private void attempt(OpenWebhookDeliveryEntity delivery, OpenWebhookEntity webhook) {
    int attempts = delivery.getAttempts() == null ? 0 : delivery.getAttempts();
    int maxAttempts =
        delivery.getMaxAttempts() == null
            ? properties.getWebhookMaxAttempts()
            : delivery.getMaxAttempts();
    attempts++;
    delivery.setAttempts(attempts);
    Integer status = null;
    String responseBody = null;
    String error = null;
    try {
      String secret = crypto.decrypt(webhook.getSecretCipher());
      long timestamp = System.currentTimeMillis() / 1000L;
      String signature =
          "sha256=" + crypto.hmacSha256Hex(secret, timestamp + "." + delivery.getPayloadJson());
      HttpRequest request =
          HttpRequest.newBuilder(URI.create(webhook.getUrl()))
              .timeout(Duration.ofSeconds(Math.max(1, properties.getWebhookTimeoutSeconds())))
              .header("Content-Type", "application/json")
              .header("User-Agent", "EnterprisePlatform-Webhook/1.0")
              .header("X-Webhook-Id", String.valueOf(webhook.getId()))
              .header("X-Webhook-Event", delivery.getEventType())
              .header("X-Webhook-Delivery", String.valueOf(delivery.getId()))
              .header("X-Webhook-Timestamp", String.valueOf(timestamp))
              .header(SIGNATURE_HEADER, signature)
              .POST(
                  HttpRequest.BodyPublishers.ofString(
                      delivery.getPayloadJson(), StandardCharsets.UTF_8))
              .build();
      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      status = response.statusCode();
      responseBody = truncate(response.body(), 1000);
      if (status < 200 || status >= 300) {
        error = "HTTP " + status;
      }
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      error = "请求被中断";
    } catch (Exception ex) {
      error =
          truncate(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage(), 1000);
    }
    delivery.setLastHttpStatus(status);
    delivery.setResponseBody(responseBody);
    delivery.setLastError(error);
    if (error == null) {
      delivery.setStatus("SUCCESS");
      delivery.setDeliveredAt(LocalDateTime.now());
      delivery.setNextRetryAt(null);
    } else {
      delivery.setStatus(attempts >= maxAttempts ? "FAILED" : "PENDING");
      delivery.setDeliveredAt(null);
      delivery.setNextRetryAt(
          attempts >= maxAttempts
              ? null
              : LocalDateTime.now()
                  .plusSeconds(Math.max(1, properties.getWebhookRetryDelaySeconds()) * attempts));
    }
    deliveryMapper.updateById(delivery);
  }

  private String truncate(String value, int max) {
    if (value == null) return null;
    return value.length() <= max ? value : value.substring(0, max);
  }
}
