package com.enterprise.platform.admin.test.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Stage 2 self-test DTO with field-level validation messages. */
public record ValidationSampleRequest(
    @NotBlank(message = "name 不能为空") @Size(min = 2, max = 20, message = "name 长度需在 2-20 之间") String name,
    @NotNull(message = "age 不能为空") @Min(value = 1, message = "age 必须大于等于 1") @Max(value = 150, message = "age 不能超过 150") Integer age,
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "mobile 格式不正确") String mobile) {}
