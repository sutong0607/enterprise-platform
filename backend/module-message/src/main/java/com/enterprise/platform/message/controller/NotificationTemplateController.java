package com.enterprise.platform.message.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.message.dto.MessageDtos.TemplateSaveRequest;
import com.enterprise.platform.message.dto.MessageDtos.TemplateView;
import com.enterprise.platform.message.service.NotificationTemplateService;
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
@RequestMapping("/ops/notification-templates")
@Tag(name = "Notification Templates", description = "Notification template CRUD ({{variable}})")
public class NotificationTemplateController {

  private final NotificationTemplateService templateService;

  public NotificationTemplateController(NotificationTemplateService templateService) {
    this.templateService = templateService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('ops:template:list')")
  public Result<PageResult<TemplateView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String channel,
      @RequestParam(required = false) Integer status) {
    return Result.success(templateService.list(page, size, keyword, channel, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:template:list')")
  public Result<TemplateView> get(@PathVariable long id) {
    return Result.success(templateService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('ops:template:create')")
  @AuditLog(module = "ops", action = "template-create", resource = "sys_notification_template")
  public Result<TemplateView> create(@Valid @RequestBody TemplateSaveRequest request) {
    return Result.success(templateService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:template:update')")
  @AuditLog(module = "ops", action = "template-update", resource = "sys_notification_template")
  public Result<TemplateView> update(
      @PathVariable long id, @Valid @RequestBody TemplateSaveRequest request) {
    return Result.success(templateService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:template:delete')")
  @AuditLog(module = "ops", action = "template-delete", resource = "sys_notification_template")
  public Result<Void> delete(@PathVariable long id) {
    templateService.delete(id);
    return Result.success();
  }
}
