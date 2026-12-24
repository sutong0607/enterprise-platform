package com.enterprise.platform.file.storage;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * In-memory storage used by the test profile ({@code platform.file.storage=memory}). It implements
 * the same state machine (multipart, parts, etags) as the MinIO adapter so integration tests cover
 * the real upload flow without an external object store. Not for production use.
 */
@Component
@ConditionalOnProperty(name = "platform.file.storage", havingValue = "memory")
public class MemoryFileStorage implements FileStorage {

  private final Map<String, StoredObject> objects = new ConcurrentHashMap<>();
  private final Map<String, MultipartUpload> uploads = new ConcurrentHashMap<>();
  private final AtomicLong uploadSequence = new AtomicLong();

  @Override
  public String type() {
    return "MEMORY";
  }

  @Override
  public void ensureBucket() {
    // no buckets in memory
  }

  @Override
  public void putObject(String bucket, String objectKey, byte[] content, String contentType) {
    objects.put(key(bucket, objectKey), new StoredObject(content.clone(), contentType));
  }

  @Override
  public InputStream getObject(String bucket, String objectKey) {
    StoredObject object = objects.get(key(bucket, objectKey));
    if (object == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文件对象不存在");
    }
    return new ByteArrayInputStream(object.content());
  }

  @Override
  public boolean objectExists(String bucket, String objectKey) {
    return objects.containsKey(key(bucket, objectKey));
  }

  @Override
  public long objectSize(String bucket, String objectKey) {
    StoredObject object = objects.get(key(bucket, objectKey));
    if (object == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文件对象不存在");
    }
    return object.content().length;
  }

  @Override
  public void removeObject(String bucket, String objectKey) {
    objects.remove(key(bucket, objectKey));
  }

  @Override
  public String presignedPutUrl(String bucket, String objectKey, String contentType, Duration ttl) {
    ensureBucket();
    return "memory://put/" + bucket + "/" + objectKey + "?expires=" + ttl.toSeconds();
  }

  @Override
  public String createMultipartUpload(String bucket, String objectKey, String contentType) {
    ensureBucket();
    String uploadId = "mem-upload-" + uploadSequence.incrementAndGet();
    uploads.put(uploadId, new MultipartUpload(bucket, objectKey));
    return uploadId;
  }

  @Override
  public String uploadPart(
      String bucket, String objectKey, String uploadId, int partNumber, byte[] content) {
    MultipartUpload upload = uploads.get(uploadId);
    if (upload == null || !upload.bucket.equals(bucket) || !upload.objectKey.equals(objectKey)) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "分片上传会话不存在");
    }
    String etag = "mem-etag-" + uploadId + "-" + partNumber;
    upload.parts.put(partNumber, new StoredPart(partNumber, etag, content.length));
    upload.data.put(partNumber, content.clone());
    return etag;
  }

  @Override
  public List<StoredPart> listParts(String bucket, String objectKey, String uploadId) {
    MultipartUpload upload = uploads.get(uploadId);
    if (upload == null) {
      return List.of();
    }
    List<StoredPart> parts = new ArrayList<>(upload.parts.values());
    parts.sort(Comparator.comparingInt(StoredPart::partNumber));
    return parts;
  }

  @Override
  public void completeMultipartUpload(
      String bucket, String objectKey, String uploadId, List<StoredPart> parts) {
    MultipartUpload upload = uploads.get(uploadId);
    if (upload == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "分片上传会话不存在");
    }
    String contentType = null;
    int total = 0;
    for (StoredPart part : parts) {
      total += (int) part.size();
    }
    byte[] merged = new byte[total];
    int offset = 0;
    for (StoredPart part :
        parts.stream().sorted(Comparator.comparingInt(StoredPart::partNumber)).toList()) {
      byte[] data = upload.data.get(part.partNumber());
      if (data == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "分片 " + part.partNumber() + " 缺失");
      }
      System.arraycopy(data, 0, merged, offset, data.length);
      offset += data.length;
    }
    objects.put(key(bucket, objectKey), new StoredObject(merged, contentType));
    uploads.remove(uploadId);
  }

  @Override
  public void abortMultipartUpload(String bucket, String objectKey, String uploadId) {
    uploads.remove(uploadId);
  }

  private String key(String bucket, String objectKey) {
    return bucket + "/" + objectKey;
  }

  private record StoredObject(byte[] content, String contentType) {}

  private static final class MultipartUpload {
    private final String bucket;
    private final String objectKey;
    private final Map<Integer, StoredPart> parts = new ConcurrentHashMap<>();
    private final Map<Integer, byte[]> data = new ConcurrentHashMap<>();

    private MultipartUpload(String bucket, String objectKey) {
      this.bucket = bucket;
      this.objectKey = objectKey;
    }
  }
}
