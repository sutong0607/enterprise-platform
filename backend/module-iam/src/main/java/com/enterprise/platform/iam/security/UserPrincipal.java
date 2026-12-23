package com.enterprise.platform.iam.security;

import java.io.Serial;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Authenticated IAM principal put into SecurityContext by the JWT filter. */
public final class UserPrincipal implements UserDetails {

  @Serial private static final long serialVersionUID = 1L;

  private final long userId;
  private final long tenantId;
  private final String username;
  private final List<String> permissions;
  private final String tokenId;
  private final Instant tokenExpiresAt;

  public UserPrincipal(
      long userId,
      long tenantId,
      String username,
      Collection<String> permissions,
      String tokenId,
      Instant tokenExpiresAt) {
    this.userId = userId;
    this.tenantId = tenantId;
    this.username = Objects.requireNonNull(username, "username");
    this.permissions =
        permissions == null
            ? List.of()
            : permissions.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(p -> !p.isEmpty())
                .distinct()
                .sorted()
                .toList();
    this.tokenId = tokenId;
    this.tokenExpiresAt = tokenExpiresAt;
  }

  public long getUserId() {
    return userId;
  }

  public long getTenantId() {
    return tenantId;
  }

  public List<String> getPermissions() {
    return permissions;
  }

  public String getTokenId() {
    return tokenId;
  }

  public Instant getTokenExpiresAt() {
    return tokenExpiresAt;
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return permissions.stream().map(SimpleGrantedAuthority::new).toList();
  }

  @Override
  public String getPassword() {
    return null;
  }

  @Override
  public String getUsername() {
    return username;
  }

  @Override
  public boolean isAccountNonExpired() {
    return true;
  }

  @Override
  public boolean isAccountNonLocked() {
    return true;
  }

  @Override
  public boolean isCredentialsNonExpired() {
    return true;
  }

  @Override
  public boolean isEnabled() {
    return true;
  }
}
