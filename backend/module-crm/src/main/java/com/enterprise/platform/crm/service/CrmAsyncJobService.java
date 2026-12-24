package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerFilter;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerSaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerView;
import com.enterprise.platform.crm.dto.CrmDtos.ImportErrorView;
import com.enterprise.platform.crm.dto.CrmDtos.JobFile;
import com.enterprise.platform.crm.dto.CrmDtos.JobView;
import com.enterprise.platform.crm.entity.CrmAsyncJobEntity;
import com.enterprise.platform.crm.entity.CrmImportErrorEntity;
import com.enterprise.platform.crm.mapper.CrmAsyncJobMapper;
import com.enterprise.platform.crm.mapper.CrmCustomerMapper;
import com.enterprise.platform.crm.mapper.CrmImportErrorMapper;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Asynchronous CRM customer import/export with progress, row-level validation and error detail. */
@Service
public class CrmAsyncJobService {

  public static final String JOB_IMPORT = "CUSTOMER_IMPORT";
  public static final String JOB_EXPORT = "CUSTOMER_EXPORT";
  public static final String PENDING = "PENDING";
  public static final String RUNNING = "RUNNING";
  public static final String SUCCESS = "SUCCESS";
  public static final String FAILED = "FAILED";
  public static final String XLSX_CONTENT_TYPE =
      "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

  private static final Logger log = LoggerFactory.getLogger(CrmAsyncJobService.class);
  private static final long MAX_IMPORT_BYTES = 5L * 1024 * 1024;
  private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
  private static final DateTimeFormatter DISPLAY_TIME =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
  private static final Set<String> JOB_TYPES = Set.of(JOB_IMPORT, JOB_EXPORT);
  private static final Set<String> JOB_STATUSES = Set.of(PENDING, RUNNING, SUCCESS, FAILED);

  private final CrmAsyncJobMapper jobMapper;
  private final CrmImportErrorMapper errorMapper;
  private final CrmCustomerMapper customerMapper;
  private final CrmCustomerService customerService;
  private final UserDirectoryService userDirectory;
  private final JsonMapper jsonMapper;
  private final JdbcTemplate jdbcTemplate;
  private final ExecutorService crmJobExecutor;

  public CrmAsyncJobService(
      CrmAsyncJobMapper jobMapper,
      CrmImportErrorMapper errorMapper,
      CrmCustomerMapper customerMapper,
      CrmCustomerService customerService,
      UserDirectoryService userDirectory,
      JsonMapper jsonMapper,
      JdbcTemplate jdbcTemplate,
      @Qualifier("crmJobExecutor") ExecutorService crmJobExecutor) {
    this.jobMapper = jobMapper;
    this.errorMapper = errorMapper;
    this.customerMapper = customerMapper;
    this.customerService = customerService;
    this.userDirectory = userDirectory;
    this.jsonMapper = jsonMapper;
    this.jdbcTemplate = jdbcTemplate;
    this.crmJobExecutor = crmJobExecutor;
  }

  // ------------------------------------------------------------------ submit

