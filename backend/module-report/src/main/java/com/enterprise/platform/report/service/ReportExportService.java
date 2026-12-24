package com.enterprise.platform.report.service;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.report.config.ReportProperties;
import com.enterprise.platform.report.dto.ReportDtos.ColumnDef;
import com.enterprise.platform.report.dto.ReportDtos.DashboardPreviewView;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunResult;
import com.enterprise.platform.report.dto.ReportDtos.ExportRequest;
import com.enterprise.platform.report.dto.ReportDtos.WidgetResult;
import com.enterprise.platform.report.entity.ReportDatasetEntity;
import com.enterprise.platform.report.service.ReportPdfSupport.Section;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Excel (SXSSF streaming) and PDF (image/table based) export for datasets and dashboards. Exports
 * reuse the same parameter binding + row/column policy path as queries.
 */
@Service
public class ReportExportService {

  private static final DateTimeFormatter DATE_TIME =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private final ReportDatasetService datasetService;
  private final ReportDashboardService dashboardService;
  private final ReportQueryExecutor queryExecutor;
  private final ReportPdfSupport pdfSupport;
  private final ReportProperties properties;

  public ReportExportService(
      ReportDatasetService datasetService,
      ReportDashboardService dashboardService,
      ReportQueryExecutor queryExecutor,
      ReportPdfSupport pdfSupport,
      ReportProperties properties) {
    this.datasetService = datasetService;
    this.dashboardService = dashboardService;
    this.queryExecutor = queryExecutor;
    this.pdfSupport = pdfSupport;
    this.properties = properties;
  }

  public record ExportFile(String filename, String contentType, byte[] content) {}

