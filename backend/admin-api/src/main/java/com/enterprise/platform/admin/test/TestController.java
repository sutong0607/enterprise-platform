package com.enterprise.platform.admin.test;

import com.enterprise.platform.admin.test.dto.ConfigCreateRequest;
import com.enterprise.platform.admin.test.dto.ConfigUpdateRequest;
import com.enterprise.platform.admin.test.dto.SerializationSample;
import com.enterprise.platform.admin.test.dto.ValidationSampleRequest;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.ForbiddenException;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.web.TraceContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dev/test-only entry points used to verify the Stage 2 common infrastructure. */
@RestController
@RequestMapping("/test")
@Tag(name = "Stage 2 Self-Test", description = "Dev/test-only infrastructure self-test endpoints")
@ConditionalOnProperty(prefix = "platform.test", name = "enabled", havingValue = "true")
public class TestController {

  private static final Logger log = LoggerFactory.getLogger(TestController.class);

  private final TestConfigMapper configMapper;

  public TestController(TestConfigMapper configMapper) {
    this.configMapper = configMapper;
  }

  @GetMapping("/errors/business")
  @Operation(summary = "Throw a BusinessException")
  public Result<Void> businessError() {
    throw new BusinessException(ErrorCode.BUSINESS_ERROR, "测试业务异常");
  }

  @GetMapping("/errors/unauthorized")
  @Operation(summary = "Throw an UnauthenticatedException")
  public Result<Void> unauthorized() {
    throw new UnauthenticatedException("测试未认证异常");
  }

  @GetMapping("/errors/forbidden")
  @Operation(summary = "Throw a ForbiddenException")
  public Result<Void> forbidden() {
    throw new ForbiddenException("测试无权限异常");
  }

  @GetMapping("/errors/unknown")
  @Operation(summary = "Throw an unexpected exception with a secret internal message")
  public Result<Void> unknownError() {
    throw new IllegalStateException("内部秘密：不应出现在响应中");
  }

  @GetMapping("/security/forbidden")
  @PreAuthorize("hasAuthority('stage3:never:granted')")
  @Operation(summary = "Require an authority the admin test user does not have")
  public Result<Void> forbiddenByMethodSecurity() {
    return Result.success();
  }

  @PostMapping("/validation")
  @Operation(summary = "Validate a body with Jakarta Validation")
  public Result<ValidationSampleRequest> validate(
      @Valid @RequestBody ValidationSampleRequest request) {
    return Result.success(request);
  }

  @GetMapping("/trace")
  @Operation(summary = "Return the current trace id")
  public Result<Map<String, String>> trace() {
    String traceId = TraceContext.currentTraceId();
    log.info("stage2 trace probe traceId={}", traceId);
    return Result.success(Map.of("traceId", traceId));
  }

  @GetMapping("/serialization")
  @Operation(summary = "Show Long-to-String and date-time JSON serialization")
  public Result<SerializationSample> serialization() {
    return Result.success(
        new SerializationSample(
            9007199254740993L, LocalDateTime.of(2026, 12, 23, 22, 0, 0, 123_000_000)));
  }

  @PostMapping("/crud/configs")
  @AuditLog(module = "test", action = "config-create", resource = "test-config")
  @Operation(summary = "Create a sys_config test row (tenant and audit fields are auto-filled)")
  public Result<TestConfigEntity> create(@Valid @RequestBody ConfigCreateRequest request) {
    TestConfigEntity entity = new TestConfigEntity();
    entity.setConfigKey(request.configKey());
    entity.setConfigName(request.configName());
    entity.setConfigValue(request.configValue());
    entity.setIsSystem(0);
    entity.setRemark(request.remark());
    configMapper.insert(entity);
    return Result.success(configMapper.selectById(entity.getId()));
  }

  @GetMapping("/crud/configs")
  @Operation(summary = "List sys_config rows for the current TenantContext")
  public Result<List<TestConfigEntity>> list() {
    return Result.success(configMapper.selectList(null));
  }

  @GetMapping("/crud/configs/{id}")
  @Operation(summary = "Get one sys_config row for the current TenantContext")
  public Result<TestConfigEntity> get(@PathVariable Long id) {
    TestConfigEntity entity = configMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "测试配置不存在");
    }
    return Result.success(entity);
  }

  @PutMapping("/crud/configs/{id}")
  @AuditLog(module = "test", action = "config-update", resource = "test-config")
  @Operation(summary = "Update a sys_config test row")
  public Result<TestConfigEntity> update(
      @PathVariable Long id, @Valid @RequestBody ConfigUpdateRequest request) {
    TestConfigEntity entity = configMapper.selectById(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "测试配置不存在");
    }
    entity.setConfigName(request.configName());
    entity.setConfigValue(request.configValue());
    entity.setRemark(request.remark());
    if (configMapper.updateById(entity) == 0) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "测试配置已被修改");
    }
    return Result.success(configMapper.selectById(id));
  }

  @DeleteMapping("/crud/configs/{id}")
  @AuditLog(module = "test", action = "config-delete", resource = "test-config")
  @Operation(summary = "Logically delete a sys_config test row")
  public Result<Void> delete(@PathVariable Long id) {
    if (configMapper.deleteById(id) == 0) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "测试配置不存在");
    }
    return Result.success();
  }
}