  public JobView submitImport(byte[] bytes, String originalFilename) {
    if (bytes == null || bytes.length == 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "导入文件不能为空");
    }
    if (bytes.length > MAX_IMPORT_BYTES) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "导入文件不能超过 5MB");
    }
    String fileName = CrmSupport.text(originalFilename);
    if (fileName == null) fileName = "customers.xlsx";
    fileName = CrmSupport.truncate(fileName, 255);
    if (!fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "仅支持 .xlsx 格式的 Excel 文件");
    }
    CrmAsyncJobEntity job = new CrmAsyncJobEntity();
    job.setTenantId(CrmSupport.tenantId());
    job.setJobType(JOB_IMPORT);
    job.setStatus(PENDING);
    job.setFileName(fileName);
    job.setFileData(bytes);
    job.setCreatedBy(CrmSupport.userId());
    jobMapper.insert(job);
    schedule(job.getId());
    return toViews(List.of(jobMapper.selectById(job.getId()))).get(0);
  }

  public JobView submitExport(CustomerFilter filter) {
    CrmAsyncJobEntity job = new CrmAsyncJobEntity();
    job.setTenantId(CrmSupport.tenantId());
    job.setJobType(JOB_EXPORT);
    job.setStatus(PENDING);
    job.setCreatedBy(CrmSupport.userId());
    try {
      job.setParamsJson(
          jsonMapper.writeValueAsString(filter == null ? CrmCustomerService.EMPTY_FILTER : filter));
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "导出条件序列化失败：" + ex.getMessage());
    }
    jobMapper.insert(job);
    schedule(job.getId());
    return toViews(List.of(jobMapper.selectById(job.getId()))).get(0);
  }

  private void schedule(long jobId) {
    TenantContext.Snapshot snapshot = TenantContext.capture();
    crmJobExecutor.submit(
        () -> {
          try {
            TenantContext.runWith(snapshot, () -> runJob(jobId));
          } catch (Throwable ex) {
            log.error("CRM async job dispatch failed: job={}", jobId, ex);
          }
        });
  }

  // ------------------------------------------------------------------ queries

  public PageResult<JobView> list(Integer page, Integer size, String jobType, String status) {
    QueryWrapper<CrmAsyncJobEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId());
    String type = CrmSupport.text(jobType);
    if (type != null) {
      if (!JOB_TYPES.contains(type.toUpperCase(Locale.ROOT))) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的 jobType：" + type);
      }
      wrapper.eq("job_type", type.toUpperCase(Locale.ROOT));
    }
    String st = CrmSupport.text(status);
    if (st != null) {
      if (!JOB_STATUSES.contains(st.toUpperCase(Locale.ROOT))) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的任务状态：" + st);
      }
      wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    }
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<CrmAsyncJobEntity> query = new Page<>(CrmSupport.page(page), CrmSupport.size(size));
    Page<CrmAsyncJobEntity> result = jobMapper.selectPage(query, wrapper);
    return PageResult.of(
        toViews(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  public JobView get(long id) {
    return toViews(List.of(requireJob(id))).get(0);
  }

  public PageResult<ImportErrorView> errors(long jobId, Integer page, Integer size) {
    requireJob(jobId);
    QueryWrapper<CrmImportErrorEntity> wrapper = new QueryWrapper<>();
    wrapper
        .eq("tenant_id", CrmSupport.tenantId())
        .eq("job_id", jobId)
        .orderByAsc("row_no")
        .orderByAsc("id");
    Page<CrmImportErrorEntity> query = new Page<>(CrmSupport.page(page), CrmSupport.size(size));
    Page<CrmImportErrorEntity> result = errorMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(CrmViews::importError).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public JobFile download(long jobId) {
    CrmAsyncJobEntity job = requireJob(jobId);
    if (!JOB_EXPORT.equals(job.getJobType())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "仅导出任务支持下载");
    }
    if (!SUCCESS.equals(job.getStatus())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "导出任务尚未完成，当前状态：" + job.getStatus());
    }
    byte[] bytes = readFileData(jobId);
    if (bytes == null || bytes.length == 0) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "导出文件不存在或已失效");
    }
    String name =
        CrmSupport.text(job.getResultFileName()) == null
            ? "crm-customers-" + jobId + ".xlsx"
            : job.getResultFileName();
    return new JobFile(bytes, name, XLSX_CONTENT_TYPE);
  }

  /** Reads the BLOB directly: large-byte-array auto mapping on H2 BLOB is unreliable. */
  private byte[] readFileData(long jobId) {
    return jdbcTemplate.query(
        "SELECT file_data FROM crm_async_job WHERE tenant_id = ? AND id = ? AND deleted = 0",
        rs -> rs.next() ? rs.getBytes(1) : null,
        CrmSupport.tenantId(),
        jobId);
  }

  private CrmAsyncJobEntity requireJob(long id) {
    CrmAsyncJobEntity job =
        jobMapper.selectOne(
            new QueryWrapper<CrmAsyncJobEntity>()
                .eq("tenant_id", CrmSupport.tenantId())
                .eq("id", id));
    if (job == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "任务不存在或无权访问");
    }
    return job;
  }

  // ------------------------------------------------------------------ execution

  /** Runs a PENDING job; the caller must have installed the tenant context snapshot. */
  public void runJob(long jobId) {
    long tenant = CrmSupport.tenantId();
    CrmAsyncJobEntity job =
        jobMapper.selectOne(
            new QueryWrapper<CrmAsyncJobEntity>().eq("tenant_id", tenant).eq("id", jobId));
    if (job == null || !PENDING.equals(job.getStatus())) return;
    UpdateWrapper<CrmAsyncJobEntity> start =
        new UpdateWrapper<CrmAsyncJobEntity>()
            .eq("tenant_id", tenant)
            .eq("id", jobId)
            .eq("status", PENDING)
            .set("status", RUNNING)
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    if (jobMapper.update(null, start) != 1) return;
    try {
      if (JOB_IMPORT.equals(job.getJobType())) {
        importJob(job);
      } else if (JOB_EXPORT.equals(job.getJobType())) {
        exportJob(job);
      } else {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "未知任务类型：" + job.getJobType());
      }
    } catch (Exception ex) {
      String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
      markFailed(jobId, message);
      log.warn("CRM async job failed: job={} message={}", jobId, message);
    }
  }

  private void importJob(CrmAsyncJobEntity job) throws Exception {
    byte[] bytes = readFileData(job.getId());
    try (Workbook workbook = CrmExcelSupport.open(bytes)) {
      if (workbook.getNumberOfSheets() == 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "Excel 文件中没有工作表");
      }
      Sheet sheet = workbook.getSheetAt(0);
      DataFormatter formatter = new DataFormatter();
      Map<String, Integer> headers = CrmExcelSupport.headerIndexes(sheet, formatter);
      if (!headers.containsKey("客户名称")) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "导入模板不正确：缺少必需列「客户名称」");
      }
      List<Row> dataRows = new ArrayList<>();
      for (int r = 1; r <= sheet.getLastRowNum(); r++) {
        Row row = sheet.getRow(r);
        if (row == null) continue;
        if (isBlankRow(row, formatter)) continue;
        dataRows.add(row);
      }
      if (dataRows.isEmpty()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "导入文件中没有数据行");
      }
      int total = dataRows.size();
      setTotalRows(job.getId(), total);
      int processed = 0;
      int success = 0;
      int failed = 0;
      Set<String> seenNos = new HashSet<>();
      for (Row row : dataRows) {
        processed++;
        int excelRowNo = row.getRowNum() + 1;
        Map<String, String> data = readRow(row, headers, formatter);
        List<RowError> errors = new ArrayList<>();
        CustomerSaveRequest request =
            buildImportRequest(data, errors, seenNos, CrmSupport.tenantId());
        if (!errors.isEmpty()) {
          recordErrors(job.getId(), excelRowNo, CrmExcelSupport.rowSummary(row, formatter), errors);
          failed++;
        } else {
          try {
            customerService.create(request);
            success++;
          } catch (BusinessException ex) {
            recordErrors(
                job.getId(),
                excelRowNo,
                CrmExcelSupport.rowSummary(row, formatter),
                List.of(new RowError(null, ex.getMessage())));
            failed++;
          } catch (RuntimeException ex) {
            recordErrors(
                job.getId(),
                excelRowNo,
                CrmExcelSupport.rowSummary(row, formatter),
                List.of(new RowError(null, "导入失败：" + ex.getMessage())));
            failed++;
          }
        }
        updateProgress(job.getId(), processed, total, success, failed);
        if (processed % 20 == 0) {
          log.info(
              "CRM customer import progress: job={} processed={}/{} success={} failed={}",
              job.getId(),
              processed,
              total,
              success,
              failed);
        }
      }
      updateProgress(job.getId(), total, total, success, failed);
      finish(job.getId(), SUCCESS, null);
    }
  }

  private CustomerSaveRequest buildImportRequest(
      Map<String, String> data, List<RowError> errors, Set<String> seenNos, long tenant) {
    String name = text(data.get("客户名称"));
    if (name == null) errors.add(new RowError("客户名称", "客户名称不能为空"));
    else if (name.length() > 255) errors.add(new RowError("客户名称", "客户名称不能超过 255 个字符"));

    String customerNo = text(data.get("客户编号"));
    if (customerNo != null) {
      if (customerNo.length() > 64) {
        errors.add(new RowError("客户编号", "客户编号不能超过 64 个字符"));
      } else if (!seenNos.add(customerNo)) {
        errors.add(new RowError("客户编号", "客户编号在导入文件中重复：" + customerNo));
      } else if (customerMapper.countByCustomerNo(tenant, customerNo) > 0) {
        errors.add(new RowError("客户编号", "客户编号已存在：" + customerNo));
      }
    }

    Integer customerType = null;
    String typeRaw = text(data.get("客户类型"));
    if (typeRaw != null) {
      String normalized = typeRaw.replace(".0", "");
      switch (normalized) {
        case "1", "企业" -> customerType = 1;
        case "2", "个人" -> customerType = 2;
        default -> errors.add(new RowError("客户类型", "客户类型只能为企业/个人（或 1/2）"));
      }
    }

    String industry = limitText(data.get("所属行业"), "所属行业", 64, errors);

    String level = null;
    String levelRaw = text(data.get("客户级别"));
    if (levelRaw != null) {
      try {
        level = CrmSupport.normalizeLevel(levelRaw);
      } catch (BusinessException ex) {
        errors.add(new RowError("客户级别", ex.getMessage()));
      }
    }

    String source = null;
    String sourceRaw = text(data.get("客户来源"));
    if (sourceRaw != null) {
      try {
        source = CrmSupport.normalizeSource(sourceRaw);
      } catch (BusinessException ex) {
        errors.add(new RowError("客户来源", ex.getMessage()));
      }
    }

    String phone = limitText(data.get("联系电话"), "联系电话", 32, errors);
    String email = limitText(data.get("邮箱"), "邮箱", 128, errors);
    if (email != null && !EMAIL_PATTERN.matcher(email).matches()) {
      errors.add(new RowError("邮箱", "邮箱格式不正确"));
    }
    String website = limitText(data.get("网站"), "网站", 255, errors);
    String address = limitText(data.get("联系地址"), "联系地址", 500, errors);
    String remark = limitText(data.get("备注"), "备注", 1000, errors);

    Long ownerId = null;
    String ownerRaw = text(data.get("负责人ID"));
    if (ownerRaw != null) {
      String numeric = ownerRaw.replace(".0", "");
      try {
        long parsed = Long.parseLong(numeric);
        if (parsed <= 0) {
          errors.add(new RowError("负责人ID", "负责人ID 必须为正整数"));
        } else if (!userDirectory.existsActiveUser(parsed)) {
          errors.add(new RowError("负责人ID", "负责人不存在或未启用：" + parsed));
        } else {
          ownerId = parsed;
        }
      } catch (NumberFormatException ex) {
        errors.add(new RowError("负责人ID", "负责人ID 必须为正整数"));
      }
    }
    return new CustomerSaveRequest(
        customerNo,
        name,
        null,
        customerType,
        industry,
        level,
        source,
        phone,
        email,
        website,
        address,
        ownerId,
        null,
        1,
        remark);
  }

  private void exportJob(CrmAsyncJobEntity job) throws Exception {
    CustomerFilter filter =
        CrmSupport.text(job.getParamsJson()) == null
            ? CrmCustomerService.EMPTY_FILTER
            : readFilter(job.getParamsJson());
    List<CustomerView> views = customerService.exportViews(filter);
    int total = views.size();
    setTotalRows(job.getId(), total);
    String[] headers = {
      "客户编号", "客户名称", "客户简称", "客户类型", "所属行业", "客户级别", "客户来源", "联系电话", "邮箱", "网站", "联系地址", "负责人",
      "部门", "状态", "最后联系时间", "备注", "创建时间"
    };
    SXSSFWorkbook workbook = new SXSSFWorkbook(200);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try {
      workbook.setCompressTempFiles(true);
      Sheet sheet = workbook.createSheet("客户");
      Row header = sheet.createRow(0);
      for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
      int processed = 0;
      for (CustomerView v : views) {
        Row row = sheet.createRow(++processed);
        int c = 0;
        row.createCell(c++).setCellValue(orEmpty(v.customerNo()));
        row.createCell(c++).setCellValue(orEmpty(v.customerName()));
        row.createCell(c++).setCellValue(orEmpty(v.shortName()));
        row.createCell(c++).setCellValue(customerTypeLabel(v.customerType()));
        row.createCell(c++).setCellValue(orEmpty(v.industry()));
        row.createCell(c++).setCellValue(customerLevelLabel(v.customerLevel()));
        row.createCell(c++).setCellValue(customerSourceLabel(v.customerSource()));
        row.createCell(c++).setCellValue(orEmpty(v.phone()));
        row.createCell(c++).setCellValue(orEmpty(v.email()));
        row.createCell(c++).setCellValue(orEmpty(v.website()));
        row.createCell(c++).setCellValue(orEmpty(v.address()));
        row.createCell(c++).setCellValue(orEmpty(v.ownerName()));
        row.createCell(c++).setCellValue(orEmpty(v.deptName()));
        row.createCell(c++).setCellValue(Integer.valueOf(1).equals(v.status()) ? "正常" : "停用");
        row.createCell(c++)
            .setCellValue(v.lastContactAt() == null ? "" : v.lastContactAt().format(DISPLAY_TIME));
        row.createCell(c++).setCellValue(orEmpty(v.remark()));
        row.createCell(c++)
            .setCellValue(v.createdAt() == null ? "" : v.createdAt().format(DISPLAY_TIME));
        if (processed % 50 == 0 || processed == total) {
          updateProgress(job.getId(), processed, total, processed, 0);
        }
      }
      workbook.write(out);
    } finally {
      try {
        workbook.close();
      } finally {
        workbook.dispose();
      }
    }
    byte[] bytes = out.toByteArray();
    String resultName = "crm-customers-" + job.getId() + ".xlsx";
    UpdateWrapper<CrmAsyncJobEntity> finish =
        new UpdateWrapper<CrmAsyncJobEntity>()
            .eq("tenant_id", CrmSupport.tenantId())
            .eq("id", job.getId())
            .set("status", SUCCESS)
            .set("file_data", bytes)
            .set("result_file_name", resultName)
            .set("processed_rows", total)
            .set("success_rows", total)
            .set("failed_rows", 0)
            .set("updated_at", LocalDateTime.now())
            .set("updated_by", CrmSupport.userId())
            .setSql("version = version + 1");
    jobMapper.update(null, finish);
  }

  private CustomerFilter readFilter(String json) {
    try {
      return jsonMapper.readValue(json, CustomerFilter.class);
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "导出条件解析失败：" + ex.getMessage());
    }
  }

  private void recordErrors(long jobId, int rowNo, String rawRow, List<RowError> errors) {
    long tenant = CrmSupport.tenantId();
    for (RowError error : errors) {
      CrmImportErrorEntity entity = new CrmImportErrorEntity();
      entity.setTenantId(tenant);
      entity.setJobId(jobId);
      entity.setRowNo(rowNo);
      entity.setFieldName(error.field());
      entity.setMessage(CrmSupport.truncate(error.message(), 500));
      entity.setRawRow(rawRow);
      entity.setCreatedBy(CrmSupport.userId());
      errorMapper.insert(entity);
    }
  }

  private void setTotalRows(long jobId, int total) {
    UpdateWrapper<CrmAsyncJobEntity> update =
        new UpdateWrapper<CrmAsyncJobEntity>()
            .eq("tenant_id", CrmSupport.tenantId())
            .eq("id", jobId)
            .set("total_rows", total)
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    jobMapper.update(null, update);
  }

  private void updateProgress(long jobId, int processed, int total, int success, int failed) {
    UpdateWrapper<CrmAsyncJobEntity> update =
        new UpdateWrapper<CrmAsyncJobEntity>()
            .eq("tenant_id", CrmSupport.tenantId())
            .eq("id", jobId)
            .set("total_rows", total)
            .set("processed_rows", processed)
            .set("success_rows", success)
            .set("failed_rows", failed)
            .set("updated_at", LocalDateTime.now())
            .set("updated_by", CrmSupport.userId())
            .setSql("version = version + 1");
    jobMapper.update(null, update);
  }

  private void finish(long jobId, String status, String errorMessage) {
    UpdateWrapper<CrmAsyncJobEntity> update =
        new UpdateWrapper<CrmAsyncJobEntity>()
            .eq("tenant_id", CrmSupport.tenantId())
            .eq("id", jobId)
            .set("status", status)
            .set("error_message", CrmSupport.truncate(errorMessage, 1000))
            .set("updated_at", LocalDateTime.now())
            .set("updated_by", CrmSupport.userId())
            .setSql("version = version + 1");
    jobMapper.update(null, update);
  }

  private void markFailed(long jobId, String message) {
    finish(jobId, FAILED, message);
  }

  private Map<String, String> readRow(
      Row row, Map<String, Integer> headers, DataFormatter formatter) {
    Map<String, String> data = new HashMap<>();
    for (Map.Entry<String, Integer> entry : headers.entrySet()) {
      data.put(entry.getKey(), CrmExcelSupport.cellText(row, entry.getValue(), formatter));
    }
    return data;
  }

  private boolean isBlankRow(Row row, DataFormatter formatter) {
    for (int c = 0; c < row.getLastCellNum(); c++) {
      if (!formatter.formatCellValue(row.getCell(c)).trim().isEmpty()) return false;
    }
    return true;
  }

  private List<JobView> toViews(List<CrmAsyncJobEntity> rows) {
    Set<Long> userIds = new LinkedHashSet<>();
    for (CrmAsyncJobEntity row : rows) userIds.add(row.getCreatedBy());
    Map<Long, String> names = userDirectory.displayNames(userIds);
    return rows.stream().map(r -> CrmViews.job(r, names.get(r.getCreatedBy()))).toList();
  }

  private static String text(String raw) {
    return CrmSupport.text(raw);
  }

  private String limitText(String raw, String field, int max, List<RowError> errors) {
    String value = text(raw);
    if (value != null && value.length() > max) {
      errors.add(new RowError(field, field + "不能超过 " + max + " 个字符"));
      return null;
    }
    return value;
  }

  private static String orEmpty(String value) {
    return value == null ? "" : value;
  }

  private static String customerTypeLabel(Integer type) {
    if (type == null) return "";
    return type == 2 ? "个人" : "企业";
  }

  private static String customerLevelLabel(String level) {
    if (level == null) return "";
    return switch (level) {
      case "A" -> "重点客户";
      case "B" -> "普通客户";
      case "C" -> "潜力客户";
      default -> level;
    };
  }

  private static String customerSourceLabel(String source) {
    if (source == null) return "";
    return switch (source) {
      case "WEB" -> "官网";
      case "REFERRAL" -> "转介绍";
      case "EXHIBITION" -> "展会";
      case "PHONE" -> "电话";
      case "OTHER" -> "其他";
      default -> source;
    };
  }

  private record RowError(String field, String message) {}
}
