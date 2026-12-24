package com.enterprise.platform.iam.config;

import com.enterprise.platform.common.crypto.FieldCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Stage 14: wires the AES-GCM at-rest field cipher used for sensitive personal fields. */
@Configuration
public class FieldCipherConfig {

  @Bean
  public FieldCipher fieldCipher(
      @Value("${platform.security.field-key:}") String fieldKey,
      @Value("${platform.security.jwt.secret}") String jwtSecret) {
    String material = fieldKey == null || fieldKey.isBlank() ? jwtSecret : fieldKey;
    return new FieldCipher(material);
  }
}
