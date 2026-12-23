package com.enterprise.platform.admin.test.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Stage 2 self-test update request over sys_config. */
public record ConfigUpdateRequest(
    @NotBlank(message = "configName 不能为空") @Size(max = 128, message = "configName 长度不能超过 128") String configName,
    @Size(max = 2000, message = "configValue 长度不能超过 2000") String configValue,
    @Size(max = 500, message = "remark 长度不能超过 500") String remark) {}
