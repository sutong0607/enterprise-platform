package com.enterprise.platform.iam.rbac.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.AssignRequest;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.CreateRequest;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.RoleDetail;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.RoleView;
import com.enterprise.platform.iam.rbac.dto.RoleDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.service.RoleAdminService;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/roles")
@Tag(name = "Roles", description = "RBAC roles, data scopes and menu/permission/dept assignment")
public class RoleAdminController {

  private final RoleAdminService roleAdminService;

  public RoleAdminController(RoleAdminService roleAdminService) {
    this.roleAdminService = roleAdminService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:role:list')")
  public Result<List<RoleView>> list() {
    return Result.success(roleAdminService.list());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('system:role:list')")
  public Result<RoleDetail> detail(@PathVariable long id) {
    return Result.success(roleAdminService.detail(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('system:role:create')")
  @Operation(summary = "Create a role; omitted dataScope defaults to 4 (SELF, minimum)")
  public Result<RoleView> create(@Valid @RequestBody CreateRequest request) {
    return Result.success(roleAdminService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('system:role:update')")
  public Result<RoleView> update(@PathVariable long id, @Valid @RequestBody UpdateRequest request) {
    return Result.success(roleAdminService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('system:role:delete')")
  public Result<Void> delete(@PathVariable long id) {
    roleAdminService.delete(id);
    return Result.success();
  }

  @PutMapping("/{id}/assign")
  @PreAuthorize("hasAuthority('system:role:assign')")
  @Operation(summary = "Replace any supplied menu/permission/custom-dept association lists")
  public Result<RoleDetail> assign(
      @PathVariable long id, @Valid @RequestBody AssignRequest request) {
    return Result.success(roleAdminService.assign(id, request));
  }

  @PutMapping("/{id}/menus")
  @PreAuthorize("hasAuthority('system:role:assign')")
  public Result<RoleDetail> assignMenus(
      @PathVariable long id, @Valid @RequestBody AssignRequest request) {
    return Result.success(
        roleAdminService.assign(id, new AssignRequest(request.menuIds(), null, null)));
  }

  @PutMapping("/{id}/permissions")
  @PreAuthorize("hasAuthority('system:role:assign')")
  public Result<RoleDetail> assignPermissions(
      @PathVariable long id, @Valid @RequestBody AssignRequest request) {
    return Result.success(
        roleAdminService.assign(id, new AssignRequest(null, request.permissionIds(), null)));
  }

  @PutMapping("/{id}/depts")
  @PreAuthorize("hasAuthority('system:role:assign')")
  @Operation(summary = "Replace the custom data-scope department set (used when data_scope=5)")
  public Result<RoleDetail> assignDepts(
      @PathVariable long id, @Valid @RequestBody AssignRequest request) {
    return Result.success(
        roleAdminService.assign(id, new AssignRequest(null, null, request.deptIds())));
  }
}
