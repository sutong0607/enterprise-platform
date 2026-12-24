package com.enterprise.platform.report.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.report.dto.ReportDtos.DatasetDetailView;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunRequest;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunResult;
import com.enterprise.platform.report.dto.ReportDtos.DatasetSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.DatasetView;
import com.enterprise.platform.report.dto.ReportDtos.RuleSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.RuleView;
import com.enterprise.platform.report.service.ReportDatasetService;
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
@RequestMapping("/report/datasets")
@Tag(
    name = "Report Datasets",
    description = "Parameterised read-only datasets and row/column rules")
public class ReportDatasetController {

  private final ReportDatasetService datasetService;

  public ReportDatasetController(ReportDatasetService datasetService) {
    this.datasetService = datasetService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('rpt:dataset:list')")
  @Operation(summary = "Page report datasets (keyword, paging)")
  public Result<PageResult<DatasetView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "20") long size,
      @RequestParam(required = false) String keyword) {
    return Result.success(datasetService.list(page, size, keyword));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:dataset:list')")
  @Operation(summary = "Dataset detail incl. parameter/field definitions and row/column rules")
  public Result<DatasetDetailView> get(@PathVariable long id) {
    return Result.success(datasetService.detail(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('rpt:dataset:create')")
  @AuditLog(module = "report", action = "dataset-create", resource = "report_dataset")
  @Operation(summary = "Create a dataset; SQL is validated by the read-only SELECT guard")
  public Result<DatasetView> create(@Valid @RequestBody DatasetSaveRequest request) {
    return Result.success(datasetService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:dataset:update')")
  @AuditLog(module = "report", action = "dataset-update", resource = "report_dataset")
  @Operation(summary = "Update a dataset definition")
  public Result<DatasetView> update(
      @PathVariable long id, @Valid @RequestBody DatasetSaveRequest request) {
    return Result.success(datasetService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('rpt:dataset:delete')")
  @AuditLog(module = "report", action = "dataset-delete", resource = "report_dataset")
  @Operation(summary = "Delete a dataset (blocked while referenced by widgets/subscriptions)")
  public Result<Void> delete(@PathVariable long id) {
    datasetService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/test-run")
  @PreAuthorize("hasAuthority('rpt:dataset:execute')")
  @Operation(
      summary =
          "Test-run a dataset with bound parameters; returns columns, rows, dataSource, limits")
  public Result<DatasetRunResult> testRun(
      @PathVariable long id, @RequestBody(required = false) DatasetRunRequest request) {
    return Result.success(datasetService.testRun(id, request));
  }

  @GetMapping("/{id}/rules")
  @PreAuthorize("hasAuthority('rpt:dataset:rule')")
  @Operation(summary = "List per-role row filters and hidden columns for a dataset")
  public Result<List<RuleView>> rules(@PathVariable long id) {
    return Result.success(datasetService.rules(id));
  }

  @PutMapping("/{id}/rules")
  @PreAuthorize("hasAuthority('rpt:dataset:rule')")
  @AuditLog(module = "report", action = "dataset-rules-save", resource = "report_access_rule")
  @Operation(summary = "Replace per-role row filters (ALL/SELF/DEPT/CUSTOM) and hidden columns")
  public Result<List<RuleView>> saveRules(
      @PathVariable long id, @RequestBody RuleSaveRequest request) {
    return Result.success(datasetService.saveRules(id, request));
  }
}
