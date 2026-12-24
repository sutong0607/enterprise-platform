package com.enterprise.platform.file.dto;

import com.enterprise.platform.file.entity.SysFileEntity;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Request/response payloads of the file center. All Long ids serialize as strings. */
public final class FileDtos {

  private FileDtos() {}

  public record FileView(
      Long id,
      String fileName,
      String originalName,
      String bucket,
      String objectKey,
      String url,
      Long fileSize,
      String contentType,
      String extension,
      String sha256,
      String storageType,
      Integer isPublic,
      String uploadStatus,
      Long createdBy,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {

    public static FileView from(SysFileEntity entity) {
      return new FileView(
          entity.getId(),
          entity.getFileName(),
          entity.getOriginalName(),
          entity.getBucket(),
          entity.getObjectKey(),
          entity.getUrl(),
          entity.getFileSize(),
          entity.getContentType(),
          entity.getExtension(),
          entity.getSha256(),
          entity.getStorageType(),
          entity.getIsPublic(),
          entity.getUploadStatus(),
          entity.getCreatedBy(),
          entity.getCreatedAt(),
          entity.getUpdatedAt());
    }
  }

  public record MultipartInitRequest(
      @NotBlank(message = "文件名不能为空") @Size(max = 255, message = "文件名不能超过 255 个字符") String fileName,
      @NotNull(message = "文件大小不能为空") @Min(value = 1, message = "文件大小必须大于 0") Long fileSize,
      String contentType,
      String sha256,
      Long chunkSize) {}

  public record DirectPresignRequest(
      @NotBlank(message = "文件名不能为空") @Size(max = 255, message = "文件名不能超过 255 个字符") String fileName,
      @NotNull(message = "文件大小不能为空") @Min(value = 1, message = "文件大小必须大于 0") Long fileSize,
      String contentType,
      String sha256) {}

  public record CompleteUploadRequest(String sha256) {}

  public record UploadedPartView(int partNumber, String etag, long size) {}

  public record MultipartInitResponse(
      boolean instant,
      FileView file,
      String uploadId,
      Long fileId,
      Long chunkSize,
      Integer totalChunks,
      List<UploadedPartView> uploadedParts) {}

  public record DirectUploadResponse(
      boolean instant,
      FileView file,
      String uploadId,
      Long fileId,
      String objectKey,
      String uploadUrl,
      String method,
      Map<String, String> headers,
      LocalDateTime expiresAt,
      long expiresInSeconds) {}

  public record UploadProgressView(
      String uploadId,
      String mode,
      Long fileId,
      String originalName,
      Long fileSize,
      String contentType,
      String extension,
      Long chunkSize,
      Integer totalChunks,
      String status,
      LocalDateTime expiresAt,
      List<UploadedPartView> uploadedParts) {}

  public record CompleteUploadResponse(FileView file, boolean duplicate) {}

  public record DownloadUrlView(String url, LocalDateTime expiresAt, long expiresInSeconds) {}

  public record ThumbnailView(
      String url, LocalDateTime expiresAt, long expiresInSeconds, int width, int height) {}

  public record FileStatsView(long activeCount, long activeSize, long trashCount, long trashSize) {}
}
