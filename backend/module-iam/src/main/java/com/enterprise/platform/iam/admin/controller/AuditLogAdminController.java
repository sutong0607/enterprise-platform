package com.enterprise.platform.iam.admin.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.admin.dto.LogDtos.AuditLogView;
import com.enterprise.platform.iam.admin.service.AuditLogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

  public AuditLogAdminController(AuditLogQueryService auditLogQueryService) {
    this.auditLogQueryService = auditLogQueryService;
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
}
