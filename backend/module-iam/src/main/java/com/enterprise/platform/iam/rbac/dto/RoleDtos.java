package com.enterprise.platform.iam.rbac.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class RoleDtos {

  private RoleDtos() {}

  public record RoleView(
      Long id,
      String roleCode,
      String roleName,
      String dataScope,
      String dataScopeName,
      Integer sortNo,
      Integer status,
      String remark) {}

  public record RoleDetail(
      RoleView role, List<Long> menuIds, List<Long> permissionIds, List<Long> deptIds) {}

  public record CreateRequest(
      @NotBlank(message = "roleCode 不能为空") @Size(max = 64, message = "roleCode 长度不能超过 64") String roleCode,
      @NotBlank(message = "roleName 不能为空") @Size(max = 64, message = "roleName 长度不能超过 64") String roleName,
      String dataScope,
      Integer sortNo,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark) {}

  public record UpdateRequest(
      @Size(max = 64, message = "roleCode 长度不能超过 64") String roleCode,
      @Size(max = 64, message = "roleName 长度不能超过 64") String roleName,
      String dataScope,
      Integer sortNo,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark) {}

  public record AssignRequest(List<Long> menuIds, List<Long> permissionIds, List<Long> deptIds) {}
}
