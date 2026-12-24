package com.enterprise.platform.iam.admin.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.admin.dto.LogDtos.LoginLogView;
import com.enterprise.platform.iam.admin.service.LoginLogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/login-logs")
@Tag(name = "Login Logs", description = "Read-only login log queries (export arrives in Stage 7)")
public class LoginLogAdminController {

  private final LoginLogQueryService loginLogQueryService;

  public LoginLogAdminController(LoginLogQueryService loginLogQueryService) {
    this.loginLogQueryService = loginLogQueryService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:loginlog:list')")
  @Operation(summary = "Page login logs with username/result/time filters and sorting")
  public Result<PageResult<LoginLogView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String username,
      @RequestParam(required = false) Long userId,
      @RequestParam(required = false) Integer success,
      @RequestParam(required = false) String loginType,
      @RequestParam(required = false) String startTime,
      @RequestParam(required = false) String endTime,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder) {
    return Result.success(
        loginLogQueryService.list(
            page, size, username, userId, success, loginType, startTime, endTime, sortBy,
            sortOrder));
  }
}
