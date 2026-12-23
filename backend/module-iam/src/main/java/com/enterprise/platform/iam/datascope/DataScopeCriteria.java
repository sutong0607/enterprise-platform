package com.enterprise.platform.iam.datascope;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.util.Set;

/**
 * Applies a resolved data scope to a MyBatis-Plus QueryWrapper. Tenant isolation is still enforced
 * by TenantLineInnerInterceptor before these mapper-layer predicates are evaluated.
 */
public final class DataScopeCriteria {

  private DataScopeCriteria() {}

  public static void apply(QueryWrapper<?> wrapper) {
    ResolvedDataScope scope = DataScopeContext.get();
    if (scope == null) {
      wrapper.apply("1 = 0");
      return;
    }
    apply(wrapper, scope);
  }

  public static void apply(QueryWrapper<?> wrapper, ResolvedDataScope scope) {
    switch (scope.type()) {
      case ALL -> {
        // ALL means no additional predicate.
      }
      case SELF -> {
        if (scope.userId() == null) {
          wrapper.apply("1 = 0");
        } else {
          wrapper.eq("created_by", scope.userId());
        }
      }
      case DEPT -> {
        if (scope.deptId() == null || scope.deptId() <= 0) {
          wrapper.apply("1 = 0");
        } else {
          wrapper.eq("dept_id", scope.deptId());
        }
      }
      case DEPT_AND_CHILDREN, CUSTOM -> {
        Set<Long> deptIds = scope.deptIds();
        if (deptIds == null || deptIds.isEmpty()) {
          wrapper.apply("1 = 0");
        } else {
          wrapper.in("dept_id", deptIds);
        }
      }
    }
  }
}
