package com.enterprise.platform.file.storage;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.file.config.FileProperties;
import io.minio.AbortMultipartUploadArgs;
import io.minio.BucketExistsArgs;
import io.minio.CompleteMultipartUploadArgs;
import io.minio.CreateMultipartUploadArgs;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.Http;
import io.minio.ListPartsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioAsyncClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.UploadPartArgs;
import io.minio.errors.MinioException;
import io.minio.messages.Part;
import jakarta.annotation.PostConstruct;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * MinIO/S3-compatible storage backed by the official MinIO Java SDK. Bucket creation is idempotent
 * and attempted at startup; every presign/multipart entry point ensures the bucket.
 */
@Component
@ConditionalOnProperty(name = "platform.file.storage", havingValue = "minio", matchIfMissing = true)
public class MinioFileStorage implements FileStorage {

  private static final Logger log = LoggerFactory.getLogger(MinioFileStorage.class);

  private final FileProperties properties;
  private final MinioAsyncClient client;

  public MinioFileStorage(FileProperties properties) {
    this.properties = properties;
    FileProperties.Minio minio = properties.minio();
    if (minio == null
        || minio.endpoint() == null
        || minio.endpoint().isBlank()
        || minio.accessKey() == null
        || minio.accessKey().isBlank()
        || minio.secretKey() == null
        || minio.secretKey().isBlank()) {
      throw new IllegalStateException(
          "platform.file.minio.endpoint/access-key/secret-key must be configured (MINIO_*)");
    }
    this.client =
        MinioAsyncClient.builder()
            .endpoint(minio.endpoint())
            .credentials(minio.accessKey(), minio.secretKey())
            .region(minio.region() == null ? "us-east-1" : minio.region())
            .build();
  }

  @PostConstruct
  void initializeBucket() {
    try {
      ensureBucket();
      log.info("File storage bucket ready: {}", properties.minio().bucket());
    } catch (RuntimeException ex) {
      log.warn("File storage bucket initialization failed; will retry lazily: {}", ex.getMessage());
    }
  }

  @Override
  public String type() {
    return "MINIO";
  }

