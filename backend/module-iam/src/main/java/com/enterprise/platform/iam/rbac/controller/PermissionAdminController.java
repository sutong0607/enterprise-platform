package com.enterprise.platform.iam.rbac.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.PermissionView;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.SaveRequest;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.service.PermissionAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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
@RequestMapping("/system/permissions")
@Tag(name = "Permissions", description = "Permission point lookup and CRUD by module")
public class PermissionAdminController {

  private final PermissionAdminService permissionAdminService;

  public PermissionAdminController(PermissionAdminService permissionAdminService) {
    this.permissionAdminService = permissionAdminService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:permission:list')")
  @Operation(summary = "List permission points; optional ?module=system filters by module")
  public Result<List<PermissionView>> list(
      @RequestParam(value = "module", required = false) String module) {
    return Result.success(permissionAdminService.list(module));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('system:permission:list')")
  public Result<PermissionView> get(@PathVariable long id) {
    return Result.success(permissionAdminService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('system:permission:create')")
  @AuditLog(module = "system", action = "permission-create", resource = "sys_permission")
  @Operation(summary = "Create a permission point; module/resource/action derive from the code")
  public Result<PermissionView> create(@Valid @RequestBody SaveRequest request) {
    return Result.success(permissionAdminService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('system:permission:update')")
  @AuditLog(module = "system", action = "permission-update", resource = "sys_permission")
  @Operation(summary = "Update name, description or status (the permission code is immutable)")
  public Result<PermissionView> update(
      @PathVariable long id, @Valid @RequestBody UpdateRequest request) {
    return Result.success(permissionAdminService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('system:permission:delete')")
  @AuditLog(module = "system", action = "permission-delete", resource = "sys_permission")
  @Operation(summary = "Delete an unused permission point and its role grants; evicts users")
  public Result<Void> delete(@PathVariable long id) {
    permissionAdminService.delete(id);
    return Result.success();
  }
}
