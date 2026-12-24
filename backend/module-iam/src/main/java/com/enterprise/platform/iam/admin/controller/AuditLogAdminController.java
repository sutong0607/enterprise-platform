package com.enterprise.platform.iam.admin.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.iam.admin.dto.LogDtos.AuditLogView;
import com.enterprise.platform.iam.admin.service.AuditLogQueryService;
import com.enterprise.platform.iam.admin.service.LogExcelExporter;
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
@RequestMapping("/system/audit-logs")
@Tag(name = "Audit Logs", description = "Read-only audit log queries (export arrives in Stage 7)")
public class AuditLogAdminController {

  private final AuditLogQueryService auditLogQueryService;
  private final LogExcelExporter logExcelExporter;

  public AuditLogAdminController(
      AuditLogQueryService auditLogQueryService, LogExcelExporter logExcelExporter) {
    this.auditLogQueryService = auditLogQueryService;
    this.logExcelExporter = logExcelExporter;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:audit:list')")
  @Operation(summary = "Page audit logs with module/user/time filters and whitelisted sorting")
  public Result<PageResult<AuditLogView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String module,
      @RequestParam(required = false) String username,
      @RequestParam(required = false) Long userId,
      @RequestParam(required = false) Integer success,
      @RequestParam(required = false) String startTime,
      @RequestParam(required = false) String endTime,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder) {
    return Result.success(
        auditLogQueryService.list(
            page, size, module, username, userId, success, startTime, endTime, sortBy, sortOrder));
  }

  @GetMapping("/export")
  @PreAuthorize("hasAuthority('system:audit:export')")
  @AuditLog(module = "system", action = "audit-export", resource = "sys_audit_log")
  @Operation(
      summary = "Synchronously stream filtered audit logs as a masked XLSX download",
      description =
          "Returns application/vnd.openxmlformats-officedocument.spreadsheetml.sheet with"
              + " Content-Disposition: attachment (not wrapped in Result). requestParams and"
              + " errorMsg pass through SensitiveDataMasker. At most 50000 rows per export.")
  public void export(
      @RequestParam(required = false) String module,
      @RequestParam(required = false) String username,
      @RequestParam(required = false) Long userId,
      @RequestParam(required = false) Integer success,
      @RequestParam(required = false) String startTime,
      @RequestParam(required = false) String endTime,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder,
      HttpServletResponse response)
      throws IOException {
    var rows =
        auditLogQueryService.exportList(
            module, username, userId, success, startTime, endTime, sortBy, sortOrder);
    String filename =
        "audit-logs-"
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
    logExcelExporter.writeAuditLogs(rows, response.getOutputStream());
  }
}
