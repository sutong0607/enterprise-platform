package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.enterprise.platform.common.audit.SensitiveDataMasker;
import org.junit.jupiter.api.Test;

class SensitiveDataMaskerTest {

  @Test
  void masksSensitiveJsonFieldsAndMobileNumbers() {
    String raw =
        "{\"password\":\"p@ss-123\",\"accessToken\":\"token-value-987\",\"mobile\":\"13800138000\","
            + "\"name\":\"张三\",\"note\":\"call 13900139000\"}";

    String masked = SensitiveDataMasker.mask(raw);

    assertThat(masked)
        .doesNotContain("p@ss-123")
        .doesNotContain("token-value-987")
        .doesNotContain("13800138000")
        .doesNotContain("13900139000")
        .contains("\"password\":\"***\"")
        .contains("\"accessToken\":\"***\"")
        .contains("\"mobile\":\"***\"")
        .contains("\"name\":\"张三\"");
  }

  @Test
  void nullAndPlainTextStayReadable() {
    assertThat(SensitiveDataMasker.mask(null)).isNull();
    assertThat(SensitiveDataMasker.mask("hello-world")).isEqualTo("hello-world");
  }
}
