package com.enterprise.platform.iam.datascope;

import java.util.Collection;
import java.util.EnumSet;

/**
 * Resolves the widest granted scope when a user has multiple active roles. The documented order is
 * ALL > DEPT_AND_CHILDREN > CUSTOM > DEPT > SELF; no recognized role scope falls back to SELF.
 */
public final class DataScopePolicy {

  private DataScopePolicy() {}

  public static DataScopeType choose(Collection<String> rawCodes) {
    EnumSet<DataScopeType> granted = EnumSet.noneOf(DataScopeType.class);
    if (rawCodes != null) {
      for (String raw : rawCodes) {
        DataScopeType.fromCode(raw).ifPresent(granted::add);
      }
    }
    if (granted.contains(DataScopeType.ALL)) {
      return DataScopeType.ALL;
    }
    if (granted.contains(DataScopeType.DEPT_AND_CHILDREN)) {
      return DataScopeType.DEPT_AND_CHILDREN;
    }
    if (granted.contains(DataScopeType.CUSTOM)) {
      return DataScopeType.CUSTOM;
    }
    if (granted.contains(DataScopeType.DEPT)) {
      return DataScopeType.DEPT;
    }
    return DataScopeType.SELF;
  }
}
