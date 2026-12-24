package com.enterprise.platform.file.storage;

import java.io.InputStream;
import java.time.Duration;
import java.util.List;

/**
 * Object-storage abstraction. Production uses {@link MinioFileStorage}; integration tests use the
 * in-memory implementation so the upload state machine is deterministic without a running MinIO.
 */
public interface FileStorage {

  /** Short storage identifier stored in {@code sys_file.storage_type} (MINIO / MEMORY). */
  String type();

  /** Create the configured bucket when missing (idempotent). */
  void ensureBucket();

  void putObject(String bucket, String objectKey, byte[] content, String contentType);

  /** Opens the object stream; callers must close it. */
  InputStream getObject(String bucket, String objectKey);

  boolean objectExists(String bucket, String objectKey);

  long objectSize(String bucket, String objectKey);

  void removeObject(String bucket, String objectKey);

  /** Pre-signed direct PUT URL for the browser/client. */
  String presignedPutUrl(String bucket, String objectKey, String contentType, Duration ttl);

  String createMultipartUpload(String bucket, String objectKey, String contentType);

  /** Uploads one part and returns the storage ETag. */
  String uploadPart(
      String bucket, String objectKey, String uploadId, int partNumber, byte[] content);

  List<StoredPart> listParts(String bucket, String objectKey, String uploadId);

  void completeMultipartUpload(
      String bucket, String objectKey, String uploadId, List<StoredPart> parts);

  void abortMultipartUpload(String bucket, String objectKey, String uploadId);

  record StoredPart(int partNumber, String etag, long size) {}
}
