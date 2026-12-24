package com.enterprise.platform.open.service;

import com.enterprise.platform.open.config.OpenProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * AES-256-GCM encryption for AppSecret / webhook signing secrets, plus digest helpers. Secrets are
 * only ever persisted as ciphertext; plaintext is returned exactly once at creation/rotation.
 */
@Service
public class OpenCryptoService {

  private static final String PREFIX = "v1:";
  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();

  public OpenCryptoService(OpenProperties properties) {
    try {
      byte[] material =
          MessageDigest.getInstance("SHA-256")
              .digest(properties.getMasterKey().getBytes(StandardCharsets.UTF_8));
      this.key = new SecretKeySpec(material, "AES");
    } catch (Exception ex) {
      throw new IllegalStateException("Cannot initialise open-platform encryption key", ex);
    }
  }

  public String encrypt(String plaintext) {
    try {
      byte[] iv = new byte[IV_BYTES];
      random.nextBytes(iv);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
      byte[] combined = new byte[iv.length + ciphertext.length];
      System.arraycopy(iv, 0, combined, 0, iv.length);
      System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
      return PREFIX + Base64.getEncoder().encodeToString(combined);
    } catch (Exception ex) {
      throw new IllegalStateException("Secret encryption failed", ex);
    }
  }

  public String decrypt(String stored) {
    if (stored == null || !stored.startsWith(PREFIX)) {
      throw new IllegalStateException("Unsupported secret ciphertext format");
    }
    try {
      byte[] combined = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
      if (combined.length <= IV_BYTES)
        throw new IllegalStateException("Secret ciphertext too short");
      byte[] iv = new byte[IV_BYTES];
      System.arraycopy(combined, 0, iv, 0, IV_BYTES);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] plaintext = cipher.doFinal(combined, IV_BYTES, combined.length - IV_BYTES);
      return new String(plaintext, StandardCharsets.UTF_8);
    } catch (Exception ex) {
      throw new IllegalStateException("Secret decryption failed", ex);
    }
  }

  /** Constant-time comparison of a presented secret with an encrypted stored secret. */
  public boolean secretMatches(String presented, String storedCipher) {
    if (presented == null || storedCipher == null) return false;
    try {
      String stored = decrypt(storedCipher);
      return MessageDigest.isEqual(
          presented.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
    } catch (RuntimeException ex) {
      return false;
    }
  }

  public String randomSecret(String prefix, int bytes) {
    byte[] value = new byte[bytes];
    random.nextBytes(value);
    return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(value);
  }

  public String sha256Hex(String value) {
    return sha256Hex(value.getBytes(StandardCharsets.UTF_8));
  }

  public String sha256Hex(byte[] value) {
    try {
      return hex(MessageDigest.getInstance("SHA-256").digest(value));
    } catch (Exception ex) {
      throw new IllegalStateException("SHA-256 unavailable", ex);
    }
  }

  public String hex(byte[] bytes) {
    StringBuilder sb = new StringBuilder(bytes.length * 2);
    for (byte value : bytes) sb.append(String.format("%02x", value));
    return sb.toString();
  }

  public String hmacSha256Hex(String secret, String data) {
    try {
      javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return hex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception ex) {
      throw new IllegalStateException("HMAC-SHA256 unavailable", ex);
    }
  }

  public boolean constantTimeEquals(String expectedHex, String presented) {
    if (expectedHex == null || presented == null) return false;
    return MessageDigest.isEqual(
        expectedHex.getBytes(StandardCharsets.UTF_8),
        presented.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8));
  }
}
