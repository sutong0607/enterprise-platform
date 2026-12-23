package com.enterprise.platform.iam.datascope;

/** Thread-local data-scope snapshot consumed by Mapper-layer QueryWrapper injection. */
public final class DataScopeContext {

  private static final ThreadLocal<ResolvedDataScope> CURRENT = new ThreadLocal<>();

  private DataScopeContext() {}

  public static ResolvedDataScope get() {
    return CURRENT.get();
  }

  public static void set(ResolvedDataScope scope) {
    CURRENT.set(scope);
  }

  public static void clear() {
    CURRENT.remove();
  }
}
