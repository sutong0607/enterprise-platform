package com.enterprise.platform.file.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.file.config.FileProperties;
import com.enterprise.platform.file.dto.FileDtos.CompleteUploadRequest;
import com.enterprise.platform.file.dto.FileDtos.CompleteUploadResponse;
import com.enterprise.platform.file.dto.FileDtos.DirectPresignRequest;
import com.enterprise.platform.file.dto.FileDtos.DirectUploadResponse;
import com.enterprise.platform.file.dto.FileDtos.FileView;
import com.enterprise.platform.file.dto.FileDtos.MultipartInitRequest;
import com.enterprise.platform.file.dto.FileDtos.MultipartInitResponse;
import com.enterprise.platform.file.dto.FileDtos.UploadProgressView;
import com.enterprise.platform.file.dto.FileDtos.UploadedPartView;
import com.enterprise.platform.file.entity.SysFileEntity;
import com.enterprise.platform.file.entity.SysFileUploadEntity;
import com.enterprise.platform.file.mapper.SysFileMapper;
import com.enterprise.platform.file.mapper.SysFileUploadMapper;
import com.enterprise.platform.file.storage.FileStorage;
import com.enterprise.platform.file.storage.FileStorage.StoredPart;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Upload state machine: pre-signed direct upload, multipart init/part/list/complete, sha dedupe.
 */
@Service
public class FileUploadService {

  private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
  private static final long MB = 1024L * 1024L;

  private final FileProperties properties;
  private final FileStorage storage;
  private final SysFileMapper fileMapper;
  private final SysFileUploadMapper uploadMapper;

  public FileUploadService(
      FileProperties properties,
      FileStorage storage,
      SysFileMapper fileMapper,
      SysFileUploadMapper uploadMapper) {
    this.properties = properties;
    this.storage = storage;
    this.fileMapper = fileMapper;
    this.uploadMapper = uploadMapper;
  }

  // ------------------------------------------------------------------ multipart

  public MultipartInitResponse initMultipart(MultipartInitRequest request) {
    Validated v =
        validate(
            request.fileName(),
            request.fileSize(),
            request.contentType(),
            request.sha256(),
            request.chunkSize());
    long tenantId = tenantId();
    long userId = userId();
    FileView existing = findInstant(v.sha256());
    if (existing != null) {
      return new MultipartInitResponse(
          true, existing, null, existing.id(), v.chunkSize(), v.totalChunks(), List.of());
    }
    SysFileEntity file = newFile(v, tenantId);
    fileMapper.insert(file);
    SysFileUploadEntity upload = new SysFileUploadEntity();
    upload.setTenantId(tenantId);
    upload.setUploadId(UUID.randomUUID().toString().replace("-", ""));
    upload.setMode("MULTIPART");
    upload.setFileId(file.getId());
    upload.setBucket(file.getBucket());
    upload.setObjectKey(file.getObjectKey());
    upload.setOriginalName(v.fileName());
    upload.setFileSize(v.size());
    upload.setContentType(v.contentType());
    upload.setExtension(v.extension());
    upload.setChunkSize(v.chunkSize());
    upload.setTotalChunks(v.totalChunks());
    upload.setSha256(v.sha256());
    upload.setStatus("UPLOADING");
    upload.setExpiresAt(LocalDateTime.now().plusSeconds(properties.sessionSeconds()));
    String storageUploadId =
        storage.createMultipartUpload(file.getBucket(), file.getObjectKey(), v.contentType());
    upload.setStorageUploadId(storageUploadId);
    uploadMapper.insert(upload);
    return new MultipartInitResponse(
        false, null, upload.getUploadId(), file.getId(), v.chunkSize(), v.totalChunks(), List.of());
  }

