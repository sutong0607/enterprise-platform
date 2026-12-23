package com.enterprise.platform.iam.rbac.service;

import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import java.util.List;
import java.util.Objects;

final class RbacSupport {

  private RbacSupport() {}

  static long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }

  static long userId() {
    Long userId = TenantContext.getUserId();
    if (userId == null) {
      throw new UnauthenticatedException();
    }
    return userId;
  }

  static List<Long> distinctIds(List<Long> ids) {
    if (ids == null) {
      return List.of();
    }
    return ids.stream().filter(Objects::nonNull).distinct().sorted().toList();
  }
}
