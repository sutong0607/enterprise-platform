package com.enterprise.platform.open.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

/** Request/response payloads of the Stage 12-1 open-platform module. */
public final class OpenDtos {

  private OpenDtos() {}

  public record AppSaveRequest(
      @NotBlank(message = "应用名称不能为空") @Size(max = 128, message = "应用名称不能超过 128 个字符") String appName,
      @Size(max = 500, message = "说明不能超过 500 个字符") String description,
      List<@Size(max = 512) String> redirectUris,
      List<@Size(max = 64) String> scopes,
      @Min(value = 1, message = "限流次数最小为 1") @Max(value = 100000, message = "限流次数最大为 100000") Integer rateLimitPerMinute,
      Long ownerId) {}

  public record AppView(
      Long id,
      String appName,
      String appKey,
      String secretPrefix,
      String description,
      List<String> redirectUris,
      List<String> scopes,
      int rateLimitPerMinute,
      String status,
      Long ownerId,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record AppCreatedView(AppView app, String appSecret) {}

  public record WebhookSaveRequest(
      @NotNull(message = "appId 不能为空") Long appId,
      @NotBlank(message = "订阅名称不能为空") @Size(max = 128, message = "订阅名称不能超过 128 个字符") String webhookName,
      @NotBlank(message = "Webhook 地址不能为空") @Size(max = 1000, message = "Webhook 地址不能超过 1000 个字符") String url,
      @NotEmpty(message = "事件类型不能为空") List<@Size(max = 64) String> eventTypes,
      @Size(max = 500, message = "说明不能超过 500 个字符") String description) {}

  public record WebhookView(
      Long id,
      Long appId,
      String webhookName,
      String url,
      List<String> eventTypes,
      String status,
      String description,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record WebhookCreatedView(WebhookView webhook, String secret) {}

  public record DeliveryView(
      Long id,
      Long webhookId,
      String eventId,
      String eventType,
      String status,
      int attempts,
      int maxAttempts,
      LocalDateTime nextRetryAt,
      Integer lastHttpStatus,
      String lastError,
      String responseBody,
      LocalDateTime deliveredAt,
      LocalDateTime createdAt) {}

  public record TokenResponse(
      String accessToken, String tokenType, long expiresIn, String scope, String appKey) {}

  public record AuthorizeRequest(
      @NotBlank(message = "appKey 不能为空") String appKey,
      @NotBlank(message = "redirectUri 不能为空") String redirectUri,
      List<String> scopes,
      String state) {}

  public record AuthorizeResponse(String code, String redirectUri, String state, long expiresIn) {}

  public record TokenRequest(
      @NotBlank(message = "grantType 不能为空") String grantType,
      @NotBlank(message = "appKey 不能为空") String appKey,
      @NotBlank(message = "appSecret 不能为空") String appSecret,
      @NotBlank(message = "code 不能为空") String code,
      @NotBlank(message = "redirectUri 不能为空") String redirectUri) {}
}
