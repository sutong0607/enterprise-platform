package com.enterprise.platform.file.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * HMAC-SHA256 signer for short-lived download URLs. The URL points at the public {@code
 * /files/signed-download} handler; tampering or expiry is rejected with 403.
 */
@Component
public class FileUrlSigner {

  private final byte[] secret;

  public FileUrlSigner(@Value("${platform.security.jwt.secret}") String jwtSecret) {
    this.secret = jwtSecret.getBytes(StandardCharsets.UTF_8);
  }

  public SignedUrl sign(
      long tenantId, long fileId, String variant, Integer width, Integer height, Duration ttl) {
    long expires = Instant.now().plus(ttl).getEpochSecond();
    String signature = signature(tenantId, fileId, variant, width, height, expires);
    StringBuilder query = new StringBuilder();
    query.append("tenantId=").append(tenantId);
    query.append("&fileId=").append(fileId);
    query.append("&expires=").append(expires);
    if (variant != null && !variant.isBlank()) {
      query.append("&variant=").append(encode(variant));
    }
    if (width != null) {
      query.append("&width=").append(width);
    }
    if (height != null) {
      query.append("&height=").append(height);
    }
    query.append("&signature=").append(signature);
    return new SignedUrl(expires, "/api/files/signed-download?" + query);
  }

  public boolean verify(
      long tenantId,
      long fileId,
      String variant,
      Integer width,
      Integer height,
      long expires,
      String signature) {
    if (signature == null || signature.isBlank()) {
      return false;
    }
    String expected = signature(tenantId, fileId, variant, width, height, expires);
    return MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
  }

  private String signature(
      long tenantId, long fileId, String variant, Integer width, Integer height, long expires) {
    String canonical =
        "v1|"
            + tenantId
            + "|"
            + fileId
            + "|"
            + (variant == null ? "" : variant)
            + "|"
            + (width == null ? "" : width)
            + "|"
            + (height == null ? "" : height)
            + "|"
            + expires;
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret, "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception ex) {
      throw new IllegalStateException("Cannot sign download URL", ex);
    }
  }

  private String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

  public record SignedUrl(long expiresEpochSeconds, String url) {}
}
