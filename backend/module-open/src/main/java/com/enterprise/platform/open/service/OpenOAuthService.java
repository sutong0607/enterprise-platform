package com.enterprise.platform.open.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.open.config.OpenProperties;
import com.enterprise.platform.open.dto.OpenDtos.AuthorizeRequest;
import com.enterprise.platform.open.dto.OpenDtos.AuthorizeResponse;
import com.enterprise.platform.open.dto.OpenDtos.TokenRequest;
import com.enterprise.platform.open.dto.OpenDtos.TokenResponse;
import com.enterprise.platform.open.service.OpenAuthLookup.AuthApp;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Simplified OAuth2 authorization-code flow: a logged-in user authorizes an app (one-time code),
 * the app exchanges code + client secret for an opaque bearer token (stored hashed), and the token
 * can call the userinfo endpoint. Rate limits are keyed per AppKey and per AppKey+user.
 */
@Service
public class OpenOAuthService {

  private final JdbcTemplate jdbc;
  private final OpenAuthLookup lookup;
  private final OpenCryptoService crypto;
  private final OpenRateLimiter rateLimiter;
  private final OpenProperties properties;
  private final UserDirectoryService userDirectory;

  public OpenOAuthService(
      JdbcTemplate jdbc,
      OpenAuthLookup lookup,
      OpenCryptoService crypto,
      OpenRateLimiter rateLimiter,
      OpenProperties properties,
      UserDirectoryService userDirectory) {
    this.jdbc = jdbc;
    this.lookup = lookup;
    this.crypto = crypto;
    this.rateLimiter = rateLimiter;
    this.properties = properties;
    this.userDirectory = userDirectory;
  }

