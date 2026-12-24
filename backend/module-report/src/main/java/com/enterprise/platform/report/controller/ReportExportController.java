package com.enterprise.platform.report.controller;

import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.report.dto.ReportDtos.ExportRequest;
import com.enterprise.platform.report.service.ReportExportService;
import com.enterprise.platform.report.service.ReportExportService.ExportFile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/report/export")
@Tag(name = "Report Export", description = "Dataset/dashboard export to Excel (streaming) and PDF")
public class ReportExportController {

  private final ReportExportService exportService;

  public ReportExportController(ReportExportService exportService) {
    this.exportService = exportService;
  }

  @PostMapping("/excel")
  @PreAuthorize("hasAuthority('rpt:export:excel')")
  @AuditLog(module = "report", action = "export-excel", resource = "report_export")
  @Operation(summary = "Export a dataset or dashboard to .xlsx (streaming SXSSF)")
  public ResponseEntity<byte[]> excel(@Valid @RequestBody ExportRequest request) {
    return download(exportService.exportExcel(request));
  }

  @PostMapping("/pdf")
  @PreAuthorize("hasAuthority('rpt:export:pdf')")
  @AuditLog(module = "report", action = "export-pdf", resource = "report_export")
  @Operation(summary = "Export a dataset or dashboard to .pdf (image/table PDF)")
  public ResponseEntity<byte[]> pdf(@Valid @RequestBody ExportRequest request) {
    return download(exportService.exportPdf(request));
  }

  private ResponseEntity<byte[]> download(ExportFile file) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .contentType(MediaType.parseMediaType(file.contentType()))
        .contentLength(file.content().length)
        .body(file.content());
  }
}
