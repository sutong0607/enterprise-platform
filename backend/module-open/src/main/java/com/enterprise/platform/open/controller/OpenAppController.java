package com.enterprise.platform.open.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.open.dto.OpenDtos.AppCreatedView;
import com.enterprise.platform.open.dto.OpenDtos.AppSaveRequest;
import com.enterprise.platform.open.dto.OpenDtos.AppView;
import com.enterprise.platform.open.service.OpenAppService;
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
@RequestMapping("/open/apps")
@Tag(name = "Open Apps", description = "AppKey/AppSecret management (secret returned only once)")
public class OpenAppController {

  private final OpenAppService appService;

  public OpenAppController(OpenAppService appService) {
    this.appService = appService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('open:app:list')")
  @Operation(summary = "Page open applications")
  public Result<PageResult<AppView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String status) {
    return Result.success(appService.list(page, size, keyword, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('open:app:list')")
  @Operation(summary = "Application detail (never includes the secret ciphertext/plaintext)")
  public Result<AppView> get(@PathVariable long id) {
    return Result.success(appService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('open:app:create')")
  @AuditLog(module = "open", action = "app-create", resource = "open_app")
  @Operation(summary = "Create an application; the AppSecret is returned exactly once")
  public Result<AppCreatedView> create(@Valid @RequestBody AppSaveRequest request) {
    return Result.success(appService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('open:app:update')")
  @AuditLog(module = "open", action = "app-update", resource = "open_app")
  @Operation(summary = "Update application metadata / callback whitelist / scopes / rate limit")
  public Result<AppView> update(@PathVariable long id, @Valid @RequestBody AppSaveRequest request) {
    return Result.success(appService.update(id, request));
  }

  @PostMapping("/{id}/disable")
  @PreAuthorize("hasAuthority('open:app:update')")
  @AuditLog(module = "open", action = "app-disable", resource = "open_app")
  @Operation(summary = "Disable an application (all signed/OAuth calls are rejected)")
  public Result<AppView> disable(@PathVariable long id) {
    return Result.success(appService.changeStatus(id, "DISABLED"));
  }

  @PostMapping("/{id}/enable")
  @PreAuthorize("hasAuthority('open:app:update')")
  @AuditLog(module = "open", action = "app-enable", resource = "open_app")
  @Operation(summary = "Enable a disabled application")
  public Result<AppView> enable(@PathVariable long id) {
    return Result.success(appService.changeStatus(id, "ENABLED"));
  }

  @PostMapping("/{id}/rotate-secret")
  @PreAuthorize("hasAuthority('open:app:update')")
  @AuditLog(module = "open", action = "app-rotate-secret", resource = "open_app")
  @Operation(
      summary =
          "Rotate AppSecret; the new secret is returned exactly once and the old one stops working")
  public Result<AppCreatedView> rotateSecret(@PathVariable long id) {
    return Result.success(appService.rotateSecret(id));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('open:app:delete')")
  @AuditLog(module = "open", action = "app-delete", resource = "open_app")
  @Operation(summary = "Delete an application")
  public Result<Void> delete(@PathVariable long id) {
    appService.delete(id);
    return Result.success();
  }
}
