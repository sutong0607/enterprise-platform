package com.enterprise.platform.iam.rbac.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.rbac.dto.PermissionDtos.PermissionView;
import com.enterprise.platform.iam.rbac.service.PermissionAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/permissions")
@Tag(name = "Permissions", description = "Permission point lookup by module")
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
}
