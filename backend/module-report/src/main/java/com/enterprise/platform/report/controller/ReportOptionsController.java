package com.enterprise.platform.report.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.report.dto.ReportDtos.ReportOptions;
import com.enterprise.platform.report.service.ReportOptionsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/report/options")
@Tag(name = "Report Options", description = "Selector options and active report datasource info")
public class ReportOptionsController {

  private final ReportOptionsService optionsService;

  public ReportOptionsController(ReportOptionsService optionsService) {
    this.optionsService = optionsService;
  }

  @GetMapping
  @PreAuthorize("hasAnyAuthority('rpt:dataset:list','rpt:dashboard:list','rpt:subscription:list')")
  @Operation(summary = "Roles, users, datasets, dashboards and active read-only datasource info")
  public Result<ReportOptions> options() {
    return Result.success(optionsService.options());
  }
}
