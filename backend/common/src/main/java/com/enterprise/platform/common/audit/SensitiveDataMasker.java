package com.enterprise.platform.common.audit;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Masks sensitive JSON field values and Chinese mobile numbers before persistence/logging. */
public final class SensitiveDataMasker {

  private static final Pattern SENSITIVE_JSON_FIELD =
      Pattern.compile(
          "(?i)(\"(?:[^\"\\\\]|\\\\.)*(?:password|passwd|pwd|token|secret|mobile|phone)"
              + "(?:[^\"\\\\]|\\\\.)*\"\\s*:\\s*)"
              + "(\"(?:[^\"\\\\]|\\\\.)*\"|[-+]?\\d+(?:\\.\\d+)?|true|false|null)");
  private static final Pattern MOBILE_NUMBER = Pattern.compile("(?<!\\d)(1[3-9]\\d{9})(?!\\d)");

  private SensitiveDataMasker() {}

  public static String mask(String raw) {
    if (raw == null || raw.isEmpty()) {
      return raw;
    }
    Matcher sensitive = SENSITIVE_JSON_FIELD.matcher(raw);
    String masked = sensitive.replaceAll("$1\"***\"");
    return MOBILE_NUMBER.matcher(masked).replaceAll("***");
  }
}
