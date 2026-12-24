package com.enterprise.platform.search.service;

import com.enterprise.platform.iam.datascope.DataScopeType;
import com.enterprise.platform.iam.datascope.ResolvedDataScope;
import com.enterprise.platform.search.dto.SearchDocument;
import java.util.Set;

/**
 * Single source of truth for search visibility. CRM documents follow the same data-scope semantics
 * as CRM list queries (SELF uses created_by, dept scopes use dept_id, ALL is unrestricted);
 * knowledge-base documents follow space → document visibility. The knowledge-base service calls the
 * same helper for its direct reads, so search and API reads never diverge.
 */
public final class SearchVisibility {

  private SearchVisibility() {}

  public static boolean crmVisible(SearchDocument doc, ResolvedDataScope scope) {
    if (doc == null || scope == null) return false;
    DataScopeType type = scope.type();
    return switch (type) {
      case ALL -> true;
      case SELF ->
          doc.resourceCreatedBy() != null && doc.resourceCreatedBy().equals(scope.userId());
      case DEPT -> doc.deptId() != null && doc.deptId().equals(scope.deptId());
      case DEPT_AND_CHILDREN, CUSTOM ->
          doc.deptId() != null && scope.deptIds() != null && scope.deptIds().contains(doc.deptId());
    };
  }

  /**
   * Space rule: PUBLIC = any user with the read permission; ROLES = one of the allowed role ids;
   * PRIVATE = only the space owner or the creator of the document can see it. Document rule:
   * INHERIT = space rule only; RESTRICTED = creator or allowed role; PRIVATE = creator only.
   */
  public static boolean kbVisible(SearchDocument doc, long userId, Set<Long> roleIds) {
    if (doc == null) return false;
    boolean spaceVisible = spaceVisible(doc, userId, roleIds);
    if (!spaceVisible) return false;
    String docVisibility = doc.docVisibility() == null ? "INHERIT" : doc.docVisibility();
    return switch (docVisibility) {
      case "PRIVATE" -> doc.resourceCreatedBy() != null && doc.resourceCreatedBy() == userId;
      case "RESTRICTED" ->
          (doc.resourceCreatedBy() != null && doc.resourceCreatedBy() == userId)
              || intersects(RoleSet.parse(doc.docRolesJson()), roleIds);
      default -> true;
    };
  }

  public static boolean spaceVisible(SearchDocument doc, long userId, Set<Long> roleIds) {
    String visibility = doc.spaceVisibility() == null ? "PUBLIC" : doc.spaceVisibility();
    return switch (visibility) {
      case "ROLES" -> intersects(RoleSet.parse(doc.spaceRolesJson()), roleIds);
      case "PRIVATE" ->
          (doc.spaceOwnerId() != null && doc.spaceOwnerId() == userId)
              || (doc.resourceCreatedBy() != null && doc.resourceCreatedBy() == userId);
      default -> true;
    };
  }

  private static boolean intersects(Set<Long> allowed, Set<Long> actual) {
    if (allowed == null || allowed.isEmpty() || actual == null || actual.isEmpty()) return false;
    for (Long role : allowed) {
      if (actual.contains(role)) return true;
    }
    return false;
  }
}
