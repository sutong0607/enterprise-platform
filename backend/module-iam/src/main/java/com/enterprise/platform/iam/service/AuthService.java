package com.enterprise.platform.iam.service;

import com.enterprise.platform.common.crypto.FieldCipher;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.config.SecurityProperties;
import com.enterprise.platform.iam.dto.AuthDtos.LoginRequest;
import com.enterprise.platform.iam.dto.AuthDtos.LoginResponse;
import com.enterprise.platform.iam.dto.AuthDtos.MeResponse;
import com.enterprise.platform.iam.dto.AuthDtos.MenuNode;
import com.enterprise.platform.iam.dto.AuthDtos.UserInfo;
import com.enterprise.platform.iam.mapper.AuthUserRow;
import com.enterprise.platform.iam.mapper.IamAuthMapper;
import com.enterprise.platform.iam.security.JwtService;
import com.enterprise.platform.iam.security.JwtService.AccessTokenClaims;
import com.enterprise.platform.iam.security.JwtService.IssuedAccessToken;
import com.enterprise.platform.iam.security.UserPrincipal;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.RefreshSession;
import com.enterprise.platform.iam.util.HashUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Stage 3 authentication: captcha, login, JWT refresh rotation, logout and /auth/me. */
@Service
public class AuthService {

  private static final String INVALID_CREDENTIALS = "用户名或密码错误";
  private static final String ACCOUNT_LOCKED = "账号已锁定，请稍后再试";
  private static final String CAPTCHA_INVALID = "验证码错误或已过期";
  private static final String REFRESH_INVALID = "Refresh Token 无效或已过期";
  private static final String TOKEN_TYPE = "Bearer";
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();
  private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

  private final IamAuthMapper authMapper;
  private final AuthStore authStore;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final PermissionService permissionService;
  private final MenuService menuService;
  private final LoginLogService loginLogService;
  private final SecurityProperties properties;
  private final FieldCipher fieldCipher;

  public AuthService(
      IamAuthMapper authMapper,
      AuthStore authStore,
      PasswordEncoder passwordEncoder,
      JwtService jwtService,
      PermissionService permissionService,
      MenuService menuService,
      LoginLogService loginLogService,
      SecurityProperties properties,
      FieldCipher fieldCipher) {
    this.authMapper = authMapper;
    this.authStore = authStore;
    this.passwordEncoder = passwordEncoder;
    this.jwtService = jwtService;
    this.permissionService = permissionService;
    this.menuService = menuService;
    this.loginLogService = loginLogService;
    this.properties = properties;
    this.fieldCipher = fieldCipher;
  }

