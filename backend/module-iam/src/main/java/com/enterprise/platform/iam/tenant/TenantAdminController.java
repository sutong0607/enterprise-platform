package com.enterprise.platform.iam.tenant;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.CreateRequest;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.StatusRequest;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.TenantView;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.UpdateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stage 15-2 platform tenant management. SUPER_ADMIN also needs the matching permission code; the
 * service repeats the role check so a delegated tenant role cannot manage the platform tenant list.
 * Destruction stays on the existing Stage 14 POST /{id}/purge endpoint.
 */
@RestController
@RequestMapping("/system/tenants")
@Tag(name = "Tenants", description = "Platform tenant list/detail/create/update/status/quota")
public class TenantAdminController {

  private final TenantAdminService tenantAdminService;

  public TenantAdminController(TenantAdminService tenantAdminService) {
    this.tenantAdminService = tenantAdminService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:tenant:list')")
  @Operation(summary = "Page tenants with keyword/status/package filters")
  public Result<PageResult<TenantView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) Integer status,
      @RequestParam(required = false) String packageCode) {
    return Result.success(tenantAdminService.list(page, size, keyword, status, packageCode));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('system:tenant:list')")
  public Result<TenantView> detail(@PathVariable long id) {
    return Result.success(tenantAdminService.detail(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('system:tenant:create')")
  @AuditLog(module = "system", action = "tenant-create", resource = "sys_tenant")
  @Operation(summary = "Create a tenant and its initial tenant-admin account")
  public Result<TenantView> create(@Valid @RequestBody CreateRequest request) {
    return Result.success(tenantAdminService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('system:tenant:update')")
  @AuditLog(module = "system", action = "tenant-update", resource = "sys_tenant")
  @Operation(summary = "Update tenant profile, status, expiry, package and user quota")
  public Result<TenantView> update(
      @PathVariable long id, @Valid @RequestBody UpdateRequest request) {
    return Result.success(tenantAdminService.update(id, request));
  }

  @PutMapping("/{id}/status")
  @PreAuthorize("hasAuthority('system:tenant:update')")
  @AuditLog(module = "system", action = "tenant-status", resource = "sys_tenant")
  @Operation(summary = "Enable or disable a tenant (the default tenant cannot be disabled)")
  public Result<TenantView> updateStatus(
      @PathVariable long id, @Valid @RequestBody StatusRequest request) {
    return Result.success(tenantAdminService.updateStatus(id, request));
  }
}
