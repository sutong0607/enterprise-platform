package com.enterprise.platform.report.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.report.dto.ReportDtos.DashboardPreviewView;
import com.enterprise.platform.report.service.ReportDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/report/share")
@Tag(
    name = "Report Share",
    description = "Token-based dashboard share viewing (login + report permission required)")
public class ReportShareController {

  private final ReportDashboardService dashboardService;

  public ReportShareController(ReportDashboardService dashboardService) {
    this.dashboardService = dashboardService;
  }

  @GetMapping("/{token}")
  @PreAuthorize("hasAnyAuthority('rpt:dashboard:view','rpt:dashboard:list')")
  @Operation(
      summary =
          "View a shared dashboard by token (published + share enabled; role visibility skipped)")
  public Result<DashboardPreviewView> viewByToken(@PathVariable String token) {
    return Result.success(dashboardService.viewByShareToken(token));
  }
}