  public ExportFile exportExcel(ExportRequest request) {
    String targetType = normalizeTarget(request);
    if ("DATASET".equals(targetType)) {
      ReportDatasetEntity dataset = datasetService.requireDataset(request.targetId());
      DatasetRunResult result =
          queryExecutor.execute(dataset, request.params() == null ? Map.of() : request.params(), 0);
      byte[] bytes = datasetExcel(dataset, result);
      return new ExportFile(
          "dataset-" + dataset.getId() + ".xlsx",
          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
          bytes);
    }
    DashboardPreviewView preview = dashboardPreview(request.targetId());
    byte[] bytes = dashboardExcel(preview);
    return new ExportFile(
        "dashboard-" + request.targetId() + ".xlsx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        bytes);
  }

  public ExportFile exportPdf(ExportRequest request) {
    String targetType = normalizeTarget(request);
    if ("DATASET".equals(targetType)) {
      ReportDatasetEntity dataset = datasetService.requireDataset(request.targetId());
      DatasetRunResult result =
          queryExecutor.execute(dataset, request.params() == null ? Map.of() : request.params(), 0);
      String subtitle =
          "数据集："
              + dataset.getDatasetName()
              + "  ·  数据源："
              + result.dataSource()
              + "  ·  返回 "
              + result.rowCount()
              + " 行 / 上限 "
              + result.maxRows()
              + (result.truncated() ? "（已截断）" : "")
              + "  ·  导出时间 "
              + LocalDateTime.now().format(DATE_TIME);
      List<Section> sections =
          List.of(
              new Section(
                  dataset.getDatasetName(),
                  subtitle + "  ·  数据源：" + result.dataSource(),
                  labels(result.columns()),
                  toPdfRows(result, properties.pdfMaxRows())));
      byte[] bytes = pdfSupport.render(dataset.getDatasetName() + " · 数据导出", subtitle, sections);
      return new ExportFile("dataset-" + dataset.getId() + ".pdf", "application/pdf", bytes);
    }
    DashboardPreviewView preview = dashboardPreview(request.targetId());
    List<Section> sections = new ArrayList<>();
    for (WidgetResult widget : preview.results()) {
      if (widget.error() != null) {
        sections.add(
            new Section(
                widget.title() == null ? "组件" : widget.title(),
                "类型 " + widget.widgetType(),
                List.of("错误"),
                List.of(List.of(widget.error()))));
        continue;
      }
      DatasetRunResult data = widget.data();
      if (data == null) {
        continue;
      }
      sections.add(
          new Section(
              widget.title() == null ? "组件" : widget.title(),
              "类型 "
                  + widget.widgetType()
                  + "  ·  数据源 "
                  + data.dataSource()
                  + "  ·  "
                  + data.rowCount()
                  + " 行"
                  + (data.truncated() ? "（已截断）" : ""),
              labels(data.columns()),
              toPdfRows(data, properties.pdfMaxRows())));
    }
    String subtitle = "报表看板导出  ·  生成时间 " + LocalDateTime.now().format(DATE_TIME);
    byte[] bytes = pdfSupport.render(preview.dashboardName(), subtitle, sections);
    return new ExportFile("dashboard-" + request.targetId() + ".pdf", "application/pdf", bytes);
  }

  private DashboardPreviewView dashboardPreview(long dashboardId) {
    if (hasAuthority("rpt:dashboard:update")) {
      return dashboardService.previewForDesigner(dashboardId);
    }
    return dashboardService.viewForViewer(dashboardId);
  }

  private boolean hasAuthority(String authority) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null) {
      return false;
    }
    return auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
  }

  private String normalizeTarget(ExportRequest request) {
    String type = request.targetType() == null ? "" : request.targetType().trim().toUpperCase();
    if (!Set.of("DATASET", "DASHBOARD").contains(type)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "导出目标类型只能为 DATASET/DASHBOARD");
    }
    return type;
  }

  // ------------------------------------------------------------------ Excel

  private byte[] datasetExcel(ReportDatasetEntity dataset, DatasetRunResult result) {
    try (SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      workbook.setCompressTempFiles(true);
      CellStyle headerStyle = headerStyle(workbook);
      Sheet data = workbook.createSheet("data");
      writeHeader(data, headerStyle, labels(result.columns()));
      int rowIndex = 1;
      for (Map<String, Object> row : result.rows()) {
        Row excelRow = data.createRow(rowIndex++);
        int col = 0;
        for (ColumnDef column : result.columns()) {
          writeCell(excelRow.createCell(col++), row.get(column.name()));
        }
      }
      Sheet meta = workbook.createSheet("meta");
      int m = 0;
      meta.createRow(m++).createCell(0).setCellValue("dataset");
      meta.getRow(0).createCell(1).setCellValue(dataset.getDatasetName());
      meta.createRow(m++).createCell(0).setCellValue("datasetId");
      meta.getRow(1).createCell(1).setCellValue(String.valueOf(dataset.getId()));
      meta.createRow(m++).createCell(0).setCellValue("dataSource");
      meta.getRow(2).createCell(1).setCellValue(result.dataSource());
      meta.createRow(m++).createCell(0).setCellValue("rowCount");
      meta.getRow(3).createCell(1).setCellValue(result.rowCount());
      meta.createRow(m++).createCell(0).setCellValue("maxRows");
      meta.getRow(4).createCell(1).setCellValue(result.maxRows());
      meta.createRow(m++).createCell(0).setCellValue("truncated");
      meta.getRow(5).createCell(1).setCellValue(result.truncated());
      meta.createRow(m++).createCell(0).setCellValue("exportedAt");
      meta.getRow(6).createCell(1).setCellValue(LocalDateTime.now().format(DATE_TIME));
      meta.createRow(m).createCell(0).setCellValue("columns");
      meta.getRow(7).createCell(1).setCellValue(labels(result.columns()).toString());
      workbook.write(out);
      workbook.dispose();
      return out.toByteArray();
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "Excel 导出失败：" + ex.getMessage());
    }
  }

  private byte[] dashboardExcel(DashboardPreviewView preview) {
    try (SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      workbook.setCompressTempFiles(true);
      CellStyle headerStyle = headerStyle(workbook);
      Set<String> usedNames = new HashSet<>();
      for (WidgetResult widget : preview.results()) {
        String sheetName = safeSheetName(widget.title(), usedNames);
        Sheet sheet = workbook.createSheet(sheetName);
        int row = 0;
        sheet
            .createRow(row++)
            .createCell(0)
            .setCellValue(widget.title() == null ? "" : widget.title());
        if (widget.error() != null) {
          sheet.createRow(row++).createCell(0).setCellValue("生成失败：" + widget.error());
          continue;
        }
        DatasetRunResult data = widget.data();
        if (data == null) {
          continue;
        }
        sheet
            .createRow(row++)
            .createCell(0)
            .setCellValue(
                "类型 "
                    + widget.widgetType()
                    + " · 数据源 "
                    + data.dataSource()
                    + " · "
                    + data.rowCount()
                    + " 行");
        row++;
        DeleteRowStyleHolder holder = new DeleteRowStyleHolder(row);
        row = writeHeaderAt(sheet, row, headerStyle, labels(data.columns()));
        for (Map<String, Object> map : data.rows()) {
          Row excelRow = sheet.createRow(row++);
          int col = 0;
          for (ColumnDef column : data.columns()) {
            writeCell(excelRow.createCell(col++), map.get(column.name()));
          }
        }
      }
      Sheet meta = workbook.createSheet("meta");
      int m = 0;
      meta.createRow(m++).createCell(0).setCellValue("dashboard");
      meta.getRow(0).createCell(1).setCellValue(preview.dashboardName());
      meta.createRow(m++).createCell(0).setCellValue("dashboardId");
      meta.getRow(1)
          .createCell(1)
          .setCellValue(preview.dashboardId() == null ? "" : String.valueOf(preview.dashboardId()));
      meta.createRow(m++).createCell(0).setCellValue("widgetCount");
      meta.getRow(2).createCell(1).setCellValue(preview.results().size());
      meta.createRow(m++).createCell(0).setCellValue("exportedAt");
      meta.getRow(3).createCell(1).setCellValue(LocalDateTime.now().format(DATE_TIME));
      workbook.write(out);
      workbook.dispose();
      return out.toByteArray();
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "Excel 导出失败：" + ex.getMessage());
    }
  }

  /** Unused helper placeholder kept trivial: styles are created per workbook. */
  private record DeleteRowStyleHolder(int row) {}

  private CellStyle headerStyle(SXSSFWorkbook workbook) {
    CellStyle style = workbook.createCellStyle();
    Font font = workbook.createFont();
    font.setBold(true);
    style.setFont(font);
    return style;
  }

  private void writeHeader(Sheet sheet, CellStyle style, List<String> headers) {
    Row row = sheet.createRow(0);
    for (int i = 0; i < headers.size(); i++) {
      Cell cell = row.createCell(i);
      cell.setCellValue(headers.get(i));
      cell.setCellStyle(style);
    }
  }

  private int writeHeaderAt(Sheet sheet, int rowIndex, CellStyle style, List<String> headers) {
    Row row = sheet.createRow(rowIndex);
    for (int i = 0; i < headers.size(); i++) {
      Cell cell = row.createCell(i);
      cell.setCellValue(headers.get(i));
      cell.setCellStyle(style);
    }
    return rowIndex + 1;
  }

  private void writeCell(Cell cell, Object value) {
    if (value == null) {
      cell.setBlank();
    } else if (value instanceof BigDecimal decimal) {
      cell.setCellValue(decimal.doubleValue());
    } else if (value instanceof Integer || value instanceof Long) {
      cell.setCellValue(((Number) value).doubleValue());
    } else if (value instanceof Number number) {
      cell.setCellValue(number.doubleValue());
    } else if (value instanceof Boolean bool) {
      cell.setCellValue(bool);
    } else {
      cell.setCellValue(stringify(value));
    }
  }

  private String safeSheetName(String raw, Set<String> used) {
    String name =
        (raw == null || raw.isBlank() ? "widget" : raw).replaceAll("[\\\\/?*\\[\\]:]", "-");
    if (name.length() > 28) {
      name = name.substring(0, 28);
    }
    String candidate = name;
    int suffix = 2;
    while (!used.add(candidate.toLowerCase())) {
      candidate = name + "_" + suffix++;
      if (candidate.length() > 31) {
        candidate = candidate.substring(0, 31 - String.valueOf(suffix).length()) + suffix;
      }
    }
    return candidate;
  }

  // ------------------------------------------------------------------ shared helpers

  private List<String> labels(List<ColumnDef> columns) {
    List<String> out = new ArrayList<>();
    for (ColumnDef column : columns) {
      out.add(column.label() == null || column.label().isBlank() ? column.name() : column.label());
    }
    return out;
  }

  private List<List<String>> toPdfRows(DatasetRunResult result, int cap) {
    List<List<String>> rows = new ArrayList<>();
    int limit = Math.min(result.rows().size(), Math.max(1, cap));
    for (int i = 0; i < limit; i++) {
      Map<String, Object> row = result.rows().get(i);
      List<String> cells = new ArrayList<>();
      for (ColumnDef column : result.columns()) {
        cells.add(stringify(row.get(column.name())));
      }
      rows.add(cells);
    }
    if (result.rows().size() > limit) {
      List<String> note = new ArrayList<>();
      note.add("… 仅导出前 " + limit + " 行，共 " + result.rowCount() + " 行；完整数据请导出 Excel");
      while (note.size() < result.columns().size()) {
        note.add("");
      }
      rows.add(note);
    }
    return rows;
  }

  private String stringify(Object value) {
    if (value == null) {
      return "";
    }
    if (value instanceof BigDecimal decimal) {
      return decimal.toPlainString();
    }
    if (value instanceof LocalDateTime dateTime) {
      return dateTime.format(DATE_TIME);
    }
    if (value instanceof LocalDate date) {
      return date.toString();
    }
    if (value instanceof Map<?, ?> map) {
      return map.toString();
    }
    if (value instanceof List<?> list) {
      return list.toString();
    }
    return String.valueOf(value);
  }
}