  public UploadProgressView progress(String uploadId) {
    SysFileUploadEntity upload = requireOwnedUpload(uploadId);
    expireIfNeeded(upload);
    List<UploadedPartView> parts = uploadedParts(upload);
    return new UploadProgressView(
        upload.getUploadId(),
        upload.getMode(),
        upload.getFileId(),
        upload.getOriginalName(),
        upload.getFileSize(),
        upload.getContentType(),
        upload.getExtension(),
        upload.getChunkSize(),
        upload.getTotalChunks(),
        upload.getStatus(),
        upload.getExpiresAt(),
        parts);
  }

  public UploadedPartView uploadPart(String uploadId, int partNumber, byte[] data) {
    SysFileUploadEntity upload = requireOwnedUpload(uploadId);
    requireActive(upload);
    if (!"MULTIPART".equals(upload.getMode())) {
      throw param("直传会话不支持分片上传");
    }
    int totalChunks = upload.getTotalChunks();
    if (partNumber < 1 || partNumber > totalChunks) {
      throw param("分片序号越界，有效范围 1~" + totalChunks);
    }
    long expected = expectedPartSize(upload, partNumber);
    int actual = data == null ? 0 : data.length;
    if (actual != expected) {
      throw param("分片大小不正确，期望 " + expected + " 字节，实际 " + actual + " 字节");
    }
    String etag =
        storage.uploadPart(
            upload.getBucket(),
            upload.getObjectKey(),
            upload.getStorageUploadId(),
            partNumber,
            data);
    return new UploadedPartView(partNumber, etag, actual);
  }

  public CompleteUploadResponse complete(String uploadId, CompleteUploadRequest request) {
    SysFileUploadEntity upload = requireOwnedUpload(uploadId);
    if ("COMPLETED".equals(upload.getStatus())) {
      SysFileEntity done = fileMapper.selectById(upload.getFileId());
      if (done == null) {
        throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在或已被删除");
      }
      return new CompleteUploadResponse(FileView.from(done), false);
    }
    requireActive(upload);
    if ("MULTIPART".equals(upload.getMode())) {
      completeMultipartStorage(upload);
    }
    if (!storage.objectExists(upload.getBucket(), upload.getObjectKey())) {
      throw param("对象尚未上传完成，请确认已上传全部数据");
    }
    long actualSize = storage.objectSize(upload.getBucket(), upload.getObjectKey());
    if (actualSize != upload.getFileSize()) {
      throw param("文件大小与初始化时声明的不一致，期望 " + upload.getFileSize() + " 字节，实际 " + actualSize + " 字节");
    }
    String actualSha = sha256(upload.getBucket(), upload.getObjectKey());
    String declared = trimToNull(request == null ? null : request.sha256());
    if (declared == null) {
      declared = upload.getSha256();
    }
    if (declared != null && !declared.equalsIgnoreCase(actualSha)) {
      failUpload(upload, "SHA-256 与文件内容不一致");
      throw param("SHA-256 与文件内容不一致");
    }
    SysFileEntity file = fileMapper.selectById(upload.getFileId());
    if (file == null || !Objects.equals(file.getTenantId(), upload.getTenantId())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文件记录不存在");
    }
    SysFileEntity duplicate =
        fileMapper.findDuplicate(upload.getTenantId(), actualSha, file.getId());
    if (duplicate != null
        && storage.objectExists(duplicate.getBucket(), duplicate.getObjectKey())) {
      // Concurrent dedupe: keep the earlier record, drop the freshly uploaded duplicate object.
      storage.removeObject(upload.getBucket(), upload.getObjectKey());
      file.setSha256(actualSha);
      file.setUploadStatus("DUPLICATE");
      fileMapper.updateById(file);
      upload.setStatus("COMPLETED");
      upload.setFileId(duplicate.getId());
      upload.setSha256(actualSha);
      uploadMapper.updateById(upload);
      return new CompleteUploadResponse(FileView.from(duplicate), true);
    }
    file.setSha256(actualSha);
    file.setFileSize(actualSize);
    file.setUploadStatus("SUCCESS");
    fileMapper.updateById(file);
    upload.setStatus("COMPLETED");
    upload.setSha256(actualSha);
    uploadMapper.updateById(upload);
    return new CompleteUploadResponse(FileView.from(file), false);
  }

