package com.enterprise.platform.iam.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** Request/response DTOs for dictionary type and dictionary data administration. */
public final class DictDtos {

  private DictDtos() {}

  public record DictTypeView(
      Long id,
      String dictName,
      String dictType,
      Integer status,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record DictDataView(
      Long id,
      String dictType,
      String dictLabel,
      String dictValue,
      String cssClass,
      String listClass,
      Integer isDefault,
      Integer sortNo,
      Integer status,
      String remark,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record TypeSaveRequest(
      @NotBlank(message = "dictName 不能为空") @Size(max = 128, message = "dictName 长度不能超过 128") String dictName,
      @NotBlank(message = "dictType 不能为空") @Size(max = 100, message = "dictType 长度不能超过 100") @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]*", message = "dictType 只能包含字母、数字、下划线且以字母开头") String dictType,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark) {}

  public record DataSaveRequest(
      @NotBlank(message = "dictType 不能为空") @Size(max = 100, message = "dictType 长度不能超过 100") String dictType,
      @NotBlank(message = "dictLabel 不能为空") @Size(max = 128, message = "dictLabel 长度不能超过 128") String dictLabel,
      @NotBlank(message = "dictValue 不能为空") @Size(max = 128, message = "dictValue 长度不能超过 128") String dictValue,
      @Size(max = 64, message = "cssClass 长度不能超过 64") String cssClass,
      @Size(max = 64, message = "listClass 长度不能超过 64") String listClass,
      @Min(value = 0, message = "isDefault 只能为 0 或 1") @Max(value = 1, message = "isDefault 只能为 0 或 1") Integer isDefault,
      @Min(value = 0, message = "sortNo 不能为负数") Integer sortNo,
      @Min(value = 0, message = "status 只能为 0 或 1") @Max(value = 1, message = "status 只能为 0 或 1") Integer status,
      @Size(max = 500, message = "remark 长度不能超过 500") String remark) {}
}
