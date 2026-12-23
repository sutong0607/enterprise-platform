package com.enterprise.platform.common.web;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.CurrentUserProvider;
import com.enterprise.platform.common.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Initializes request-scoped TenantContext from the login provider, and always clears it. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class CurrentUserContextFilter extends OncePerRequestFilter {

  private final CurrentUserProvider currentUserProvider;

  public CurrentUserContextFilter(CurrentUserProvider currentUserProvider) {
    this.currentUserProvider = currentUserProvider;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    boolean setByThisFilter = false;
    if (TenantContext.get() == null) {
      CurrentUser currentUser = currentUserProvider.getCurrentUser();
      if (currentUser != null) {
        TenantContext.set(currentUser);
        setByThisFilter = true;
      }
    }
    try {
      filterChain.doFilter(request, response);
    } finally {
      if (setByThisFilter) {
        TenantContext.clear();
      }
    }
  }
}
