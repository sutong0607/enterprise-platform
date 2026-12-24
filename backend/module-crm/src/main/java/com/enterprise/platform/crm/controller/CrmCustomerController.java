package com.enterprise.platform.crm.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.crm.dto.CrmDtos.AssignRequest;
import com.enterprise.platform.crm.dto.CrmDtos.BatchAssignRequest;
import com.enterprise.platform.crm.dto.CrmDtos.BatchIdsRequest;
import com.enterprise.platform.crm.dto.CrmDtos.BatchResult;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerDetailView;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerFilter;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerSaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerView;
import com.enterprise.platform.crm.dto.CrmDtos.JobView;
import com.enterprise.platform.crm.dto.CrmDtos.TransferView;
import com.enterprise.platform.crm.service.CrmAsyncJobService;
import com.enterprise.platform.crm.service.CrmCustomerService;
import com.enterprise.platform.crm.service.CrmExcelSupport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/crm/customers")
@Tag(
    name = "CRM Customers",
    description = "CRM customers: data-scoped CRUD, assignment, import/export")
public class CrmCustomerController {

  private final CrmCustomerService customerService;
  private final CrmAsyncJobService jobService;

  public CrmCustomerController(CrmCustomerService customerService, CrmAsyncJobService jobService) {
    this.customerService = customerService;
    this.jobService = jobService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('crm:customer:list')")
  @Operation(
      summary =
          "Page customers with advanced filters (keyword/owner/dept/level/type/source/status/time) + sort; data scope applied")
  public Result<PageResult<CustomerView>> list(@ModelAttribute CustomerFilter filter) {
    return Result.success(customerService.list(filter));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:customer:list')")
  @Operation(
      summary = "Customer detail: contacts, recent follow-ups, opportunities and transfer history")
  public Result<CustomerDetailView> get(@PathVariable long id) {
    return Result.success(customerService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('crm:customer:create')")
  @AuditLog(module = "crm", action = "customer-create", resource = "crm_customer")
  public Result<CustomerView> create(@Valid @RequestBody CustomerSaveRequest request) {
    return Result.success(customerService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:customer:update')")
  @AuditLog(module = "crm", action = "customer-update", resource = "crm_customer")
  public Result<CustomerView> update(
      @PathVariable long id, @Valid @RequestBody CustomerSaveRequest request) {
    return Result.success(customerService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:customer:delete')")
  @AuditLog(module = "crm", action = "customer-delete", resource = "crm_customer")
  public Result<Void> delete(@PathVariable long id) {
    customerService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/assign")
  @PreAuthorize("hasAuthority('crm:customer:assign')")
  @AuditLog(module = "crm", action = "customer-assign", resource = "crm_customer_transfer")
  public Result<CustomerView> assign(
      @PathVariable long id, @Valid @RequestBody AssignRequest request) {
    return Result.success(customerService.assign(id, request));
  }

  @PostMapping("/{id}/transfer")
  @PreAuthorize("hasAuthority('crm:customer:transfer')")
  @AuditLog(module = "crm", action = "customer-transfer", resource = "crm_customer_transfer")
  public Result<CustomerView> transfer(
      @PathVariable long id, @Valid @RequestBody AssignRequest request) {
    return Result.success(customerService.transfer(id, request));
  }

  @GetMapping("/{id}/transfers")
  @PreAuthorize("hasAuthority('crm:customer:list')")
  public Result<List<TransferView>> transfers(@PathVariable long id) {
    return Result.success(customerService.transfers(id));
  }

  @PostMapping("/batch-assign")
  @PreAuthorize("hasAuthority('crm:customer:assign')")
  @AuditLog(module = "crm", action = "customer-batch-assign", resource = "crm_customer_transfer")
  public Result<BatchResult> batchAssign(@Valid @RequestBody BatchAssignRequest request) {
    return Result.success(
        customerService.batchAssign(
            request.ids(), request.ownerId(), request.deptId(), request.reason(), "ASSIGN"));
  }

  @PostMapping("/batch-transfer")
  @PreAuthorize("hasAuthority('crm:customer:transfer')")
  @AuditLog(module = "crm", action = "customer-batch-transfer", resource = "crm_customer_transfer")
  public Result<BatchResult> batchTransfer(@Valid @RequestBody BatchAssignRequest request) {
    return Result.success(
        customerService.batchAssign(
            request.ids(), request.ownerId(), request.deptId(), request.reason(), "TRANSFER"));
  }

  @PostMapping("/batch-delete")
  @PreAuthorize("hasAuthority('crm:customer:delete')")
  @AuditLog(module = "crm", action = "customer-batch-delete", resource = "crm_customer")
  public Result<BatchResult> batchDelete(@Valid @RequestBody BatchIdsRequest request) {
    return Result.success(customerService.batchDelete(request.ids()));
  }

  @GetMapping("/import/template")
  @PreAuthorize("hasAuthority('crm:customer:import')")
  @Operation(summary = "Download the customer import Excel template (.xlsx)")
  public ResponseEntity<byte[]> importTemplate() {
    byte[] bytes = CrmExcelSupport.customerImportTemplate();
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(CrmAsyncJobService.XLSX_CONTENT_TYPE))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"crm-customer-import-template.xlsx\"")
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .body(bytes);
  }

  @PostMapping("/import")
  @PreAuthorize("hasAuthority('crm:customer:import')")
  @AuditLog(module = "crm", action = "customer-import", resource = "crm_async_job")
  @Operation(summary = "Upload a customer Excel file and create an async import job")
  public Result<JobView> importCustomers(@RequestParam("file") MultipartFile file) {
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "读取上传文件失败：" + ex.getMessage());
    }
    return Result.success(jobService.submitImport(bytes, file.getOriginalFilename()));
  }

  @PostMapping("/export")
  @PreAuthorize("hasAuthority('crm:customer:export')")
  @AuditLog(module = "crm", action = "customer-export", resource = "crm_async_job")
  @Operation(
      summary = "Create an async export job using the same filters/sort as the customer list")
  public Result<JobView> exportCustomers(@RequestBody CustomerFilter filter) {
    return Result.success(jobService.submitExport(filter));
  }
}
