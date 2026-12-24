package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.iam.datascope.DataScopeContext;
import com.enterprise.platform.iam.datascope.ResolvedDataScope;
import java.util.Set;

/**
 * Applies the resolved CRM data scope to child tables (contacts, follow-ups) that do not have their
 * own dept column. The predicate is expressed against the owning visible customer row and mirrors
 * {@code DataScopeCriteria} semantics exactly (SELF → created_by, dept scopes → dept_id).
 */
public final class CrmScopeSupport {

  private CrmScopeSupport() {}

  public static void applyCustomerScope(QueryWrapper<?> wrapper, String column) {
    ResolvedDataScope scope = DataScopeContext.get();
    if (scope == null) {
      wrapper.apply("1 = 0");
      return;
    }
    long tenant = CrmSupport.tenantId();
    String prefix = "SELECT id FROM crm_customer WHERE tenant_id = " + tenant + " AND deleted = 0";
    switch (scope.type()) {
      case ALL -> {
        // no additional predicate
      }
      case SELF -> {
        if (scope.userId() == null) {
          wrapper.apply("1 = 0");
        } else {
          wrapper.inSql(column, prefix + " AND created_by = " + scope.userId());
        }
      }
      case DEPT -> {
        if (scope.deptId() == null || scope.deptId() <= 0) {
          wrapper.apply("1 = 0");
        } else {
          wrapper.inSql(column, prefix + " AND dept_id = " + scope.deptId());
        }
      }
      case DEPT_AND_CHILDREN, CUSTOM -> {
        Set<Long> deptIds = scope.deptIds();
        if (deptIds == null || deptIds.isEmpty()) {
          wrapper.apply("1 = 0");
        } else {
          wrapper.inSql(column, prefix + " AND dept_id IN (" + CrmSupport.quoteIds(deptIds) + ")");
        }
      }
    }
  }
}