  public void abort(String uploadId) {
    SysFileUploadEntity upload = requireOwnedUpload(uploadId);
    if ("COMPLETED".equals(upload.getStatus())) {
      throw param("上传会话已完成，无法取消");
    }
    if (!"ABORTED".equals(upload.getStatus()) && upload.getStorageUploadId() != null) {
      storage.abortMultipartUpload(
          upload.getBucket(), upload.getObjectKey(), upload.getStorageUploadId());
    }
    upload.setStatus("ABORTED");
    uploadMapper.updateById(upload);
    SysFileEntity file = fileMapper.selectById(upload.getFileId());
    if (file != null && !"SUCCESS".equals(file.getUploadStatus())) {
      file.setUploadStatus("ABORTED");
      fileMapper.updateById(file);
    }
  }

  // ------------------------------------------------------------------ direct presign

  public DirectUploadResponse presignDirect(DirectPresignRequest request) {
    Validated v =
        validate(
            request.fileName(), request.fileSize(), request.contentType(), request.sha256(), null);
    long tenantId = tenantId();
    FileView existing = findInstant(v.sha256());
    if (existing != null) {
      return new DirectUploadResponse(
          true, existing, null, existing.id(), null, null, "PUT", null, null, 0);
    }
    SysFileEntity file = newFile(v, tenantId);
    fileMapper.insert(file);
    SysFileUploadEntity upload = new SysFileUploadEntity();
    upload.setTenantId(tenantId);
    upload.setUploadId(UUID.randomUUID().toString().replace("-", ""));
    upload.setMode("DIRECT");
    upload.setFileId(file.getId());
    upload.setBucket(file.getBucket());
    upload.setObjectKey(file.getObjectKey());
    upload.setOriginalName(v.fileName());
    upload.setFileSize(v.size());
    upload.setContentType(v.contentType());
    upload.setExtension(v.extension());
    upload.setChunkSize(0L);
    upload.setTotalChunks(0);
    upload.setSha256(v.sha256());
    upload.setStatus("UPLOADING");
    upload.setExpiresAt(LocalDateTime.now().plusSeconds(properties.sessionSeconds()));
    uploadMapper.insert(upload);
    long ttlSeconds = Math.max(1, properties.uploadUrlSeconds());
    String url =
        storage.presignedPutUrl(
            file.getBucket(), file.getObjectKey(), v.contentType(), Duration.ofSeconds(ttlSeconds));
    Map<String, String> headers = new LinkedHashMap<>();
    headers.put("Content-Type", v.contentType());
    return new DirectUploadResponse(
        false,
        null,
        upload.getUploadId(),
        file.getId(),
        file.getObjectKey(),
        url,
        "PUT",
        headers,
        LocalDateTime.now().plusSeconds(ttlSeconds),
        ttlSeconds);
  }

  // ------------------------------------------------------------------ helpers

  private void completeMultipartStorage(SysFileUploadEntity upload) {
    List<StoredPart> parts =
        storage.listParts(upload.getBucket(), upload.getObjectKey(), upload.getStorageUploadId());
    Map<Integer, StoredPart> byNumber =
        parts.stream().collect(Collectors.toMap(StoredPart::partNumber, p -> p, (a, b) -> b));
    Set<Integer> missing =
        java.util.stream.IntStream.rangeClosed(1, upload.getTotalChunks())
            .boxed()
            .filter(n -> !byNumber.containsKey(n))
            .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    if (!missing.isEmpty()) {
      throw param("分片不完整，缺少分片：" + missing);
    }
    for (int n = 1; n <= upload.getTotalChunks(); n++) {
      long expected = expectedPartSize(upload, n);
      if (byNumber.get(n).size() != expected) {
        throw param("分片 " + n + " 大小不正确，期望 " + expected + " 字节");
      }
    }
    storage.completeMultipartUpload(
        upload.getBucket(), upload.getObjectKey(), upload.getStorageUploadId(), parts);
  }

