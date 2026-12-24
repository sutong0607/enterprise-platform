package com.enterprise.platform.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

/** Request/response payloads of the knowledge-base module (Markdown documents). */
public final class KbDtos {

  private KbDtos() {}

  public record SpaceSaveRequest(
      @NotBlank(message = "空间名称不能为空") @Size(max = 128, message = "空间名称不能超过 128 个字符") String spaceName,
      @Size(max = 500, message = "说明不能超过 500 个字符") String description,
      String visibility,
      List<Long> visibleRoles) {}

  public record SpaceView(
      Long id,
      String spaceName,
      String description,
      String visibility,
      List<Long> visibleRoles,
      Long ownerId,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record DocSaveRequest(
      @NotNull(message = "spaceId 不能为空") Long spaceId,
      Long parentId,
      @NotBlank(message = "文档名称不能为空") @Size(max = 255, message = "文档名称不能超过 255 个字符") String docName,
      String docType,
      @Size(max = 200000, message = "正文不能超过 200000 个字符") String content,
      String visibility,
      List<Long> visibleRoles,
      Integer sortNo) {}

  public record DocUpdateRequest(
      Long parentId,
      @NotBlank(message = "文档名称不能为空") @Size(max = 255, message = "文档名称不能超过 255 个字符") String docName,
      @Size(max = 200000, message = "正文不能超过 200000 个字符") String content,
      String visibility,
      List<Long> visibleRoles,
      Integer sortNo) {}

  public record PublishRequest(@Size(max = 500, message = "备注不能超过 500 个字符") String remark) {}

  public record RollbackRequest(@Size(max = 500, message = "备注不能超过 500 个字符") String remark) {}

  public record DocView(
      Long id,
      Long spaceId,
      Long parentId,
      String docName,
      String docType,
      String content,
      String visibility,
      List<Long> visibleRoles,
      String status,
      int currentVersion,
      int publishedVersion,
      int sortNo,
      Long createdBy,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record VersionView(
      Long id,
      Long docId,
      int versionNo,
      String docName,
      String content,
      String remark,
      Long createdBy,
      LocalDateTime createdAt) {}
}
