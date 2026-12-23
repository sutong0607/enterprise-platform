package com.enterprise.platform.iam.rbac.dto;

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
}
