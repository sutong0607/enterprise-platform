package com.enterprise.platform.iam.admin.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.iam.admin.dto.LogDtos.LoginLogView;
import com.enterprise.platform.iam.admin.service.LogExcelExporter;
import com.enterprise.platform.iam.admin.service.LoginLogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
  private final LogExcelExporter logExcelExporter;

  public LoginLogAdminController(
      LoginLogQueryService loginLogQueryService, LogExcelExporter logExcelExporter) {
    this.loginLogQueryService = loginLogQueryService;
    this.logExcelExporter = logExcelExporter;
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

  @GetMapping("/export")
  @PreAuthorize("hasAuthority('system:loginlog:export')")
  @AuditLog(module = "system", action = "loginlog-export", resource = "sys_login_log")
  @Operation(
      summary = "Synchronously stream filtered login logs as a masked XLSX download",
      description =
          "Returns application/vnd.openxmlformats-officedocument.spreadsheetml.sheet with"
              + " Content-Disposition: attachment (not wrapped in Result). message passes through"
              + " SensitiveDataMasker. At most 50000 rows per export.")
  public void export(
      @RequestParam(required = false) String username,
      @RequestParam(required = false) Long userId,
      @RequestParam(required = false) Integer success,
      @RequestParam(required = false) String loginType,
      @RequestParam(required = false) String startTime,
      @RequestParam(required = false) String endTime,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder,
      HttpServletResponse response)
      throws IOException {
    var rows =
        loginLogQueryService.exportList(
            username, userId, success, loginType, startTime, endTime, sortBy, sortOrder);
    String filename =
        "login-logs-"
            + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
            + ".xlsx";
    response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    response.setHeader(
        HttpHeaders.CONTENT_DISPOSITION,
        ContentDisposition.attachment()
            .filename(filename, StandardCharsets.UTF_8)
            .build()
            .toString());
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    logExcelExporter.writeLoginLogs(rows, response.getOutputStream());
  }
}
