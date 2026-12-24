package com.enterprise.platform.iam.tenant;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stage 14 tenant destruction endpoint. Irreversible: archives all tenant rows to
 * sys_tenant_archive then deletes them. Default tenant (1) is rejected; requires
 * system:tenant:delete (SUPER_ADMIN).
 */
@RestController
@RequestMapping("/system/tenants")
@Tag(name = "Tenant Lifecycle", description = "Tenant destruction: archive then physical purge")
public class TenantLifecycleController {

  private final TenantLifecycleService lifecycleService;

  public TenantLifecycleController(TenantLifecycleService lifecycleService) {
    this.lifecycleService = lifecycleService;
  }

  public record PurgeRequest(@Size(max = 500, message = "原因不能超过 500 个字符") String reason) {}

  @PostMapping("/{id}/purge")
  @PreAuthorize("hasAuthority('system:tenant:delete')")
  @AuditLog(module = "system", action = "tenant-purge", resource = "sys_tenant")
  @Operation(
      summary =
          "Destroy a tenant: JSON archive -> soft delete -> physical delete of all tenant rows")
  public Result<TenantPurgeResult> purge(
      @PathVariable long id, @RequestBody(required = false) PurgeRequest request) {
    if (request == null || request.reason() == null || request.reason().isBlank()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "必须填写销毁原因（reason）");
    }
    return Result.success(lifecycleService.purge(id, request.reason()));
  }
}
