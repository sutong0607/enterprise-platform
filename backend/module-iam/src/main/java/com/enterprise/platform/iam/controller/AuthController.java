package com.enterprise.platform.iam.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.iam.dto.AuthDtos.CaptchaResponse;
import com.enterprise.platform.iam.dto.AuthDtos.LoginRequest;
import com.enterprise.platform.iam.dto.AuthDtos.LoginResponse;
import com.enterprise.platform.iam.dto.AuthDtos.LogoutRequest;
import com.enterprise.platform.iam.dto.AuthDtos.MeResponse;
import com.enterprise.platform.iam.dto.AuthDtos.RefreshRequest;
import com.enterprise.platform.iam.security.UserPrincipal;
import com.enterprise.platform.iam.service.AuthService;
import com.enterprise.platform.iam.service.CaptchaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stage 3 authentication API. Access tokens are JWTs; refresh tokens are opaque Redis entries. */
@RestController
@RequestMapping("/auth")
@Tag(name = "Authentication", description = "Captcha, login, refresh, logout and current user")
public class AuthController {

  private final AuthService authService;
  private final CaptchaService captchaService;

  public AuthController(AuthService authService, CaptchaService captchaService) {
    this.authService = authService;
    this.captchaService = captchaService;
  }

  @GetMapping("/captcha")
  @Operation(summary = "Generate a PNG captcha; answer is stored in Redis for two minutes")
  public Result<CaptchaResponse> captcha() {
    return Result.success(captchaService.create());
  }

  @PostMapping("/login")
  @Operation(
      summary = "Login with username, password and captcha; returns access and refresh tokens")
  public Result<LoginResponse> login(
      @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
    return Result.success(authService.login(request, httpRequest));
  }

  @PostMapping("/refresh")
  @Operation(summary = "Rotate the refresh token and issue a new access/refresh pair")
  public Result<LoginResponse> refresh(@Valid @RequestBody RefreshRequest request) {
    return Result.success(authService.refresh(request.refreshToken()));
  }

  @PostMapping("/logout")
  @PreAuthorize("isAuthenticated()")
  @Operation(summary = "Revoke the current access jti and optional refresh token")
  public Result<Void> logout(
      @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
      @RequestBody(required = false) LogoutRequest request) {
    authService.logout(authorization, request == null ? null : request.refreshToken());
    return Result.success();
  }

  @GetMapping("/me")
  @PreAuthorize("isAuthenticated()")
  @Operation(summary = "Current user, permission codes and role-filtered menu tree")
  public Result<MeResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
    if (principal == null) {
      throw new UnauthenticatedException();
    }
    return Result.success(authService.me(principal));
  }
}
