package com.enterprise.platform.iam.rbac.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class MenuDtos {

  private MenuDtos() {}

  public record MenuNode(
      Long id,
      Long parentId,
      String menuName,
      String menuType,
      String routePath,
      String componentPath,
      String redirect,
      String icon,
      String permissionCode,
      String perms,
      Integer sortNo,
      Integer visible,
      Integer status,
      List<MenuNode> children) {}

  public record SaveRequest(
      Long parentId,
      @NotBlank(message = "menuName 不能为空") @Size(max = 64, message = "menuName 长度不能超过 64") String menuName,
      @NotBlank(message = "menuType 不能为空") @Pattern(regexp = "[MCF]", message = "menuType 只能为 M/C/F") String menuType,
      @Size(max = 255, message = "routePath 长度不能超过 255") String routePath,
      @Size(max = 255, message = "componentPath 长度不能超过 255") String componentPath,
      @Size(max = 255, message = "redirect 长度不能超过 255") String redirect,
      @Size(max = 128, message = "icon 长度不能超过 128") String icon,
      @Size(max = 128, message = "permissionCode 长度不能超过 128") String permissionCode,
      @Size(max = 128, message = "perms 长度不能超过 128") String perms,
      Integer sortNo,
      @Min(value = 0, message = "visible 只能为 0 或 1") @Max(value = 1, message = "visible 只能为 0 或 1") Integer visible,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}

  /** Partial update: omitted/null fields keep their current value. */
  public record UpdateRequest(
      Long parentId,
      @Size(max = 64, message = "menuName 长度不能超过 64") String menuName,
      @Pattern(regexp = "[MCF]", message = "menuType 只能为 M/C/F") String menuType,
      @Size(max = 255, message = "routePath 长度不能超过 255") String routePath,
      @Size(max = 255, message = "componentPath 长度不能超过 255") String componentPath,
      @Size(max = 255, message = "redirect 长度不能超过 255") String redirect,
      @Size(max = 128, message = "icon 长度不能超过 128") String icon,
      @Size(max = 128, message = "permissionCode 长度不能超过 128") String permissionCode,
      @Size(max = 128, message = "perms 长度不能超过 128") String perms,
      Integer sortNo,
      @Min(value = 0, message = "visible 只能为 0 或 1") @Max(value = 1, message = "visible 只能为 0 或 1") Integer visible,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}
}
