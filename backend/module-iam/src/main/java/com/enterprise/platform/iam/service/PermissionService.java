package com.enterprise.platform.iam.service;

import com.enterprise.platform.iam.config.SecurityProperties;
import com.enterprise.platform.iam.mapper.IamAuthMapper;
import com.enterprise.platform.iam.store.AuthStore;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Loads permission/role codes from the IAM tables and caches permissions in Redis. */
@Service
public class PermissionService {

  private final IamAuthMapper authMapper;
  private final AuthStore authStore;
  private final Duration cacheTtl;

  /** L1 local cache in front of the Redis permission store (permission codes are hot). */
  private final Cache<String, List<String>> localPermissions;

  public PermissionService(
      IamAuthMapper authMapper, AuthStore authStore, SecurityProperties properties) {
    this.authMapper = authMapper;
    this.authStore = authStore;
    this.cacheTtl = Duration.ofSeconds(properties.permissionCacheSeconds());
    // Short L1 TTL bounds cross-instance staleness after a role change; writes on this instance
    // invalidate L1 + Redis immediately (see evictUserPermissions).
    long l1Seconds = Math.max(5L, Math.min(30L, properties.permissionCacheSeconds()));
    this.localPermissions =
        Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofSeconds(l1Seconds))
            .build();
  }

  public List<String> permissions(long tenantId, long userId) {
    String localKey = tenantId + ":" + userId;
    List<String> cached = localPermissions.get(localKey, k -> loadPermissions(tenantId, userId));
    return cached == null ? List.of() : cached;
  }

  /** Loader used by Caffeine.get: single-flight per key (cache stampede / 击穿 protection). */
  private List<String> loadPermissions(long tenantId, long userId) {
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
    localPermissions.invalidate(tenantId + ":" + userId);
    authStore.evictPermissions(tenantId, userId);
  }

  /**
   * Evicts all affected users after the surrounding transaction commits (immediately when there is
   * no active transaction). This prevents a concurrent reader from repopulating stale permissions
   * before the role assignment is committed.
   */
  public void evictUserPermissionsAfterCommit(long tenantId, Collection<Long> userIds) {
    if (userIds == null) {
      return;
    }
    Set<Long> distinct =
        userIds.stream().filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
    if (distinct.isEmpty()) {
      return;
    }
    Runnable evict = () -> distinct.forEach(userId -> evictUserPermissions(tenantId, userId));
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              evict.run();
            }
          });
    } else {
      evict.run();
    }
  }
}
