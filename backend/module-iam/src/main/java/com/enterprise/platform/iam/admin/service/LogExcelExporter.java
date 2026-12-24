package com.enterprise.platform.iam.admin.service;

import com.enterprise.platform.common.audit.SensitiveDataMasker;
import com.enterprise.platform.iam.admin.dto.LogDtos.AuditLogView;
import com.enterprise.platform.iam.admin.dto.LogDtos.LoginLogView;
import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * Streams audit/login log rows to an XLSX workbook. Sensitive request parameters and free-text
 * messages are masked with the same {@link SensitiveDataMasker} used by the audit aspect.
 */
@Component
public class LogExcelExporter {

  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

  public void writeAuditLogs(List<AuditLogView> rows, OutputStream out) throws IOException {
    String[] headers = {
      "ID",
      "TraceId",
      "用户ID",
      "用户名",
      "模块",
      "资源",
      "动作",
      "请求方法",
      "请求URI",
      "请求参数（脱敏）",
      "结果",
      "错误信息（脱敏）",
      "IP",
      "User-Agent",
      "耗时(ms)",
      "时间"
    };
    try (SXSSFWorkbook workbook = new SXSSFWorkbook(200)) {
      Sheet sheet = workbook.createSheet("audit-logs");
      CellStyle headerStyle = headerStyle(workbook);
      Row header = sheet.createRow(0);
      for (int i = 0; i < headers.length; i++) {
        Cell cell = header.createCell(i);
        cell.setCellValue(headers[i]);
        cell.setCellStyle(headerStyle);
      }
      sheet.createFreezePane(0, 1);
      int rowIndex = 1;
      for (AuditLogView row : rows) {
        Row r = sheet.createRow(rowIndex++);
        int c = 0;
        r.createCell(c++).setCellValue(text(row.id()));
        r.createCell(c++).setCellValue(text(row.traceId()));
        r.createCell(c++).setCellValue(text(row.userId()));
        r.createCell(c++).setCellValue(text(row.username()));
        r.createCell(c++).setCellValue(text(row.module()));
        r.createCell(c++).setCellValue(text(row.resource()));
        r.createCell(c++).setCellValue(text(row.action()));
        r.createCell(c++).setCellValue(text(row.httpMethod()));
        r.createCell(c++).setCellValue(text(row.requestUri()));
        r.createCell(c++).setCellValue(text(SensitiveDataMasker.mask(row.requestParams())));
        r.createCell(c++).setCellValue(Integer.valueOf(1).equals(row.success()) ? "成功" : "失败");
        r.createCell(c++).setCellValue(text(SensitiveDataMasker.mask(row.errorMsg())));
        r.createCell(c++).setCellValue(text(row.ip()));
        r.createCell(c++).setCellValue(text(row.userAgent()));
        r.createCell(c++).setCellValue(row.durationMs() == null ? "" : row.durationMs().toString());
        r.createCell(c++).setCellValue(time(row.createdAt()));
      }
      workbook.write(out);
      workbook.dispose();
    }
  }

  public void writeLoginLogs(List<LoginLogView> rows, OutputStream out) throws IOException {
    String[] headers = {"ID", "用户ID", "用户名", "登录类型", "结果", "IP", "User-Agent", "消息（脱敏）", "时间"};
    try (SXSSFWorkbook workbook = new SXSSFWorkbook(200)) {
      Sheet sheet = workbook.createSheet("login-logs");
      CellStyle headerStyle = headerStyle(workbook);
      Row header = sheet.createRow(0);
      for (int i = 0; i < headers.length; i++) {
        Cell cell = header.createCell(i);
        cell.setCellValue(headers[i]);
        cell.setCellStyle(headerStyle);
      }
      sheet.createFreezePane(0, 1);
      int rowIndex = 1;
      for (LoginLogView row : rows) {
        Row r = sheet.createRow(rowIndex++);
        int c = 0;
        r.createCell(c++).setCellValue(text(row.id()));
        r.createCell(c++).setCellValue(text(row.userId()));
        r.createCell(c++).setCellValue(text(row.username()));
        r.createCell(c++).setCellValue(text(row.loginType()));
        r.createCell(c++).setCellValue(Integer.valueOf(1).equals(row.success()) ? "成功" : "失败");
        r.createCell(c++).setCellValue(text(row.ip()));
        r.createCell(c++).setCellValue(text(row.userAgent()));
        r.createCell(c++).setCellValue(text(SensitiveDataMasker.mask(row.message())));
        r.createCell(c++).setCellValue(time(row.createdAt()));
      }
      workbook.write(out);
      workbook.dispose();
    }
  }

  private CellStyle headerStyle(SXSSFWorkbook workbook) {
    CellStyle style = workbook.createCellStyle();
    Font font = workbook.createFont();
    font.setBold(true);
    style.setFont(font);
    return style;
  }

  private String text(Object value) {
    return value == null ? "" : String.valueOf(value);
  }

  private String time(LocalDateTime value) {
    return value == null ? "" : value.format(TIME);
  }
}
