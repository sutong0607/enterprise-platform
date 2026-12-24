package com.enterprise.platform.form.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.form.dto.FormDtos.InstanceDetailView;
import com.enterprise.platform.form.dto.FormDtos.InstanceView;
import com.enterprise.platform.form.service.FormInstanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/form/instances")
@Tag(
    name = "Form Instances",
    description =
        "Submitted form instances; tenant-scoped, filterable by formKey/time and indexed field values (created via workflow start)")
public class FormInstanceController {

  private final FormInstanceService instanceService;

  public FormInstanceController(FormInstanceService instanceService) {
    this.instanceService = instanceService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('form:instance:list')")
  @Operation(
      summary =
          "Page instances (formKey/businessKey/status/keyword/mine/time). Indexed field filter: fieldKey + fieldOp(eq|like|between) + fieldValue(+fieldValue2); fieldKey requires formKey")
  public Result<PageResult<InstanceView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String formKey,
      @RequestParam(required = false) String businessKey,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Boolean mine,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String startTime,
      @RequestParam(required = false) String endTime,
      @RequestParam(required = false) String fieldKey,
      @RequestParam(required = false) String fieldOp,
      @RequestParam(required = false) String fieldValue,
      @RequestParam(required = false) String fieldValue2) {
    return Result.success(
        instanceService.list(
            page,
            size,
            formKey,
            businessKey,
            status,
            mine,
            keyword,
            startTime,
            endTime,
            fieldKey,
            fieldOp,
            fieldValue,
            fieldValue2));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('form:instance:detail')")
  @Operation(
      summary =
          "Instance detail with its recorded form_version schema + layout (old instances render with their old schema)")
  public Result<InstanceDetailView> detail(@PathVariable long id) {
    return Result.success(instanceService.detail(id));
  }
}
