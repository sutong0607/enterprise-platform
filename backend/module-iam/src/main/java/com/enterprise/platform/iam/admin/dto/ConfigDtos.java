package com.enterprise.platform.iam.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** Request/response DTOs for sys_config administration. */
public final class ConfigDtos {

  private ConfigDtos() {}

  public record ConfigView(
      Long id,
      String configKey,
      String configValue,
      String configName,
      Integer isSystem,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record SaveRequest(
      @NotBlank(message = "configKey 不能为空") @Size(max = 128, message = "configKey 长度不能超过 128") @Pattern(regexp = "[A-Za-z0-9_.:\\-]+", message = "configKey 只能包含字母、数字、下划线、点、冒号或短横线") String configKey,
      @NotBlank(message = "configName 不能为空") @Size(max = 128, message = "configName 长度不能超过 128") String configName,
      @Size(max = 2000, message = "configValue 长度不能超过 2000") String configValue,
      @Min(value = 0, message = "isSystem 只能为 0 或 1") @Max(value = 1, message = "isSystem 只能为 0 或 1") Integer isSystem,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark) {}
}
