package com.enterprise.platform.open.controller;

import com.enterprise.platform.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Signed external API sample endpoints. Authentication, anti-replay and rate limiting are applied
 * by OpenApiSignatureFilter before this controller is reached.
 */
@RestController
@RequestMapping("/open/api/v1")
@Tag(
    name = "Open Signed API",
    description = "HMAC signed APIs authenticated by OpenApiSignatureFilter")
public class OpenApiController {

  @GetMapping("/ping")
  @Operation(summary = "Signed ping: proves the AppKey signature was accepted")
  public Result<Map<String, Object>> ping(HttpServletRequest request) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("appId", String.valueOf(request.getAttribute("open.appId")));
    data.put("appName", request.getAttribute("open.appName"));
    data.put("appKey", request.getAttribute("open.appKey"));
    data.put("tenantId", String.valueOf(request.getAttribute("open.tenantId")));
    data.put("scopes", request.getAttribute("open.scopes"));
    data.put("serverTime", Instant.now().toString());
    return Result.success(data);
  }

  @GetMapping("/whoami")
  @Operation(summary = "Signed identity echo with the calling app and owner id")
  public Result<Map<String, Object>> whoami(HttpServletRequest request) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("appKey", request.getAttribute("open.appKey"));
    data.put("appName", request.getAttribute("open.appName"));
    data.put("ownerId", String.valueOf(request.getAttribute("open.ownerId")));
    data.put("tenantId", String.valueOf(request.getAttribute("open.tenantId")));
    return Result.success(data);
  }
}