  public AuthorizeResponse authorize(AuthorizeRequest request) {
    Long tenantId = TenantContext.getTenantId();
    Long userId = TenantContext.getUserId();
    if (tenantId == null || userId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "请先登录后再授权应用");
    }
    AuthApp app = requireEnabledApp(request.appKey());
    if (app.tenantId() == null || !app.tenantId().equals(tenantId)) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "应用不存在");
    }
    List<String> redirectUris = OpenAppService.split(app.redirectUris());
    if (redirectUris.isEmpty() || !redirectUris.contains(request.redirectUri())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "redirectUri 未在应用回调地址白名单中");
    }
    List<String> allowedScopes = OpenAppService.split(app.scopes());
    Set<String> granted = new LinkedHashSet<>();
    if (request.scopes() == null || request.scopes().isEmpty()) {
      granted.addAll(allowedScopes);
    } else {
      for (String scope : request.scopes()) {
        if (!allowedScopes.contains(scope)) {
          throw new BusinessException(ErrorCode.PARAM_ERROR, "请求的 scope 未获应用允许：" + scope);
        }
        granted.add(scope);
      }
    }
    String code = crypto.randomSecret("ac_", 24);
    LocalDateTime expiresAt = LocalDateTime.now().plusSeconds(properties.getAuthCodeTtlSeconds());
    jdbc.update(
        "INSERT INTO open_oauth_code (id, tenant_id, app_id, code_hash, user_id, redirect_uri, "
            + "scopes, expires_at, used, created_by, updated_by, deleted, version) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, 0, 0)",
        IdWorker.getId(),
        tenantId,
        app.id(),
        crypto.sha256Hex(code),
        userId,
        request.redirectUri(),
        String.join(",", granted),
        expiresAt,
        userId,
        userId);
    return new AuthorizeResponse(
        code, request.redirectUri(), request.state(), properties.getAuthCodeTtlSeconds());
  }

  public TokenResponse token(TokenRequest request) {
    if (!"authorization_code".equals(request.grantType())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "仅支持 authorization_code 授权模式");
    }
    AuthApp app = requireEnabledApp(request.appKey());
    OpenRateLimiter.Decision decision =
        rateLimiter.acquire(app.tenantId(), "token:" + app.appKey(), app.rateLimitPerMinute());
    if (!decision.allowed()) {
      throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试");
    }
    if (!crypto.secretMatches(request.appSecret(), app.secretCipher())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "AppSecret 不正确");
    }
    List<String> redirectUris = OpenAppService.split(app.redirectUris());
    if (!redirectUris.contains(request.redirectUri())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "redirectUri 与授权时不一致");
    }
    String codeHash = crypto.sha256Hex(request.code());
    List<CodeRow> rows =
        jdbc.query(
            "SELECT id, tenant_id, app_id, user_id, redirect_uri, scopes, expires_at, used "
                + "FROM open_oauth_code WHERE code_hash = ? AND deleted = 0",
            (rs, rowNum) ->
                new CodeRow(
                    rs.getLong("id"),
                    rs.getLong("tenant_id"),
                    rs.getLong("app_id"),
                    rs.getLong("user_id"),
                    rs.getString("redirect_uri"),
                    rs.getString("scopes"),
                    rs.getObject("expires_at", LocalDateTime.class),
                    rs.getInt("used")),
            codeHash);
    if (rows.isEmpty()) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "授权码无效");
    }
    CodeRow code = rows.get(0);
    if (!code.appId().equals(app.id())
        || !code.redirectUri().equals(request.redirectUri())
        || code.used() == 1
        || code.expiresAt() == null
        || code.expiresAt().isBefore(LocalDateTime.now())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "授权码已过期或已使用");
    }
    int consumed =
        jdbc.update(
            "UPDATE open_oauth_code SET used = 1, used_at = CURRENT_TIMESTAMP(3), "
                + "updated_at = CURRENT_TIMESTAMP(3), version = version + 1 "
                + "WHERE id = ? AND used = 0 AND expires_at > CURRENT_TIMESTAMP(3)",
            code.id());
    if (consumed != 1) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "授权码已过期或已使用");
    }
    String token = crypto.randomSecret("ot_", 32);
    LocalDateTime expiresAt =
        LocalDateTime.now().plusSeconds(properties.getAccessTokenTtlSeconds());
    jdbc.update(
        "INSERT INTO open_oauth_token (id, tenant_id, app_id, user_id, token_hash, scopes, "
            + "expires_at, revoked, created_by, updated_by, deleted, version) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?, 0, 0)",
        IdWorker.getId(),
        code.tenantId(),
        app.id(),
        code.userId(),
        crypto.sha256Hex(token),
        code.scopes(),
        expiresAt,
        code.userId(),
        code.userId());
    return new TokenResponse(
        token, "Bearer", properties.getAccessTokenTtlSeconds(), code.scopes(), app.appKey());
  }

  public Map<String, Object> userinfo(String authorization) {
    if (authorization == null || !authorization.startsWith("Bearer ")) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少 Bearer 访问令牌");
    }
    String token = authorization.substring("Bearer ".length()).trim();
    if (token.isEmpty()) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少 Bearer 访问令牌");
    }
    List<TokenRow> rows =
        jdbc.query(
            "SELECT t.id, t.tenant_id, t.app_id, t.user_id, t.scopes, t.expires_at, "
                + "a.app_key, a.rate_limit_per_minute "
                + "FROM open_oauth_token t JOIN open_app a ON a.id = t.app_id "
                + "WHERE t.token_hash = ? AND t.deleted = 0 AND t.revoked = 0 "
                + "AND t.expires_at > CURRENT_TIMESTAMP(3) AND a.deleted = 0 AND a.status = 'ENABLED'",
            (rs, rowNum) ->
                new TokenRow(
                    rs.getLong("id"),
                    rs.getLong("tenant_id"),
                    rs.getLong("user_id"),
                    rs.getString("scopes"),
                    rs.getString("app_key"),
                    rs.getInt("rate_limit_per_minute"),
                    rs.getObject("expires_at", LocalDateTime.class)),
            crypto.sha256Hex(token));
    if (rows.isEmpty()) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "访问令牌无效、过期或已吊销");
    }
    TokenRow row = rows.get(0);
    OpenRateLimiter.Decision decision =
        rateLimiter.acquire(
            row.tenantId(), row.appKey() + ":user:" + row.userId(), row.rateLimitPerMinute());
    if (!decision.allowed()) {
      throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试");
    }
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(row.userId(), row.tenantId(), "oauth:" + row.appKey()));
    String displayName;
    try {
      displayName = userDirectory.displayName(row.userId());
    } finally {
      TenantContext.set(previous);
    }
    return Map.of(
        "userId", String.valueOf(row.userId()),
        "displayName", displayName == null ? "" : displayName,
        "tenantId", String.valueOf(row.tenantId()),
        "appKey", row.appKey(),
        "scopes", row.scopes() == null ? "" : row.scopes(),
        "expiresAt", String.valueOf(row.expiresAt()));
  }

  private AuthApp requireEnabledApp(String appKey) {
    AuthApp app = lookup.findByKey(appKey);
    if (app == null || !"ENABLED".equals(app.status())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "AppKey 不存在或已禁用");
    }
    return app;
  }

  private record CodeRow(
      Long id,
      Long tenantId,
      Long appId,
      Long userId,
      String redirectUri,
      String scopes,
      LocalDateTime expiresAt,
      int used) {}

  private record TokenRow(
      Long id,
      Long tenantId,
      Long userId,
      String scopes,
      String appKey,
      int rateLimitPerMinute,
      LocalDateTime expiresAt) {}
}
