package com.enterprise.platform.form.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.form.dto.FormDtos.DefinitionSaveRequest;
import com.enterprise.platform.form.dto.FormDtos.DefinitionView;
import com.enterprise.platform.form.service.FormDefinitionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@RequestMapping("/form/definitions")
@Tag(
    name = "Form Definitions",
    description = "Versioned JSON-schema form definitions (DRAFT editable, ACTIVE immutable)")
public class FormDefinitionController {

  private final FormDefinitionService definitionService;

  public FormDefinitionController(FormDefinitionService definitionService) {
    this.definitionService = definitionService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('form:definition:list')")
  @Operation(
      summary =
          "Page form definitions with formKey/keyword/status filters; list rows omit schema and layout")
  public Result<PageResult<DefinitionView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String formKey,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String status) {
    return Result.success(definitionService.list(page, size, formKey, keyword, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('form:definition:list')")
  @Operation(summary = "Get one definition version including parsed schema and layout")
  public Result<DefinitionView> get(@PathVariable long id) {
    return Result.success(definitionService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('form:definition:create')")
  @AuditLog(module = "form", action = "definition-create", resource = "wf_form_def")
  @Operation(
      summary =
          "Create a new DRAFT version (same formKey auto-increments formVersion); schema + layout are validated")
  public Result<DefinitionView> create(@Valid @RequestBody DefinitionSaveRequest request) {
    return Result.success(definitionService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('form:definition:update')")
  @AuditLog(module = "form", action = "definition-update", resource = "wf_form_def")
  @Operation(
      summary = "Update a DRAFT only; formKey is immutable and published versions are frozen")
  public Result<DefinitionView> update(
      @PathVariable long id, @Valid @RequestBody DefinitionSaveRequest request) {
    return Result.success(definitionService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('form:definition:delete')")
  @AuditLog(module = "form", action = "definition-delete", resource = "wf_form_def")
  @Operation(summary = "Delete a DRAFT only")
  public Result<Void> delete(@PathVariable long id) {
    definitionService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/publish")
  @PreAuthorize("hasAuthority('form:definition:publish')")
  @AuditLog(module = "form", action = "definition-publish", resource = "wf_form_def")
  @Operation(
      summary =
          "Publish a DRAFT: archive the previous ACTIVE of the same formKey and activate this immutable version")
  public Result<DefinitionView> publish(@PathVariable long id) {
    return Result.success(definitionService.publish(id));
  }

  @PostMapping("/{id}/disable")
  @PreAuthorize("hasAuthority('form:definition:publish')")
  @AuditLog(module = "form", action = "definition-disable", resource = "wf_form_def")
  @Operation(
      summary = "Disable the ACTIVE version (ARCHIVED); existing instances keep their version")
  public Result<DefinitionView> disable(@PathVariable long id) {
    return Result.success(definitionService.disable(id));
  }
}
