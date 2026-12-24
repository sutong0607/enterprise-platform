package com.enterprise.platform.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Stage 14 at-rest field encryption for sensitive personal fields (AES-256-GCM).
 *
 * <p>Stored format: {@code enc:v1:<base64(iv12||ciphertext||tag16)>}. Values that do not carry the
 * prefix are treated as legacy plaintext on read (backward compatible with existing rows);
 * new/updated rows are always encrypted. The key is derived (SHA-256) from {@code
 * platform.security.field-key}, falling back to the deployment JWT secret when unset — production
 * should set FIELD_ENCRYPTION_KEY explicitly and rotate it together with reading old rows (rotation
 * is out of scope for Stage 14).
 */
public final class FieldCipher {

  private static final String PREFIX = "enc:v1:";
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final SecretKeySpec key;

  public FieldCipher(String material) {
    if (material == null || material.isBlank()) {
      throw new IllegalArgumentException("field encryption key material must not be blank");
    }
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8));
      this.key = new SecretKeySpec(digest, "AES");
    } catch (Exception ex) {
      throw new IllegalStateException("cannot derive field encryption key", ex);
    }
  }

  public boolean isEncrypted(String value) {
    return value != null && value.startsWith(PREFIX);
  }

  /** Encrypts a plaintext value; null/blank or already-encrypted values pass through. */
  public String encrypt(String plain) {
    if (plain == null || plain.isBlank() || isEncrypted(plain)) {
      return plain;
    }
    try {
      byte[] iv = new byte[IV_BYTES];
      RANDOM.nextBytes(iv);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
      byte[] combined = new byte[iv.length + cipherText.length];
      System.arraycopy(iv, 0, combined, 0, iv.length);
      System.arraycopy(cipherText, 0, combined, iv.length, cipherText.length);
      return PREFIX + Base64.getEncoder().encodeToString(combined);
    } catch (Exception ex) {
      throw new IllegalStateException("field encryption failed", ex);
    }
  }

  /** Decrypts an enc:v1: value; legacy plaintext is returned unchanged. */
  public String decrypt(String stored) {
    if (stored == null || !isEncrypted(stored)) {
      return stored;
    }
    try {
      byte[] combined = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
      if (combined.length < IV_BYTES + 16) {
        throw new IllegalArgumentException("truncated ciphertext");
      }
      byte[] iv = new byte[IV_BYTES];
      System.arraycopy(combined, 0, iv, 0, IV_BYTES);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] plain = cipher.doFinal(combined, IV_BYTES, combined.length - IV_BYTES);
      return new String(plain, StandardCharsets.UTF_8);
    } catch (Exception ex) {
      throw new IllegalStateException("field decryption failed", ex);
    }
  }
}
