package com.enterprise.platform.iam.service;

import com.enterprise.platform.iam.config.SecurityProperties;
import com.enterprise.platform.iam.mapper.IamAuthMapper;
import com.enterprise.platform.iam.store.AuthStore;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Loads permission/role codes from the IAM tables and caches permissions in Redis. */
@Service
public class PermissionService {

  private final IamAuthMapper authMapper;
  private final AuthStore authStore;
  private final Duration cacheTtl;

  public PermissionService(
      IamAuthMapper authMapper, AuthStore authStore, SecurityProperties properties) {
    this.authMapper = authMapper;
    this.authStore = authStore;
    this.cacheTtl = Duration.ofSeconds(properties.permissionCacheSeconds());
  }

  public List<String> permissions(long tenantId, long userId) {
    List<String> cached = authStore.getCachedPermissions(tenantId, userId);
    if (cached != null) {
      return cached;
    }
    List<String> loaded = authMapper.selectPermissionCodes(tenantId, userId);
    List<String> normalized =
        loaded == null
            ? List.of()
            : loaded.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .distinct()
                .sorted()
                .toList();
    authStore.cachePermissions(tenantId, userId, normalized, cacheTtl);
    return normalized;
  }

  public List<String> roles(long tenantId, long userId) {
    List<String> loaded = authMapper.selectRoleCodes(tenantId, userId);
    return loaded == null
        ? List.of()
        : loaded.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .distinct()
            .sorted()
            .toList();
  }

  /**
   * Cache invalidation hook for Stage 4 role/permission mutations. Calling this makes the next
   * request reload permissions from sys_user_role → sys_role_permission → sys_permission.
   */
  public void evictUserPermissions(long tenantId, long userId) {
    authStore.evictPermissions(tenantId, userId);
  }
}
