package com.enterprise.platform.iam.security;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.CurrentUserProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Resolves the current user from SecurityContext; replaces the Stage 2 placeholder. */
@Component
public class SecurityContextCurrentUserProvider implements CurrentUserProvider {

  @Override
  public CurrentUser getCurrentUser() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.isAuthenticated()
        && authentication.getPrincipal() instanceof UserPrincipal principal) {
      return new CurrentUser(
          principal.getUserId(), principal.getTenantId(), principal.getUsername());
    }
    return null;
  }
}
