package com.enterprise.platform.iam.admin.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.iam.admin.dto.ConfigDtos.ConfigView;
import com.enterprise.platform.iam.admin.dto.ConfigDtos.SaveRequest;
import com.enterprise.platform.iam.admin.service.ConfigAdminService;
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
@RequestMapping("/system/configs")
@Tag(name = "Configs", description = "Tenant system parameters (sys_config)")
public class ConfigAdminController {

  private final ConfigAdminService configAdminService;

  public ConfigAdminController(ConfigAdminService configAdminService) {
    this.configAdminService = configAdminService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:config:list')")
  @Operation(summary = "Page system parameters with keyword/isSystem filters and sorting")
  public Result<PageResult<ConfigView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) Integer isSystem,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder) {
    return Result.success(
        configAdminService.list(page, size, keyword, isSystem, sortBy, sortOrder));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('system:config:list')")
  public Result<ConfigView> get(@PathVariable long id) {
    return Result.success(configAdminService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('system:config:create')")
  @AuditLog(module = "system", action = "config-create", resource = "sys_config")
  @Operation(summary = "Create a system parameter; configKey is unique per tenant")
  public Result<ConfigView> create(@Valid @RequestBody SaveRequest request) {
    return Result.success(configAdminService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('system:config:update')")
  @AuditLog(module = "system", action = "config-update", resource = "sys_config")
  public Result<ConfigView> update(@PathVariable long id, @Valid @RequestBody SaveRequest request) {
    return Result.success(configAdminService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('system:config:delete')")
  @AuditLog(module = "system", action = "config-delete", resource = "sys_config")
  public Result<Void> delete(@PathVariable long id) {
    configAdminService.delete(id);
    return Result.success();
  }
}