  public LoginResponse login(LoginRequest request, HttpServletRequest httpRequest) {
    String username = request.username() == null ? "" : request.username().trim();
    String storedCode = authStore.consumeCaptcha(request.uuid());
    if (storedCode == null
        || request.code() == null
        || !storedCode.equalsIgnoreCase(request.code().trim())) {
      recordLogin(null, null, username, false, CAPTCHA_INVALID, httpRequest);
      throw new BusinessException(ErrorCode.PARAM_ERROR, CAPTCHA_INVALID);
    }

    String tenantCode =
        request.tenantCode() == null || request.tenantCode().isBlank()
            ? properties.defaultTenantCode()
            : request.tenantCode().trim();
    Long tenantId = authMapper.findActiveTenantIdByCode(tenantCode);
    if (tenantId == null) {
      recordLogin(null, null, username, false, "租户不存在或已停用", httpRequest);
      throw new BusinessException(ErrorCode.PARAM_ERROR, "租户不存在或已停用");
    }
    String failureKey = tenantId + ":" + normalizeUsername(username);

    AuthUserRow user = authMapper.findUserForLogin(tenantId, username);
    if (authStore.isLoginLocked(failureKey)) {
      recordLogin(tenantId, idOf(user), username, false, ACCOUNT_LOCKED, httpRequest);
      throw new BusinessException(ErrorCode.UNAUTHORIZED, ACCOUNT_LOCKED);
    }

    boolean credentialsMatch =
        user != null
            && request.password() != null
            && passwordEncoder.matches(request.password(), user.getPassword());
    if (!credentialsMatch || !Integer.valueOf(1).equals(user.getStatus())) {
      int failures =
          authStore.incrementLoginFailure(
              failureKey, Duration.ofSeconds(properties.loginFailureWindowSeconds()));
      if (failures >= properties.loginMaxFailures()) {
        authStore.lockLogin(failureKey, Duration.ofSeconds(properties.loginLockSeconds()));
        recordLogin(tenantId, idOf(user), username, false, ACCOUNT_LOCKED, httpRequest);
        throw new BusinessException(ErrorCode.UNAUTHORIZED, ACCOUNT_LOCKED);
      }
      recordLogin(tenantId, idOf(user), username, false, INVALID_CREDENTIALS, httpRequest);
      throw new BusinessException(ErrorCode.UNAUTHORIZED, INVALID_CREDENTIALS);
    }

    authStore.clearLoginFailures(failureKey);
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(user.getId(), user.getTenantId(), user.getUsername()));
    try {
      List<String> permissions = permissionService.permissions(user.getTenantId(), user.getId());
      IssuedTokens tokens = issueTokens(user, permissions);
      recordLogin(user.getTenantId(), user.getId(), user.getUsername(), true, "登录成功", httpRequest);
      return response(tokens, user, permissions);
    } finally {
      TenantContext.set(previous);
    }
  }

  public LoginResponse refresh(String rawRefreshToken) {
    if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, REFRESH_INVALID);
    }
    RefreshSession session = authStore.consumeRefreshSession(HashUtils.sha256Hex(rawRefreshToken));
    if (session == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, REFRESH_INVALID);
    }
    AuthUserRow user = authMapper.findUserById(session.tenantId(), session.userId());
    if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, REFRESH_INVALID);
    }
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(user.getId(), user.getTenantId(), user.getUsername()));
    try {
      List<String> permissions = permissionService.permissions(user.getTenantId(), user.getId());
      IssuedTokens tokens = issueTokens(user, permissions);
      return response(tokens, user, permissions);
    } finally {
      TenantContext.set(previous);
    }
  }

  public void logout(String authorizationHeader, String rawRefreshToken) {
    String accessToken = bearerToken(authorizationHeader);
    if (accessToken == null) {
      throw new UnauthenticatedException("缺少 Access Token");
    }
    AccessTokenClaims claims;
    try {
      claims = jwtService.parseAccessToken(accessToken);
    } catch (RuntimeException ex) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "Access Token 无效或已过期");
    }
    long remainingSeconds = jwtService.remainingSeconds(claims.expiresAt());
    if (remainingSeconds > 0) {
      authStore.blacklistAccessToken(claims.jti(), Duration.ofSeconds(remainingSeconds));
    }
    if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
      authStore.consumeRefreshSession(HashUtils.sha256Hex(rawRefreshToken));
    }
  }

  public MeResponse me(UserPrincipal principal) {
    AuthUserRow user = authMapper.findUserById(principal.getTenantId(), principal.getUserId());
    if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
      throw new UnauthenticatedException();
    }
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(user.getId(), user.getTenantId(), user.getUsername()));
    try {
      List<String> permissions = permissionService.permissions(user.getTenantId(), user.getId());
      List<String> roles = permissionService.roles(user.getTenantId(), user.getId());
      List<MenuNode> menus = menuService.menus(user.getTenantId(), user.getId());
      return new MeResponse(toUserInfo(user), roles, permissions, menus);
    } finally {
      TenantContext.set(previous);
    }
  }

  private IssuedTokens issueTokens(AuthUserRow user, List<String> permissions) {
    IssuedAccessToken access =
        jwtService.issueAccessToken(
            user.getId(), user.getTenantId(), user.getUsername(), permissions);
    String rawRefresh = newRefreshToken();
    RefreshSession session =
        new RefreshSession(user.getId(), user.getTenantId(), user.getUsername());
    authStore.saveRefreshSession(
        HashUtils.sha256Hex(rawRefresh),
        session,
        Duration.ofSeconds(properties.jwt().refreshTokenSeconds()));
    return new IssuedTokens(access, rawRefresh);
  }

  private String newRefreshToken() {
    byte[] bytes = new byte[32];
    SECURE_RANDOM.nextBytes(bytes);
    return URL_ENCODER.encodeToString(bytes);
  }

  private LoginResponse response(IssuedTokens tokens, AuthUserRow user, List<String> permissions) {
    return new LoginResponse(
        tokens.access().token(),
        tokens.refreshToken(),
        TOKEN_TYPE,
        tokens.access().expiresInSeconds(),
        toUserInfo(user),
        permissions);
  }

  private UserInfo toUserInfo(AuthUserRow user) {
    return new UserInfo(
        user.getId(),
        user.getTenantId(),
        user.getUsername(),
        user.getNickname(),
        user.getRealName(),
        user.getDeptId(),
        fieldCipher.decrypt(user.getMobile()),
        user.getEmail(),
        user.getAvatar(),
        user.getStatus());
  }

  private void recordLogin(
      Long tenantId,
      Long userId,
      String username,
      boolean success,
      String message,
      HttpServletRequest request) {
    loginLogService.record(
        tenantId, userId, username, success, message, clientIp(request), userAgent(request));
  }

  private String normalizeUsername(String username) {
    return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
  }

  private Long idOf(AuthUserRow user) {
    return user == null ? null : user.getId();
  }

  private String bearerToken(String header) {
    if (header == null || !header.startsWith(TOKEN_TYPE + " ")) {
      return null;
    }
    String token = header.substring(TOKEN_TYPE.length() + 1).trim();
    return token.isEmpty() ? null : token;
  }

  private String clientIp(HttpServletRequest request) {
    if (request == null) {
      return null;
    }
    String forwarded = request.getHeader("X-Forwarded-For");
    if (forwarded != null && !forwarded.isBlank()) {
      return forwarded.split(",")[0].trim();
    }
    return request.getRemoteAddr();
  }

  private String userAgent(HttpServletRequest request) {
    return request == null ? null : request.getHeader("User-Agent");
  }

  private record IssuedTokens(IssuedAccessToken access, String refreshToken) {}
}
