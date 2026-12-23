package com.enterprise.platform.admin.test;

import com.enterprise.platform.admin.test.DataScopeDemoDtos.CreateRequest;
import com.enterprise.platform.admin.test.DataScopeDemoDtos.CustomerView;
import com.enterprise.platform.admin.test.DataScopeDemoDtos.UpdateRequest;
import com.enterprise.platform.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Dev/test-only data-scope demo. Deliberately uses only isAuthenticated so a role with no
 * permission assignment can still demonstrate the minimum SELF data scope.
 */
@RestController
@RequestMapping("/test/data-scope/customers")
@ConditionalOnProperty(prefix = "platform.test", name = "enabled", havingValue = "true")
@Tag(name = "Data Scope Demo", description = "Role data-scope demonstration over crm_customer")
public class DataScopeDemoController {

  private final DataScopeDemoService service;

  public DataScopeDemoController(DataScopeDemoService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("isAuthenticated()")
  @Operation(
      summary = "List crm_customer rows visible under the current user's effective role data scope")
  public Result<List<CustomerView>> list() {
    return Result.success(service.list());
  }

  @GetMapping("/{id}")
  @PreAuthorize("isAuthenticated()")
  public Result<CustomerView> get(@PathVariable long id) {
    return Result.success(service.get(id));
  }

  @PostMapping
  @PreAuthorize("isAuthenticated()")
  @Operation(summary = "Insert a demo customer; created_by is filled from the authenticated user")
  public Result<CustomerView> create(@Valid @RequestBody CreateRequest request) {
    return Result.success(service.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("isAuthenticated()")
  @Operation(summary = "Update only when the row is visible under the current data scope")
  public Result<CustomerView> update(
      @PathVariable long id, @Valid @RequestBody UpdateRequest request) {
    return Result.success(service.update(id, request));
  }
}
