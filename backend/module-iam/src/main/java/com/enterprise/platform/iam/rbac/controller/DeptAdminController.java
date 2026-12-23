package com.enterprise.platform.iam.rbac.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.iam.rbac.dto.DeptDtos.DeptNode;
import com.enterprise.platform.iam.rbac.dto.DeptDtos.SaveRequest;
import com.enterprise.platform.iam.rbac.dto.DeptDtos.UpdateRequest;
import com.enterprise.platform.iam.rbac.service.DeptAdminService;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/depts")
@Tag(name = "Organization", description = "Department tree and materialized path management")
public class DeptAdminController {

  private final DeptAdminService deptAdminService;

  public DeptAdminController(DeptAdminService deptAdminService) {
    this.deptAdminService = deptAdminService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('system:dept:list')")
  @Operation(summary = "Department tree (including materialized path and child nodes)")
  public Result<List<DeptNode>> tree() {
    return Result.success(deptAdminService.tree());
  }

  @PostMapping
  @PreAuthorize("hasAuthority('system:dept:create')")
  @Operation(summary = "Create a department; path is generated from parent path and id")
  public Result<DeptNode> create(@Valid @RequestBody SaveRequest request) {
    return Result.success(deptAdminService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('system:dept:update')")
  @Operation(summary = "Update a department; moving it updates its descendant paths")
  public Result<DeptNode> update(@PathVariable long id, @Valid @RequestBody UpdateRequest request) {
    return Result.success(deptAdminService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('system:dept:delete')")
  @Operation(summary = "Delete a leaf department that has no users")
  public Result<Void> delete(@PathVariable long id) {
    deptAdminService.delete(id);
    return Result.success();
  }
}