  private List<UploadedPartView> uploadedParts(SysFileUploadEntity upload) {
    if (!"MULTIPART".equals(upload.getMode())
        || upload.getStorageUploadId() == null
        || "ABORTED".equals(upload.getStatus())
        || "COMPLETED".equals(upload.getStatus())) {
      if ("COMPLETED".equals(upload.getStatus())) {
        return List.of();
      }
      return List.of();
    }
    return storage
        .listParts(upload.getBucket(), upload.getObjectKey(), upload.getStorageUploadId())
        .stream()
        .map(p -> new UploadedPartView(p.partNumber(), p.etag(), p.size()))
        .toList();
  }

  private void expireIfNeeded(SysFileUploadEntity upload) {
    if ("UPLOADING".equals(upload.getStatus())
        && upload.getExpiresAt() != null
        && upload.getExpiresAt().isBefore(LocalDateTime.now())) {
      upload.setStatus("EXPIRED");
      uploadMapper.updateById(upload);
    }
  }

  private void requireActive(SysFileUploadEntity upload) {
    expireIfNeeded(upload);
    if ("EXPIRED".equals(upload.getStatus())) {
      throw param("上传会话已过期，请重新初始化上传");
    }
    if (!"UPLOADING".equals(upload.getStatus())) {
      throw param("上传会话状态不可用：" + upload.getStatus());
    }
  }

  private void failUpload(SysFileUploadEntity upload, String message) {
    upload.setStatus("FAILED");
    uploadMapper.updateById(upload);
    SysFileEntity file = fileMapper.selectById(upload.getFileId());
    if (file != null) {
      file.setUploadStatus("FAILED");
      fileMapper.updateById(file);
    }
    try {
      if (upload.getMode().equals("MULTIPART") && upload.getStorageUploadId() != null) {
        storage.abortMultipartUpload(
            upload.getBucket(), upload.getObjectKey(), upload.getStorageUploadId());
      } else {
        storage.removeObject(upload.getBucket(), upload.getObjectKey());
      }
    } catch (RuntimeException ignored) {
      // best effort cleanup
    }
  }

  private long expectedPartSize(SysFileUploadEntity upload, int partNumber) {
    long chunk = upload.getChunkSize();
    return Math.min(chunk, upload.getFileSize() - (long) (partNumber - 1) * chunk);
  }

