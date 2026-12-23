package com.enterprise.platform.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Request/response DTOs for the Stage 3 /auth endpoints. */
public final class AuthDtos {

  private AuthDtos() {}

  public record LoginRequest(
      @NotBlank(message = "username 不能为空") @Size(max = 64, message = "username 长度不能超过 64") String username,
      @NotBlank(message = "password 不能为空") @Size(max = 128, message = "password 长度不能超过 128") String password,
      @NotBlank(message = "uuid 不能为空") String uuid,
      @NotBlank(message = "code 不能为空") String code,
      @Size(max = 64, message = "tenantCode 长度不能超过 64") String tenantCode) {}

  public record RefreshRequest(@NotBlank(message = "refreshToken 不能为空") String refreshToken) {}

  public record LogoutRequest(String refreshToken) {}

  public record CaptchaResponse(String uuid, String imageBase64) {}

  public record UserInfo(
      Long id,
      Long tenantId,
      String username,
      String nickname,
      String realName,
      Long deptId,
      String mobile,
      String email,
      String avatar,
      Integer status) {}

  public record MenuNode(
      Long id,
      Long parentId,
      String menuName,
      String menuType,
      String routePath,
      String componentPath,
      String icon,
      String permissionCode,
      String perms,
      Integer sortNo,
      Integer visible,
      List<MenuNode> children) {}

  public record LoginResponse(
      String accessToken,
      String refreshToken,
      String tokenType,
      long expiresIn,
      UserInfo user,
      List<String> permissions) {}

  public record MeResponse(
      UserInfo user, List<String> roles, List<String> permissions, List<MenuNode> menus) {}
}
