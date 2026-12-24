package com.enterprise.platform.open.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.open.dto.OpenDtos.AuthorizeRequest;
import com.enterprise.platform.open.dto.OpenDtos.AuthorizeResponse;
import com.enterprise.platform.open.dto.OpenDtos.TokenRequest;
import com.enterprise.platform.open.dto.OpenDtos.TokenResponse;
import com.enterprise.platform.open.service.OpenOAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/open/oauth")
@Tag(name = "Open OAuth2", description = "Simplified OAuth2 authorization code and bearer userinfo")
public class OpenOAuthController {

  private final OpenOAuthService oauthService;

  public OpenOAuthController(OpenOAuthService oauthService) {
    this.oauthService = oauthService;
  }

  @PostMapping("/authorize")
  @Operation(summary = "Logged-in user authorizes an app; returns a one-time authorization code")
  public Result<AuthorizeResponse> authorize(@Valid @RequestBody AuthorizeRequest request) {
    return Result.success(oauthService.authorize(request));
  }

  @PostMapping("/token")
  @Operation(summary = "Exchange a one-time authorization code + app secret for an access token")
  public Result<TokenResponse> token(@Valid @RequestBody TokenRequest request) {
    return Result.success(oauthService.token(request));
  }

  @GetMapping("/userinfo")
  @Operation(summary = "Resolve the bearer token owner (rate limited per AppKey+user)")
  public Result<Map<String, Object>> userinfo(
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    return Result.success(oauthService.userinfo(authorization));
  }
}
