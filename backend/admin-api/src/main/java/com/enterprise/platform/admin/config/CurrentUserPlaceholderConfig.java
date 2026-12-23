package com.enterprise.platform.admin.config;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.CurrentUserProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Stage 2 placeholder provider; Stage 3 replaces it with the authenticated user provider. */
@Configuration
public class CurrentUserPlaceholderConfig {

  @Bean
  public CurrentUserProvider currentUserProvider(
      @Value("${platform.security.placeholder-user-id:1}") long userId,
      @Value("${platform.security.placeholder-tenant-id:1}") long tenantId,
      @Value("${platform.security.placeholder-username:admin}") String username) {
    return () -> new CurrentUser(userId, tenantId, username);
  }
}
