package com.enterprise.platform.file.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** File-center configuration bound from {@code platform.file.*} (env MINIO_* and FILE_*). */
@ConfigurationProperties(prefix = "platform.file")
public record FileProperties(
    String storage,
    long maxSize,
    long chunkSize,
    long minChunkSize,
    long maxChunkSize,
    int maxChunks,
    long downloadUrlSeconds,
    long uploadUrlSeconds,
    long sessionSeconds,
    List<String> allowedExtensions,
    List<String> allowedContentTypes,
    int thumbnailMaxDimension,
    Minio minio) {

  public record Minio(
      String endpoint, String accessKey, String secretKey, String bucket, String region) {}
}
