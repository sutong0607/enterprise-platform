package com.enterprise.platform.open.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.open.dto.OpenDtos.DeliveryView;
import com.enterprise.platform.open.dto.OpenDtos.WebhookCreatedView;
import com.enterprise.platform.open.dto.OpenDtos.WebhookSaveRequest;
import com.enterprise.platform.open.dto.OpenDtos.WebhookView;
import com.enterprise.platform.open.service.OpenWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/open/webhooks")
@Tag(name = "Open Webhooks", description = "Webhook subscriptions, delivery logs, manual retry")
public class OpenWebhookController {

  private final OpenWebhookService webhookService;

  public OpenWebhookController(OpenWebhookService webhookService) {
    this.webhookService = webhookService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('open:webhook:list')")
  @Operation(summary = "Page webhook subscriptions")
  public Result<PageResult<WebhookView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) Long appId,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String status) {
    return Result.success(webhookService.list(page, size, appId, keyword, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('open:webhook:list')")
  public Result<WebhookView> get(@PathVariable long id) {
    return Result.success(webhookService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('open:webhook:create')")
  @AuditLog(module = "open", action = "webhook-create", resource = "open_webhook")
  @Operation(summary = "Create a webhook subscription; the signing secret is returned exactly once")
  public Result<WebhookCreatedView> create(@Valid @RequestBody WebhookSaveRequest request) {
    return Result.success(webhookService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('open:webhook:update')")
  @AuditLog(module = "open", action = "webhook-update", resource = "open_webhook")
  public Result<WebhookView> update(
      @PathVariable long id, @Valid @RequestBody WebhookSaveRequest request) {
    return Result.success(webhookService.update(id, request));
  }

  @PostMapping("/{id}/disable")
  @PreAuthorize("hasAuthority('open:webhook:update')")
  @AuditLog(module = "open", action = "webhook-disable", resource = "open_webhook")
  public Result<WebhookView> disable(@PathVariable long id) {
    return Result.success(webhookService.changeStatus(id, "DISABLED"));
  }

  @PostMapping("/{id}/enable")
  @PreAuthorize("hasAuthority('open:webhook:update')")
  @AuditLog(module = "open", action = "webhook-enable", resource = "open_webhook")
  public Result<WebhookView> enable(@PathVariable long id) {
    return Result.success(webhookService.changeStatus(id, "ENABLED"));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('open:webhook:delete')")
  @AuditLog(module = "open", action = "webhook-delete", resource = "open_webhook")
  public Result<Void> delete(@PathVariable long id) {
    webhookService.delete(id);
    return Result.success();
  }

  @GetMapping("/{id}/deliveries")
  @PreAuthorize("hasAuthority('open:webhook:list')")
  @Operation(summary = "Page delivery logs with status, attempts, HTTP code and last error")
  public Result<PageResult<DeliveryView>> deliveries(
      @PathVariable long id,
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String status) {
    return Result.success(webhookService.deliveries(id, page, size, status));
  }

  @PostMapping("/{webhookId}/deliveries/{deliveryId}/retry")
  @PreAuthorize("hasAuthority('open:webhook:update')")
  @AuditLog(module = "open", action = "webhook-retry", resource = "open_webhook_delivery")
  @Operation(summary = "Retry a failed/pending delivery immediately; attempts and logs are updated")
  public Result<DeliveryView> retry(@PathVariable long webhookId, @PathVariable long deliveryId) {
    return Result.success(webhookService.retry(webhookId, deliveryId));
  }
}
