package com.enterprise.platform.form.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** Request/response payloads of the Stage 9 form engine. */
public final class FormDtos {

  private FormDtos() {}

  public record DefinitionView(
      Long id,
      String formKey,
      String formName,
      Integer formVersion,
      String status,
      Object schema,
      Object layout,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record DefinitionSaveRequest(
      @NotBlank(message = "formKey 不能为空") @Pattern(regexp = "^[A-Za-z0-9_-]{1,64}$", message = "formKey 只能包含字母、数字、下划线和中划线（1~64 位）") String formKey,
      @NotBlank(message = "formName 不能为空") @Size(max = 128, message = "formName 不能超过 128 个字符") String formName,
      @NotNull(message = "schema 不能为空") Object schema,
      Object layout,
      @Size(max = 500, message = "remark 不能超过 500 个字符") String remark) {}

  public record InstanceView(
      Long id,
      String formKey,
      String formName,
      Integer formVersion,
      String businessKey,
      String status,
      Long wfInstanceId,
      Object data,
      Long createdBy,
      String createdByName,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record InstanceDetailView(InstanceView instance, Object schema, Object layout) {}
}
