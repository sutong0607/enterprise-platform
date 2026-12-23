package com.enterprise.platform.admin.test;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.CurrentUserProvider;
import com.enterprise.platform.common.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Dev/test only: switches TenantContext with X-Test-Tenant-Id / X-Test-User-Id headers. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@ConditionalOnProperty(prefix = "platform.test", name = "enabled", havingValue = "true")
public class TestContextFilter extends OncePerRequestFilter {

  public static final String TENANT_HEADER = "X-Test-Tenant-Id";
  public static final String USER_HEADER = "X-Test-User-Id";

  private final CurrentUserProvider currentUserProvider;

  public TestContextFilter(CurrentUserProvider currentUserProvider) {
    this.currentUserProvider = currentUserProvider;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    Long tenantHeader = parsePositive(request.getHeader(TENANT_HEADER));
    Long userHeader = parsePositive(request.getHeader(USER_HEADER));
    if (tenantHeader == null && userHeader == null) {
      filterChain.doFilter(request, response);
      return;
    }
    CurrentUser fallback = currentUserProvider.getCurrentUser();
    CurrentUser previous = TenantContext.get();
    long tenantId =
        tenantHeader != null ? tenantHeader : (fallback == null ? 0L : fallback.tenantId());
    long userId = userHeader != null ? userHeader : (fallback == null ? 0L : fallback.userId());
    String username =
        userHeader != null
            ? "test-user-" + userId
            : (fallback == null ? "test-user-" + userId : fallback.username());
    TenantContext.set(new CurrentUser(userId, tenantId, username));
    try {
      filterChain.doFilter(request, response);
    } finally {
      TenantContext.set(previous);
    }
  }

  private Long parsePositive(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      long parsed = Long.parseLong(value.trim());
      return parsed > 0 ? parsed : null;
    } catch (NumberFormatException ex) {
      return null;
    }
  }
}
