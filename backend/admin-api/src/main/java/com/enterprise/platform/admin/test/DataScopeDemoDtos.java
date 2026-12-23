package com.enterprise.platform.admin.test;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class DataScopeDemoDtos {

  private DataScopeDemoDtos() {}

  public record CustomerView(
      Long id,
      String customerNo,
      String customerName,
      Long deptId,
      Long ownerId,
      Long createdBy,
      Integer status) {}

  public record CreateRequest(
      @NotBlank(message = "customerName 不能为空") @Size(max = 255, message = "customerName 长度不能超过 255") String customerName,
      @Size(max = 64, message = "customerNo 长度不能超过 64") String customerNo,
      @NotNull(message = "deptId 不能为空") Long deptId,
      Long ownerId) {}

  public record UpdateRequest(
      @NotBlank(message = "customerName 不能为空") @Size(max = 255, message = "customerName 长度不能超过 255") String customerName,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}
}
