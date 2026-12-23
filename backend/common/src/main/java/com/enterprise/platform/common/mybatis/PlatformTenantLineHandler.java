package com.enterprise.platform.common.mybatis;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.CurrentUserProvider;
import com.enterprise.platform.common.tenant.TenantContext;
import java.util.Locale;
import java.util.Set;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.springframework.stereotype.Component;

/** Adds the current tenant condition to tenant-scoped SQL, ignoring only global tables. */
@Component
public class PlatformTenantLineHandler implements TenantLineHandler {

  /** Tables without a tenant scope. All other 28 business tables contain tenant_id. */
  public static final Set<String> IGNORED_TABLES = Set.of("sys_tenant", "flyway_schema_history");

  private final CurrentUserProvider currentUserProvider;

  public PlatformTenantLineHandler(CurrentUserProvider currentUserProvider) {
    this.currentUserProvider = currentUserProvider;
  }

  @Override
  public Expression getTenantId() {
    CurrentUser currentUser = TenantContext.get();
    if (currentUser == null) {
      currentUser = currentUserProvider.getCurrentUser();
    }
    if (currentUser == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    return new LongValue(currentUser.tenantId());
  }

  @Override
  public boolean ignoreTable(String tableName) {
    return IGNORED_TABLES.contains(normalize(tableName));
  }

  private String normalize(String tableName) {
    if (tableName == null) {
      return "";
    }
    String normalized = tableName.replace("`", "").toLowerCase(Locale.ROOT);
    int dot = normalized.lastIndexOf('.');
    return dot >= 0 ? normalized.substring(dot + 1) : normalized;
  }
}
