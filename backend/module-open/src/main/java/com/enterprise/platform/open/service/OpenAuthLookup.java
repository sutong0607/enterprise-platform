package com.enterprise.platform.open.service;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Resolves an AppKey before tenant context exists (global unique key, signed API authentication)
 * using explicit SQL parameters. No tenant interceptor is involved here by design.
 */
@Service
public class OpenAuthLookup {

  private final JdbcTemplate jdbc;

  public OpenAuthLookup(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record AuthApp(
      Long id,
      Long tenantId,
      String appName,
      String appKey,
      String secretCipher,
      int rateLimitPerMinute,
      String scopes,
      String status,
      String redirectUris,
      Long ownerId) {}

  public AuthApp findByKey(String appKey) {
    if (appKey == null || appKey.isBlank()) return null;
    List<AuthApp> rows =
        jdbc.query(
            "SELECT id, tenant_id, app_name, app_key, secret_cipher, rate_limit_per_minute, scopes, "
                + "status, redirect_uris, owner_id FROM open_app WHERE app_key = ? AND deleted = 0",
            (rs, rowNum) ->
                new AuthApp(
                    rs.getLong("id"),
                    rs.getLong("tenant_id"),
                    rs.getString("app_name"),
                    rs.getString("app_key"),
                    rs.getString("secret_cipher"),
                    rs.getInt("rate_limit_per_minute"),
                    rs.getString("scopes"),
                    rs.getString("status"),
                    rs.getString("redirect_uris"),
                    rs.getObject("owner_id") == null ? null : rs.getLong("owner_id")),
            appKey);
    return rows.isEmpty() ? null : rows.get(0);
  }
}
