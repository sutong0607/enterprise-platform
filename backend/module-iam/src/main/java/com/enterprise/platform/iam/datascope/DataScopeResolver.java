package com.enterprise.platform.iam.datascope;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Resolves the current user's effective role data scope (or SELF when no role matches). */
@Service
public class DataScopeResolver {

  private final DataScopeMapper dataScopeMapper;

  public DataScopeResolver(DataScopeMapper dataScopeMapper) {
    this.dataScopeMapper = dataScopeMapper;
  }

  public ResolvedDataScope current() {
    CurrentUser user = TenantContext.get();
    if (user == null) {
      return ResolvedDataScope.self(null);
    }
    return resolve(user.tenantId(), user.userId());
  }

  public ResolvedDataScope resolve(long tenantId, long userId) {
    List<String> scopes = dataScopeMapper.selectRoleDataScopes(tenantId, userId);
    DataScopeType type = DataScopePolicy.choose(scopes);
    return switch (type) {
      case ALL -> ResolvedDataScope.all();
      case SELF -> ResolvedDataScope.self(userId);
      case DEPT -> ResolvedDataScope.dept(dataScopeMapper.selectUserDeptId(tenantId, userId));
      case DEPT_AND_CHILDREN -> resolveDeptAndChildren(tenantId, userId);
      case CUSTOM ->
          ResolvedDataScope.custom(dataScopeMapper.selectCustomDeptIds(tenantId, userId));
    };
  }

  private ResolvedDataScope resolveDeptAndChildren(long tenantId, long userId) {
    Long deptId = dataScopeMapper.selectUserDeptId(tenantId, userId);
    if (deptId == null || deptId <= 0) {
      return ResolvedDataScope.deptAndChildren(0L, Set.of());
    }
    String path = dataScopeMapper.selectDeptPath(tenantId, deptId);
    String pattern = DeptPathUtils.likePattern(path);
    LinkedHashSet<Long> ids = new LinkedHashSet<>();
    if (pattern != null) {
      List<Long> subtree = dataScopeMapper.selectSubtreeDeptIds(tenantId, deptId, pattern);
      if (subtree != null) {
        ids.addAll(subtree);
      }
    }
    if (ids.isEmpty()) {
      ids.add(deptId);
    }
    return ResolvedDataScope.deptAndChildren(deptId, ids);
  }
}
