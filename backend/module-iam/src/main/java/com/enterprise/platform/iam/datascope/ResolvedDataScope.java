package com.enterprise.platform.iam.datascope;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/** Effective data-scope snapshot after resolving all active roles of a user. */
public record ResolvedDataScope(DataScopeType type, Long userId, Long deptId, Set<Long> deptIds) {

  public ResolvedDataScope {
    Objects.requireNonNull(type, "type");
    deptIds =
        deptIds == null
            ? Set.of()
            : Collections.unmodifiableSet(
                new LinkedHashSet<>(deptIds.stream().filter(Objects::nonNull).sorted().toList()));
  }

  public static ResolvedDataScope all() {
    return new ResolvedDataScope(DataScopeType.ALL, null, null, Set.of());
  }

  public static ResolvedDataScope self(Long userId) {
    return new ResolvedDataScope(DataScopeType.SELF, userId, null, Set.of());
  }

  public static ResolvedDataScope dept(Long deptId) {
    return new ResolvedDataScope(DataScopeType.DEPT, null, deptId, Set.of());
  }

  public static ResolvedDataScope deptAndChildren(Long deptId, Collection<Long> deptIds) {
    return new ResolvedDataScope(
        DataScopeType.DEPT_AND_CHILDREN,
        null,
        deptId,
        deptIds == null ? Set.of() : Set.copyOf(deptIds));
  }

  public static ResolvedDataScope custom(Collection<Long> deptIds) {
    return new ResolvedDataScope(
        DataScopeType.CUSTOM, null, null, deptIds == null ? Set.of() : Set.copyOf(deptIds));
  }
}
