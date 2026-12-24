package com.enterprise.platform.billing.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Payment callback HMAC-SHA256 helper. Canonical string: {@code timestamp + "." + nonce + "." +
 * rawBody}; the hex digest is sent in {@code X-Billing-Signature}.
 */
public final class BillingCrypto {

  private BillingCrypto() {}

  public static String sign(String secret, String timestamp, String nonce, String rawBody) {
    String canonical = timestamp + "." + nonce + "." + rawBody;
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception ex) {
      throw new IllegalStateException("Cannot compute billing callback signature", ex);
    }
  }

  public static boolean verify(
      String secret, String timestamp, String nonce, String rawBody, String signature) {
    if (signature == null || signature.isBlank()) {
      return false;
    }
    String expected = sign(secret, timestamp, nonce, rawBody);
    return MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8),
        signature.trim().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8));
  }
}
