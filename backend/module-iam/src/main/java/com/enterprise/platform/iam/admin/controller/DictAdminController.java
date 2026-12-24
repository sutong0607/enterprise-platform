package com.enterprise.platform.iam.admin.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.iam.admin.dto.DictDtos.DataSaveRequest;
import com.enterprise.platform.iam.admin.dto.DictDtos.DictDataView;
import com.enterprise.platform.iam.admin.dto.DictDtos.DictTypeView;
import com.enterprise.platform.iam.admin.dto.DictDtos.TypeSaveRequest;
import com.enterprise.platform.iam.admin.service.DictAdminService;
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
@RequestMapping("/system/dicts")
@Tag(name = "Dictionaries", description = "Dictionary types, dictionary data and option lookups")
public class DictAdminController {

  private final DictAdminService dictAdminService;

  public DictAdminController(DictAdminService dictAdminService) {
    this.dictAdminService = dictAdminService;
  }

  @GetMapping("/types")
  @PreAuthorize("hasAuthority('system:dict:list')")
  @Operation(summary = "Page dictionary types with keyword/status filters and whitelisted sorting")
  public Result<PageResult<DictTypeView>> types(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) Integer status,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder) {
    return Result.success(
        dictAdminService.listTypes(page, size, keyword, status, sortBy, sortOrder));
  }

  @GetMapping("/types/{id}")
  @PreAuthorize("hasAuthority('system:dict:list')")
  public Result<DictTypeView> type(@PathVariable long id) {
    return Result.success(dictAdminService.getType(id));
  }

  @PostMapping("/types")
  @PreAuthorize("hasAuthority('system:dict:create')")
  @AuditLog(module = "system", action = "dict-type-create", resource = "sys_dict_type")
  @Operation(summary = "Create a dictionary type; dictType must be unique inside the tenant")
  public Result<DictTypeView> createType(@Valid @RequestBody TypeSaveRequest request) {
    return Result.success(dictAdminService.createType(request));
  }

  @PutMapping("/types/{id}")
  @PreAuthorize("hasAuthority('system:dict:update')")
  @AuditLog(module = "system", action = "dict-type-update", resource = "sys_dict_type")
  public Result<DictTypeView> updateType(
      @PathVariable long id, @Valid @RequestBody TypeSaveRequest request) {
    return Result.success(dictAdminService.updateType(id, request));
  }

  @DeleteMapping("/types/{id}")
  @PreAuthorize("hasAuthority('system:dict:delete')")
  @AuditLog(module = "system", action = "dict-type-delete", resource = "sys_dict_type")
  public Result<Void> deleteType(@PathVariable long id) {
    dictAdminService.deleteType(id);
    return Result.success();
  }

  @GetMapping("/data")
  @PreAuthorize("hasAuthority('system:dictdata:list')")
  @Operation(summary = "Page dictionary data; optional dictType/keyword/status filters")
  public Result<PageResult<DictDataView>> data(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String dictType,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) Integer status,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder) {
    return Result.success(
        dictAdminService.listData(page, size, dictType, keyword, status, sortBy, sortOrder));
  }

  @GetMapping("/data/{id}")
  @PreAuthorize("hasAuthority('system:dictdata:list')")
  public Result<DictDataView> dataItem(@PathVariable long id) {
    return Result.success(dictAdminService.getData(id));
  }

  @GetMapping("/options/{dictType}")
  @PreAuthorize("hasAuthority('system:dictdata:list')")
  @Operation(summary = "Enabled dictionary options for a type, ordered by sortNo (DictSelect)")
  public Result<List<DictDataView>> options(@PathVariable String dictType) {
    return Result.success(dictAdminService.options(dictType));
  }

  @PostMapping("/data")
  @PreAuthorize("hasAuthority('system:dictdata:create')")
  @AuditLog(module = "system", action = "dict-data-create", resource = "sys_dict_data")
  @Operation(summary = "Create dictionary data; the dictType must already exist")
  public Result<DictDataView> createData(@Valid @RequestBody DataSaveRequest request) {
    return Result.success(dictAdminService.createData(request));
  }

  @PutMapping("/data/{id}")
  @PreAuthorize("hasAuthority('system:dictdata:update')")
  @AuditLog(module = "system", action = "dict-data-update", resource = "sys_dict_data")
  public Result<DictDataView> updateData(
      @PathVariable long id, @Valid @RequestBody DataSaveRequest request) {
    return Result.success(dictAdminService.updateData(id, request));
  }

  @DeleteMapping("/data/{id}")
  @PreAuthorize("hasAuthority('system:dictdata:delete')")
  @AuditLog(module = "system", action = "dict-data-delete", resource = "sys_dict_data")
  public Result<Void> deleteData(@PathVariable long id) {
    dictAdminService.deleteData(id);
    return Result.success();
  }
}
