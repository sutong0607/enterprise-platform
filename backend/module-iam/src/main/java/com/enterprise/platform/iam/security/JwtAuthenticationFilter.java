package com.enterprise.platform.iam.security;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.mapper.AuthUserRow;
import com.enterprise.platform.iam.mapper.IamAuthMapper;
import com.enterprise.platform.iam.security.JwtService.AccessTokenClaims;
import com.enterprise.platform.iam.service.PermissionService;
import com.enterprise.platform.iam.store.AuthStore;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Parses Bearer access JWTs, loads fresh permissions, populates SecurityContext and TenantContext,
 * and always restores the request thread's previous tenant context.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
  private static final String BEARER = "Bearer ";

  private final JwtService jwtService;
  private final AuthStore authStore;
  private final PermissionService permissionService;
  private final IamAuthMapper authMapper;

  public JwtAuthenticationFilter(
      JwtService jwtService,
      AuthStore authStore,
      PermissionService permissionService,
      IamAuthMapper authMapper) {
    this.jwtService = jwtService;
    this.authStore = authStore;
    this.permissionService = permissionService;
    this.authMapper = authMapper;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    boolean tenantContextChanged = false;
    CurrentUser previousTenantContext = TenantContext.get();
    String header = request.getHeader(HttpHeaders.AUTHORIZATION);
    if (header != null && header.startsWith(BEARER)) {
      String token = header.substring(BEARER.length()).trim();
      if (!token.isEmpty()) {
        try {
          AccessTokenClaims claims = jwtService.parseAccessToken(token);
          if (!authStore.isAccessTokenBlacklisted(claims.jti())) {
            AuthUserRow user = authMapper.findUserById(claims.tenantId(), claims.userId());
            if (user != null && Integer.valueOf(1).equals(user.getStatus())) {
              List<String> permissions =
                  permissionService.permissions(claims.tenantId(), claims.userId());
              UserPrincipal principal =
                  new UserPrincipal(
                      claims.userId(),
                      claims.tenantId(),
                      claims.username(),
                      permissions,
                      claims.jti(),
                      claims.expiresAt());
              UsernamePasswordAuthenticationToken authentication =
                  new UsernamePasswordAuthenticationToken(
                      principal, token, principal.getAuthorities());
              SecurityContextHolder.getContext().setAuthentication(authentication);
              TenantContext.set(
                  new CurrentUser(claims.userId(), claims.tenantId(), claims.username()));
              tenantContextChanged = true;
            }
          }
        } catch (JwtException | IllegalArgumentException ex) {
          SecurityContextHolder.clearContext();
          log.debug("Ignoring invalid access token ({})", ex.getClass().getSimpleName());
        }
      }
    }
    try {
      filterChain.doFilter(request, response);
    } finally {
      if (tenantContextChanged) {
        TenantContext.set(previousTenantContext);
      }
    }
  }
}