  @Override
  public void ensureBucket() {
    String bucket = properties.minio().bucket();
    try {
      boolean exists =
          await(client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()));
      if (!exists) {
        await(client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build()));
        log.info("Created object-storage bucket {}", bucket);
      }
    } catch (RuntimeException ex) {
      throw new BusinessException(ErrorCode.SYSTEM_ERROR, "对象存储桶初始化失败：" + ex.getMessage());
    }
  }

  @Override
  public void putObject(String bucket, String objectKey, byte[] content, String contentType) {
    try {
      await(
          client.putObject(
              PutObjectArgs.builder().bucket(bucket).object(objectKey).stream(
                      new ByteArrayInputStream(content), (long) content.length, -1L)
                  .contentType(contentType)
                  .build()));
    } catch (RuntimeException ex) {
      throw storageError("写入对象失败", ex);
    }
  }

  @Override
  public InputStream getObject(String bucket, String objectKey) {
    try {
      return await(
          client.getObject(GetObjectArgs.builder().bucket(bucket).object(objectKey).build()));
    } catch (RuntimeException ex) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文件对象不存在或读取失败");
    }
  }

  @Override
  public boolean objectExists(String bucket, String objectKey) {
    try {
      await(client.statObject(StatObjectArgs.builder().bucket(bucket).object(objectKey).build()));
      return true;
    } catch (RuntimeException ex) {
      return false;
    }
  }

  @Override
  public long objectSize(String bucket, String objectKey) {
    try {
      return await(
              client.statObject(StatObjectArgs.builder().bucket(bucket).object(objectKey).build()))
          .size();
    } catch (RuntimeException ex) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文件对象不存在");
    }
  }

  @Override
  public void removeObject(String bucket, String objectKey) {
    try {
      await(
          client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build()));
    } catch (RuntimeException ex) {
      throw storageError("删除对象失败", ex);
    }
  }

  @Override
  public String presignedPutUrl(String bucket, String objectKey, String contentType, Duration ttl) {
    ensureBucket();
    try {
      return client.getPresignedObjectUrl(
          GetPresignedObjectUrlArgs.builder()
              .method(Http.Method.PUT)
              .bucket(bucket)
              .object(objectKey)
              .expiry((int) Math.max(1, ttl.toSeconds()), TimeUnit.SECONDS)
              .build());
    } catch (MinioException ex) {
      throw storageError("生成预签名上传地址失败", ex);
    }
  }

  @Override
  public String createMultipartUpload(String bucket, String objectKey, String contentType) {
    ensureBucket();
    try {
      return await(
              client.createMultipartUpload(
                  CreateMultipartUploadArgs.builder()
                      .bucket(bucket)
                      .object(objectKey)
                      .headers(new Http.Headers(java.util.Map.of("Content-Type", contentType)))
                      .build()))
          .result()
          .uploadId();
    } catch (RuntimeException ex) {
      throw storageError("初始化分片上传失败", ex);
    }
  }

  @Override
  public String uploadPart(
      String bucket, String objectKey, String uploadId, int partNumber, byte[] content) {
    try {
      return await(
              client.uploadPart(
                  UploadPartArgs.builder()
                      .bucket(bucket)
                      .object(objectKey)
                      .uploadId(uploadId)
                      .partNumber(partNumber)
                      .data(content, content.length)
                      .build()))
          .part()
          .etag();
    } catch (RuntimeException ex) {
      throw storageError("上传分片失败", ex);
    }
  }

  @Override
  public List<StoredPart> listParts(String bucket, String objectKey, String uploadId) {
    try {
      List<Part> parts =
          await(
                  client.listParts(
                      ListPartsArgs.builder()
                          .bucket(bucket)
                          .object(objectKey)
                          .uploadId(uploadId)
                          .maxParts(10000)
                          .build()))
              .result()
              .parts();
      List<StoredPart> result = new ArrayList<>();
      if (parts != null) {
        for (Part part : parts) {
          result.add(new StoredPart(part.partNumber(), part.etag(), part.partSize()));
        }
      }
      result.sort(Comparator.comparingInt(StoredPart::partNumber));
      return result;
    } catch (RuntimeException ex) {
      throw storageError("查询分片失败", ex);
    }
  }

  @Override
  public void completeMultipartUpload(
      String bucket, String objectKey, String uploadId, List<StoredPart> parts) {
    try {
      Part[] minioParts =
          parts.stream()
              .sorted(Comparator.comparingInt(StoredPart::partNumber))
              .map(p -> new Part(p.partNumber(), p.etag()))
              .toArray(Part[]::new);
      await(
          client.completeMultipartUpload(
              CompleteMultipartUploadArgs.builder()
                  .bucket(bucket)
                  .object(objectKey)
                  .uploadId(uploadId)
                  .parts(minioParts)
                  .build()));
    } catch (RuntimeException ex) {
      throw storageError("合并分片失败", ex);
    }
  }

  @Override
  public void abortMultipartUpload(String bucket, String objectKey, String uploadId) {
    try {
      await(
          client.abortMultipartUpload(
              AbortMultipartUploadArgs.builder()
                  .bucket(bucket)
                  .object(objectKey)
                  .uploadId(uploadId)
                  .build()));
    } catch (RuntimeException ex) {
      throw storageError("取消分片上传失败", ex);
    }
  }

  private <T> T await(CompletableFuture<T> future) {
    try {
      return future.get(60, TimeUnit.SECONDS);
    } catch (ExecutionException ex) {
      Throwable cause = ex.getCause() == null ? ex : ex.getCause();
      throw new IllegalStateException(cause.getMessage(), cause);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("对象存储操作被中断", ex);
    } catch (TimeoutException ex) {
      throw new IllegalStateException("对象存储操作超时", ex);
    }
  }

  private BusinessException storageError(String message, Throwable ex) {
    String detail = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
    log.warn("{}: {}", message, detail);
    return new BusinessException(ErrorCode.SYSTEM_ERROR, message + "：" + detail);
  }
}
