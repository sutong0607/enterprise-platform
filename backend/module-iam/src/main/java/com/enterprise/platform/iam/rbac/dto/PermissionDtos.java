package com.enterprise.platform.iam.rbac.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class PermissionDtos {

  private PermissionDtos() {}

  public record PermissionView(
      Long id,
      String permissionCode,
      String permissionName,
      String module,
      String resource,
      String action,
      String description,
      Integer status) {}

  public record SaveRequest(
      @NotBlank(message = "permissionCode 不能为空") @Size(max = 128, message = "permissionCode 长度不能超过 128") @Pattern(
              regexp = "^[a-z][a-z0-9_-]*(:[a-z][a-z0-9_-]*){2}$",
              message = "permissionCode 格式应为 module:resource:action（小写字母/数字/_/-）")
          String permissionCode,
      @NotBlank(message = "permissionName 不能为空") @Size(max = 128, message = "permissionName 长度不能超过 128") String permissionName,
      @Size(max = 500, message = "description 长度不能超过 500") String description,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}

  /**
   * Permission code (and its derived module/resource/action) is immutable after creation: it is
   * referenced by @PreAuthorize strings and sys_menu.permission_code, so changing it in place would
   * silently break existing authorization. Create a new point and migrate grants instead.
   */
  public record UpdateRequest(
      @Size(max = 128, message = "permissionName 长度不能超过 128") String permissionName,
      @Size(max = 500, message = "description 长度不能超过 500") String description,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}
}
