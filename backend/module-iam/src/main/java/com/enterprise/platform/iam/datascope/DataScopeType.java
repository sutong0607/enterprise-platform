package com.enterprise.platform.iam.datascope;

import java.util.Optional;

/** Stage 4 data-scope codes. The mapping is the public contract (1 ALL ... 5 CUSTOM). */
public enum DataScopeType {
  ALL("1", "全部"),
  DEPT("2", "本部门"),
  DEPT_AND_CHILDREN("3", "本部门及下级"),
  SELF("4", "本人"),
  CUSTOM("5", "自定义");

  private final String code;
  private final String label;

  DataScopeType(String code, String label) {
    this.code = code;
    this.label = label;
  }

  public String code() {
    return code;
  }

  public String label() {
    return label;
  }

  public static Optional<DataScopeType> fromCode(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    String normalized = raw.trim();
    for (DataScopeType type : values()) {
      if (type.code.equals(normalized) || type.name().equalsIgnoreCase(normalized)) {
        return Optional.of(type);
      }
    }
    return Optional.empty();
  }
}
