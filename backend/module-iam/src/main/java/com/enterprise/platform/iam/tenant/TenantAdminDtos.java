package com.enterprise.platform.iam.tenant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** Stage 15-2 platform tenant management (list/detail/create/update/status/quota+expiry). */
public final class TenantAdminDtos {

  private TenantAdminDtos() {}

  public record TenantView(
      Long id,
      String tenantCode,
      String tenantName,
      String contactName,
      String contactPhone,
      String contactEmail,
      Integer status,
      LocalDateTime expireAt,
      Integer maxUserCount,
      String packageCode,
      String remark,
      Long userCount,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record CreateRequest(
      @NotBlank(message = "tenantCode 不能为空") @Size(max = 64, message = "tenantCode 长度不能超过 64") @Pattern(
              regexp = "^[A-Za-z][A-Za-z0-9_-]{1,63}$",
              message = "tenantCode 需以字母开头，只能包含字母、数字、下划线和短横线")
          String tenantCode,
      @NotBlank(message = "tenantName 不能为空") @Size(max = 128, message = "tenantName 长度不能超过 128") String tenantName,
      @Size(max = 64, message = "contactName 长度不能超过 64") String contactName,
      @Size(max = 32, message = "contactPhone 长度不能超过 32") String contactPhone,
      @Size(max = 128, message = "contactEmail 长度不能超过 128") String contactEmail,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      String expireAt,
      @Min(value = 0, message = "maxUserCount 不能为负数") Integer maxUserCount,
      @Size(max = 64, message = "packageCode 长度不能超过 64") String packageCode,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark,
      @Size(max = 64, message = "adminUsername 长度不能超过 64") String adminUsername,
      @NotBlank(message = "adminPassword 不能为空") @Size(min = 8, max = 128, message = "adminPassword 长度需为 8–128") String adminPassword,
      @Size(max = 64, message = "adminNickname 长度不能超过 64") String adminNickname) {}

  public record UpdateRequest(
      @Size(max = 64, message = "tenantCode 长度不能超过 64") @Pattern(
              regexp = "^[A-Za-z][A-Za-z0-9_-]{1,63}$",
              message = "tenantCode 需以字母开头，只能包含字母、数字、下划线和短横线")
          String tenantCode,
      @Size(max = 128, message = "tenantName 长度不能超过 128") String tenantName,
      @Size(max = 64, message = "contactName 长度不能超过 64") String contactName,
      @Size(max = 32, message = "contactPhone 长度不能超过 32") String contactPhone,
      @Size(max = 128, message = "contactEmail 长度不能超过 128") String contactEmail,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      String expireAt,
      @Min(value = 0, message = "maxUserCount 不能为负数") Integer maxUserCount,
      @Size(max = 64, message = "packageCode 长度不能超过 64") String packageCode,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark) {}

  public record StatusRequest(
      @NotNull(message = "status 不能为空") @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}
}