  private SysFileUploadEntity requireOwnedUpload(String uploadId) {
    QueryWrapper<SysFileUploadEntity> wrapper =
        new QueryWrapper<SysFileUploadEntity>()
            .eq("upload_id", uploadId)
            .eq("tenant_id", tenantId());
    SysFileUploadEntity upload = uploadMapper.selectOne(wrapper);
    if (upload == null || !Objects.equals(upload.getCreatedBy(), userId())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "上传会话不存在或无权访问");
    }
    return upload;
  }

  private FileView findInstant(String sha256) {
    if (sha256 == null) {
      return null;
    }
    SysFileEntity duplicate = fileMapper.findDuplicate(tenantId(), sha256, 0L);
    if (duplicate == null
        || !storage.objectExists(duplicate.getBucket(), duplicate.getObjectKey())) {
      return null;
    }
    return FileView.from(duplicate);
  }

  private SysFileEntity newFile(Validated v, long tenantId) {
    SysFileEntity file = new SysFileEntity();
    file.setTenantId(tenantId);
    String id = UUID.randomUUID().toString().replace("-", "");
    file.setFileName(id + "." + v.extension());
    file.setOriginalName(v.fileName());
    file.setBucket(properties.minio().bucket());
    file.setObjectKey("files/" + LocalDate.now().format(DAY) + "/" + id + "." + v.extension());
    file.setFileSize(v.size());
    file.setContentType(v.contentType());
    file.setExtension(v.extension());
    file.setSha256(v.sha256());
    file.setStorageType(storage.type());
    file.setIsPublic(0);
    file.setUploadStatus("UPLOADING");
    return file;
  }

  private String sha256(String bucket, String objectKey) {
    try (InputStream in = storage.getObject(bucket, objectKey)) {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] buffer = new byte[8192];
      int read;
      while ((read = in.read(buffer)) != -1) {
        digest.update(buffer, 0, read);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (IOException ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "读取上传文件失败");
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException(ex);
    }
  }

  private Validated validate(
      String rawName, Long rawSize, String rawContentType, String rawSha, Long rawChunkSize) {
    String name = rawName == null ? "" : rawName.trim();
    int lastSlash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
    if (lastSlash >= 0) {
      name = name.substring(lastSlash + 1).trim();
    }
    if (name.isEmpty()) {
      throw param("文件名不能为空");
    }
    if (name.length() > 255) {
      throw param("文件名不能超过 255 个字符");
    }
    if (name.chars().anyMatch(c -> c < 32)) {
      throw param("文件名包含非法字符");
    }
    int dot = name.lastIndexOf('.');
    if (dot <= 0 || dot == name.length() - 1) {
      throw param("无法识别文件类型，文件名必须包含扩展名");
    }
    String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
    if (!properties.allowedExtensions().stream().anyMatch(e -> e.equalsIgnoreCase(extension))) {
      throw param("不支持的文件类型：." + extension);
    }
    long size = rawSize == null ? 0L : rawSize;
    if (size <= 0) {
      throw param("文件大小必须大于 0");
    }
    if (size > properties.maxSize()) {
      throw param("文件大小超过上限：最大 " + (properties.maxSize() / MB) + " MB");
    }
    String contentType = trimToNull(rawContentType);
    if (contentType == null) {
      contentType = "application/octet-stream";
    } else {
      int semicolon = contentType.indexOf(';');
      if (semicolon >= 0) {
        contentType = contentType.substring(0, semicolon).trim();
      }
      contentType = contentType.toLowerCase(Locale.ROOT);
    }
    boolean allowedContentType = false;
    for (String candidate : properties.allowedContentTypes()) {
      if (candidate.equalsIgnoreCase(contentType)) {
        allowedContentType = true;
        break;
      }
    }
    if (!allowedContentType) {
      throw param("不支持的文件类型（Content-Type）：" + contentType);
    }
    String sha = trimToNull(rawSha);
    if (sha != null) {
      if (!sha.matches("^[0-9a-fA-F]{64}$")) {
        throw param("sha256 格式不正确，必须为 64 位十六进制");
      }
      sha = sha.toLowerCase(Locale.ROOT);
    }
    long chunkSize = rawChunkSize == null ? properties.chunkSize() : rawChunkSize;
    if (chunkSize < properties.minChunkSize() || chunkSize > properties.maxChunkSize()) {
      throw param(
          "分片大小必须在 "
              + humanSize(properties.minChunkSize())
              + "~"
              + humanSize(properties.maxChunkSize())
              + " 之间");
    }
    long totalChunks = (size + chunkSize - 1) / chunkSize;
    if (totalChunks > properties.maxChunks()) {
      throw param("分片数量超过上限：" + properties.maxChunks());
    }
    return new Validated(name, size, contentType, extension, sha, chunkSize, (int) totalChunks);
  }

  private String humanSize(long bytes) {
    if (bytes % MB == 0) {
      return (bytes / MB) + "MB";
    }
    return bytes + "B";
  }

  private BusinessException param(String message) {
    return new BusinessException(ErrorCode.PARAM_ERROR, message);
  }

  private String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }

  private long userId() {
    CurrentUser user = TenantContext.get();
    if (user == null) {
      throw new UnauthenticatedException();
    }
    return user.userId();
  }

  private record Validated(
      String fileName,
      long size,
      String contentType,
      String extension,
      String sha256,
      long chunkSize,
      int totalChunks) {}
}
