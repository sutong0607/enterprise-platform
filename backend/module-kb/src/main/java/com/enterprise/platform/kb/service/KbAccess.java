package com.enterprise.platform.kb.service;

import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.kb.entity.KbDocEntity;
import com.enterprise.platform.kb.entity.KbSpaceEntity;
import com.enterprise.platform.search.dto.SearchDocument;
import com.enterprise.platform.search.service.SearchVisibility;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Knowledge-base access rules. Visibility is evaluated by the same SearchVisibility helper used by
 * global search, so a document that is hidden from the API can never leak through search results.
 */
@Component
public class KbAccess {

  private static final Pattern NUMBER = Pattern.compile("\\d+");

  private final UserDirectoryService userDirectory;

  public KbAccess(UserDirectoryService userDirectory) {
    this.userDirectory = userDirectory;
  }

  public Set<Long> roleIds(long userId) {
    return Set.copyOf(userDirectory.findRoleIds(userId));
  }

  public boolean spaceVisible(KbSpaceEntity space, long userId, Set<Long> roleIds) {
    SearchDocument doc = toSearchDocument(space, null);
    return SearchVisibility.spaceVisible(doc, userId, roleIds);
  }

  /** PUBLISHED docs follow space+document visibility; DRAFT docs are additionally manager-only. */
  public boolean docVisible(
      KbSpaceEntity space,
      KbDocEntity doc,
      long userId,
      Set<Long> roleIds,
      boolean canManageDrafts) {
    if (space == null || doc == null) return false;
    if (!doc.getSpaceId().equals(space.getId())) return false;
    SearchDocument searchDoc = toSearchDocument(space, doc);
    if (!SearchVisibility.kbVisible(searchDoc, userId, roleIds)) return false;
    if ("DRAFT".equals(doc.getStatus())) {
      boolean creator = doc.getCreatedBy() != null && doc.getCreatedBy() == userId;
      return creator || canManageDrafts;
    }
    return true;
  }

  public SearchDocument toSearchDocument(KbSpaceEntity space, KbDocEntity doc) {
    SearchDocument.Builder builder =
        SearchDocument.builder()
            .tenantId(space.getTenantId())
            .docType("KB_DOC")
            .docId(doc == null ? "" : String.valueOf(doc.getId()))
            .title(doc == null ? space.getSpaceName() : doc.getDocName())
            .content(doc == null ? "" : (doc.getContent() == null ? "" : doc.getContent()))
            .url(doc == null ? "" : "/kb/doc?docId=" + doc.getId())
            .permissionCode("kb:doc:read")
            .resourceCreatedBy(doc == null ? null : doc.getCreatedBy())
            .spaceId(space.getId())
            .spaceOwnerId(space.getOwnerId())
            .spaceVisibility(space.getVisibility())
            .spaceRolesJson(space.getVisibleRolesJson())
            .docVisibility(doc == null ? null : doc.getVisibility())
            .docRolesJson(doc == null ? null : doc.getVisibleRolesJson());
    return builder.build();
  }

  public static List<Long> parseRoles(String json) {
    LinkedHashSet<Long> out = new LinkedHashSet<>();
    if (json == null || json.isBlank()) return List.of();
    Matcher matcher = NUMBER.matcher(json);
    while (matcher.find()) {
      try {
        out.add(Long.parseLong(matcher.group()));
      } catch (NumberFormatException ignored) {
        // ignore malformed digits
      }
    }
    return List.copyOf(out);
  }

  public static String rolesJson(List<Long> roles) {
    if (roles == null || roles.isEmpty()) return null;
    LinkedHashSet<Long> unique = new LinkedHashSet<>();
    for (Long role : roles) if (role != null) unique.add(role);
    if (unique.isEmpty()) return null;
    StringBuilder sb = new StringBuilder("[");
    int i = 0;
    for (Long role : unique) {
      if (i++ > 0) sb.append(',');
      sb.append(role);
    }
    return sb.append(']').toString();
  }
}
