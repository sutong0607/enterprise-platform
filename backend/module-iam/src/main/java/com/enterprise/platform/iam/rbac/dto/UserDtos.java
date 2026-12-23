package com.enterprise.platform.iam.rbac.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class UserDtos {

  private UserDtos() {}

  public record UserView(
      Long id,
      String username,
      String nickname,
      String realName,
      Long deptId,
      String mobile,
      String email,
      Integer gender,
      String avatar,
      Integer status,
      String remark,
      List<Long> roleIds) {}

  public record CreateRequest(
      @NotBlank(message = "username 不能为空") @Size(max = 64, message = "username 长度不能超过 64") String username,
      @NotBlank(message = "password 不能为空") @Size(max = 128, message = "password 长度不能超过 128") String password,
      @Size(max = 64, message = "nickname 长度不能超过 64") String nickname,
      @Size(max = 64, message = "realName 长度不能超过 64") String realName,
      Long deptId,
      @Size(max = 32, message = "mobile 长度不能超过 32") String mobile,
      @Size(max = 128, message = "email 长度不能超过 128") String email,
      @Min(value = 0, message = "gender 只能为 0/1/2") @Max(value = 2, message = "gender 只能为 0/1/2") Integer gender,
      @Size(max = 512, message = "avatar 长度不能超过 512") String avatar,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark,
      List<Long> roleIds) {}

  public record UpdateRequest(
      @Size(max = 64, message = "nickname 长度不能超过 64") String nickname,
      @Size(max = 64, message = "realName 长度不能超过 64") String realName,
      Long deptId,
      @Size(max = 32, message = "mobile 长度不能超过 32") String mobile,
      @Size(max = 128, message = "email 长度不能超过 128") String email,
      @Min(value = 0, message = "gender 只能为 0/1/2") @Max(value = 2, message = "gender 只能为 0/1/2") Integer gender,
      @Size(max = 512, message = "avatar 长度不能超过 512") String avatar,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark,
      List<Long> roleIds) {}

  public record ResetPasswordRequest(
      @NotBlank(message = "newPassword 不能为空") @Size(max = 128, message = "newPassword 长度不能超过 128") String newPassword) {}

  public record StatusRequest(
      @NotNull(message = "status 不能为空") @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}
}
