package com.enterprise.platform.message.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.message.dto.MessageDtos.NotificationView;
import com.enterprise.platform.message.dto.MessageDtos.PreferenceItem;
import com.enterprise.platform.message.dto.MessageDtos.PreferenceView;
import com.enterprise.platform.message.dto.MessageDtos.ReadAllResult;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationRequest;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationResult;
import com.enterprise.platform.message.dto.MessageDtos.UnreadCountView;
import com.enterprise.platform.message.service.NotificationPreferenceService;
import com.enterprise.platform.message.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notifications")
@Tag(name = "Notifications", description = "Personal inbox, subscription preferences and sending")
public class NotificationController {

  private final NotificationService notificationService;
  private final NotificationPreferenceService preferenceService;

  public NotificationController(
      NotificationService notificationService, NotificationPreferenceService preferenceService) {
    this.notificationService = notificationService;
    this.preferenceService = preferenceService;
  }

  @GetMapping
  @Operation(summary = "My in-app notifications (authenticated self-scope, channel SITE)")
  public Result<PageResult<NotificationView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) Integer isRead,
      @RequestParam(required = false) String notificationType) {
    return Result.success(notificationService.listMine(page, size, isRead, notificationType));
  }

  @GetMapping("/unread-count")
  @Operation(summary = "My unread in-app notification count")
  public Result<UnreadCountView> unreadCount() {
    return Result.success(new UnreadCountView(notificationService.unreadCount()));
  }

  @PostMapping("/{id}/read")
  @Operation(summary = "Mark one of my notifications as read (idempotent)")
  public Result<NotificationView> markRead(@PathVariable long id) {
    return Result.success(notificationService.markRead(id));
  }

  @PostMapping("/read-all")
  @Operation(summary = "Mark all my unread in-app notifications as read")
  public Result<ReadAllResult> markAllRead() {
    return Result.success(notificationService.markAllRead());
  }

  @GetMapping("/preferences")
  @Operation(summary = "My subscription matrix (notification type x channel), defaults on")
  public Result<List<PreferenceView>> preferences() {
    return Result.success(preferenceService.list());
  }

  @PutMapping("/preferences")
  @Operation(summary = "Upsert my subscription preferences for the supplied type/channel pairs")
  public Result<List<PreferenceView>> updatePreferences(@RequestBody List<PreferenceItem> items) {
    return Result.success(preferenceService.update(items));
  }

  @PostMapping("/send")
  @PreAuthorize("hasAuthority('ops:notification:send')")
  @AuditLog(module = "ops", action = "notification-send", resource = "sys_notification")
  @Operation(summary = "Send an in-app and/or mock email/SMS notification to one user")
  public Result<SendNotificationResult> send(@Valid @RequestBody SendNotificationRequest request) {
    return Result.success(notificationService.send(request));
  }

  // ------------------------------------------------------------------ admin list

  @GetMapping("/admin/list")
  @PreAuthorize("hasAuthority('ops:notification:list')")
  @Operation(summary = "Admin list of notifications in the current tenant with filters")
  public Result<PageResult<NotificationView>> adminList(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) Long receiverId,
      @RequestParam(required = false) Integer isRead,
      @RequestParam(required = false) String notificationType,
      @RequestParam(required = false) String channel) {
    return Result.success(
        notificationService.adminList(page, size, receiverId, isRead, notificationType, channel));
  }

  @PostMapping("/admin/{id}/read")
  @PreAuthorize("hasAuthority('ops:notification:read')")
  @Operation(summary = "Admin mark a notification as read")
  public Result<NotificationView> adminMarkRead(@PathVariable long id) {
    return Result.success(notificationService.adminMarkRead(id));
  }
}
