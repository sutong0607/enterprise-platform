package com.enterprise.platform.iam.datascope;

/** Materialized department paths end with '/', e.g. /1/2/. */
public final class DeptPathUtils {

  private DeptPathUtils() {}

  public static String likePattern(String deptPath) {
    if (deptPath == null || deptPath.isBlank()) {
      return null;
    }
    return deptPath.endsWith("/") ? deptPath + "%" : deptPath + "/%";
  }

  public static boolean isInSubtree(String candidatePath, String ancestorPath) {
    if (candidatePath == null || ancestorPath == null || ancestorPath.isBlank()) {
      return false;
    }
    String normalized = ancestorPath.endsWith("/") ? ancestorPath : ancestorPath + "/";
    return candidatePath.startsWith(normalized);
  }
}
