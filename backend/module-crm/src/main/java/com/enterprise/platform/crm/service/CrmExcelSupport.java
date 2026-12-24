package com.enterprise.platform.crm.service;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Tiny Excel helpers for the CRM customer import template and workbook parsing. */
public final class CrmExcelSupport {

  public static final String[] CUSTOMER_IMPORT_HEADERS = {
    "客户名称", "客户编号", "客户类型", "所属行业", "客户级别", "客户来源", "联系电话", "邮箱", "网站", "联系地址", "负责人ID", "备注"
  };

  private CrmExcelSupport() {}

  public static byte[] customerImportTemplate() {
    try (XSSFWorkbook workbook = new XSSFWorkbook();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet sheet = workbook.createSheet("客户导入");
      CellStyle headerStyle = workbook.createCellStyle();
      Font font = workbook.createFont();
      font.setBold(true);
      headerStyle.setFont(font);
      Row header = sheet.createRow(0);
      for (int i = 0; i < CUSTOMER_IMPORT_HEADERS.length; i++) {
        Cell cell = header.createCell(i);
        cell.setCellValue(CUSTOMER_IMPORT_HEADERS[i]);
        cell.setCellStyle(headerStyle);
        sheet.setColumnWidth(i, Math.min(45 * 256, 14 * 256));
      }
      sheet.createFreezePane(0, 1);

      Sheet guide = workbook.createSheet("填写说明");
      String[][] notes = {
        {"字段", "是否必填", "说明"},
        {"客户名称", "必填", "不超过 255 个字符"},
        {"客户编号", "选填", "留空自动生成 CUS-{id}；同租户唯一，不超过 64 个字符"},
        {"客户类型", "选填", "企业 / 个人，或 1 / 2；默认企业"},
        {"客户级别", "选填", "重点客户 / 普通客户 / 潜力客户，或 A / B / C"},
        {"客户来源", "选填", "官网 / 转介绍 / 展会 / 电话 / 其他，或 WEB / REFERRAL / EXHIBITION / PHONE / OTHER"},
        {"负责人ID", "选填", "填租户内启用的用户 ID；留空为当前导入人，负责人需存在于当前租户"},
        {"邮箱", "选填", "需符合邮箱格式"},
        {"状态", "说明", "导入的客户默认状态为正常（1），可在列表页停用"}
      };
      for (int r = 0; r < notes.length; r++) {
        Row row = guide.createRow(r);
        for (int c = 0; c < notes[r].length; c++) {
          row.createCell(c).setCellValue(notes[r][c]);
        }
      }
      guide.setColumnWidth(0, 20 * 256);
      guide.setColumnWidth(1, 12 * 256);
      guide.setColumnWidth(2, 90 * 256);
      workbook.write(out);
      return out.toByteArray();
    } catch (IOException ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成客户导入模板失败：" + ex.getMessage());
    }
  }

  /** Opens an uploaded .xlsx workbook or throws a friendly 400. */
  public static Workbook open(byte[] bytes) {
    if (bytes == null || bytes.length == 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "导入文件不能为空");
    }
    try {
      return WorkbookFactory.create(new ByteArrayInputStream(bytes));
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "无法解析 Excel 文件，请下载最新模板并以 .xlsx 格式上传");
    }
  }

  /** Maps trimmed header names in the first row to their column index. */
  public static Map<String, Integer> headerIndexes(Sheet sheet, DataFormatter formatter) {
    Map<String, Integer> indexes = new HashMap<>();
    Row header = sheet.getRow(0);
    if (header == null) return indexes;
    for (int c = 0; c < header.getLastCellNum(); c++) {
      String name = formatter.formatCellValue(header.getCell(c)).trim();
      if (!name.isEmpty()) indexes.putIfAbsent(name, c);
    }
    return indexes;
  }

  public static String cellText(Row row, Integer index, DataFormatter formatter) {
    if (row == null || index == null) return "";
    Cell cell = row.getCell(index);
    return formatter.formatCellValue(cell).trim();
  }

  /** Best-effort row summary used in crm_import_error.raw_row (≤1000 chars). */
  public static String rowSummary(Row row, DataFormatter formatter) {
    StringBuilder builder = new StringBuilder();
    for (int c = 0; c < row.getLastCellNum(); c++) {
      String value = formatter.formatCellValue(row.getCell(c)).trim();
      if (value.isEmpty()) continue;
      if (builder.length() > 0) builder.append(" | ");
      builder.append(value);
      if (builder.length() > 900) break;
    }
    return CrmSupport.truncate(builder.toString(), 1000);
  }
}
