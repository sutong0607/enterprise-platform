package com.enterprise.platform.iam.rbac.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class DeptDtos {

  private DeptDtos() {}

  public record DeptNode(
      Long id,
      Long parentId,
      String deptName,
      Integer sortNo,
      Long leaderId,
      String phone,
      String email,
      Integer status,
      String path,
      List<DeptNode> children) {}

  public record SaveRequest(
      Long parentId,
      @NotBlank(message = "deptName 不能为空") @Size(max = 128, message = "deptName 长度不能超过 128") String deptName,
      Integer sortNo,
      Long leaderId,
      @Size(max = 32, message = "phone 长度不能超过 32") String phone,
      @Size(max = 128, message = "email 长度不能超过 128") String email,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}

  /** Partial update: omitted/null fields keep their current value. */
  public record UpdateRequest(
      Long parentId,
      @Size(max = 128, message = "deptName 长度不能超过 128") String deptName,
      Integer sortNo,
      Long leaderId,
      @Size(max = 32, message = "phone 长度不能超过 32") String phone,
      @Size(max = 128, message = "email 长度不能超过 128") String email,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {}
}
