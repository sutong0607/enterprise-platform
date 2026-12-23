package com.enterprise.platform.iam.rbac.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.rbac.dto.UserDtos.CreateRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.ResetPasswordRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.StatusRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.dto.UserDtos.UserView;
import com.enterprise.platform.iam.rbac.service.UserAdminService;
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
@RequestMapping("/system/users")
@Tag(name = "Users", description = "Tenant users, role binding, password reset and status")
public class UserAdminController {

  private final UserAdminService userAdminService;

  public UserAdminController(UserAdminService userAdminService) {
    this.userAdminService = userAdminService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:user:list')")
  @Operation(summary = "List tenant users (password hashes are never returned)")
  public Result<List<UserView>> list() {
    return Result.success(userAdminService.list());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('system:user:list')")
  public Result<UserView> get(@PathVariable long id) {
    return Result.success(userAdminService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('system:user:create')")
  @Operation(summary = "Create a user with BCrypt password and optional role bindings")
  public Result<UserView> create(@Valid @RequestBody CreateRequest request) {
    return Result.success(userAdminService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('system:user:update')")
  @Operation(summary = "Update profile/dept/status and optionally replace role bindings")
  public Result<UserView> update(@PathVariable long id, @Valid @RequestBody UpdateRequest request) {
    return Result.success(userAdminService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('system:user:delete')")
  @Operation(summary = "Soft-delete a user; role links are removed and permission cache evicted")
  public Result<Void> delete(@PathVariable long id) {
    userAdminService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/reset-password")
  @PreAuthorize("hasAuthority('system:user:reset')")
  @Operation(summary = "Reset a user's password with BCrypt")
  public Result<Void> resetPassword(
      @PathVariable long id, @Valid @RequestBody ResetPasswordRequest request) {
    userAdminService.resetPassword(id, request);
    return Result.success();
  }

  @PutMapping("/{id}/status")
  @PreAuthorize("hasAuthority('system:user:update')")
  @Operation(summary = "Enable or disable a user (disabled users cannot login or use old tokens)")
  public Result<UserView> updateStatus(
      @PathVariable long id, @Valid @RequestBody StatusRequest request) {
    return Result.success(userAdminService.updateStatus(id, request));
  }
}
