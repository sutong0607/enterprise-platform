package com.enterprise.platform.report.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.report.dto.ReportDtos.AdhocPreviewRequest;
import com.enterprise.platform.report.dto.ReportDtos.DashboardPreviewView;
import com.enterprise.platform.report.dto.ReportDtos.DashboardSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.DashboardSummary;
import com.enterprise.platform.report.dto.ReportDtos.DashboardView;
import com.enterprise.platform.report.dto.ReportDtos.ShareRequest;
import com.enterprise.platform.report.dto.ReportDtos.ShareView;
import com.enterprise.platform.report.dto.ReportDtos.WidgetSaveRequest;
import com.enterprise.platform.report.service.ReportDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/report/dashboards")
@Tag(
    name = "Report Dashboards",
    description = "ECharts dashboards, widgets, preview, publish and sharing")
public class ReportDashboardController {

  private final ReportDashboardService dashboardService;

  public ReportDashboardController(ReportDashboardService dashboardService) {
    this.dashboardService = dashboardService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('rpt:dashboard:list')")
  @Operation(summary = "Page dashboards for the designer/management list")
  public Result<PageResult<DashboardSummary>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String status) {
    return Result.success(dashboardService.list(page, size, keyword, status));
  }

  @GetMapping("/available")
  @PreAuthorize("hasAnyAuthority('rpt:dashboard:view','rpt:dashboard:list')")
  @Operation(summary = "Published dashboards visible to the current user's roles")
  public Result<List<DashboardSummary>> available() {
    return Result.success(dashboardService.available());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:dashboard:list')")
  @Operation(summary = "Dashboard detail with widgets (designer)")
  public Result<DashboardView> get(@PathVariable long id) {
    return Result.success(dashboardService.detail(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('rpt:dashboard:create')")
  @AuditLog(module = "report", action = "dashboard-create", resource = "report_dashboard")
  @Operation(summary = "Create a draft dashboard with widgets")
  public Result<DashboardView> create(@Valid @RequestBody DashboardSaveRequest request) {
    return Result.success(dashboardService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:dashboard:update')")
  @AuditLog(module = "report", action = "dashboard-update", resource = "report_dashboard")
  @Operation(summary = "Update dashboard metadata and optionally replace widgets")
  public Result<DashboardView> update(
      @PathVariable long id, @Valid @RequestBody DashboardSaveRequest request) {
    return Result.success(dashboardService.update(id, request));
  }

  @PutMapping("/{id}/widgets")
  @PreAuthorize("hasAuthority('rpt:dashboard:update')")
  @AuditLog(module = "report", action = "dashboard-widgets-save", resource = "report_widget")
  @Operation(summary = "Replace all widgets of a dashboard (designer canvas save)")
  public Result<DashboardView> saveWidgets(
      @PathVariable long id, @RequestBody List<WidgetSaveRequest> widgets) {
    return Result.success(dashboardService.saveWidgets(id, widgets));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:dashboard:delete')")
  @AuditLog(module = "report", action = "dashboard-delete", resource = "report_dashboard")
  @Operation(summary = "Delete a dashboard and its widgets (blocked while subscribed)")
  public Result<Void> delete(@PathVariable long id) {
    dashboardService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/publish")
  @PreAuthorize("hasAuthority('rpt:dashboard:publish')")
  @AuditLog(module = "report", action = "dashboard-publish", resource = "report_dashboard")
  @Operation(summary = "Publish a dashboard")
  public Result<DashboardView> publish(@PathVariable long id) {
    return Result.success(dashboardService.publish(id, true));
  }

  @PostMapping("/{id}/unpublish")
  @PreAuthorize("hasAuthority('rpt:dashboard:publish')")
  @AuditLog(module = "report", action = "dashboard-unpublish", resource = "report_dashboard")
  @Operation(summary = "Unpublish a dashboard back to DRAFT")
  public Result<DashboardView> unpublish(@PathVariable long id) {
    return Result.success(dashboardService.publish(id, false));
  }

  @PostMapping("/{id}/share")
  @PreAuthorize("hasAuthority('rpt:dashboard:share')")
  @AuditLog(module = "report", action = "dashboard-share", resource = "report_dashboard")
  @Operation(summary = "Enable/disable the share link; regenerates the token when requested")
  public Result<ShareView> share(@PathVariable long id, @RequestBody ShareRequest request) {
    return Result.success(dashboardService.share(id, request));
  }

  @PostMapping("/{id}/preview")
  @PreAuthorize("hasAnyAuthority('rpt:dashboard:update','rpt:dashboard:create')")
  @Operation(summary = "Designer preview of a saved dashboard (draft allowed)")
  public Result<DashboardPreviewView> preview(@PathVariable long id) {
    return Result.success(dashboardService.previewForDesigner(id));
  }

  @PostMapping("/preview")
  @PreAuthorize("hasAnyAuthority('rpt:dashboard:update','rpt:dashboard:create')")
  @Operation(summary = "Ad-hoc preview of unsaved widgets (designer)")
  public Result<DashboardPreviewView> previewAdhoc(@RequestBody AdhocPreviewRequest request) {
    return Result.success(dashboardService.previewAdhoc(request));
  }

  @PostMapping("/{id}/view")
  @PreAuthorize("hasAnyAuthority('rpt:dashboard:view','rpt:dashboard:list')")
  @Operation(summary = "Viewer preview: published + role-visibility enforced, returns widget data")
  public Result<DashboardPreviewView> view(@PathVariable long id) {
    return Result.success(dashboardService.viewForViewer(id));
  }
}
