package com.enterprise.platform.search.dto;

import java.util.List;
import java.util.Map;

/** Public response shapes of the unified search module. */
public final class SearchDtos {

  private SearchDtos() {}

  public record SearchHit(
      String type, String id, String title, String snippet, String url, String permissionCode) {}

  public record SearchGroup(String type, String label, long total, List<SearchHit> items) {}

  public record SearchResponse(
      String keyword, long total, List<SearchGroup> groups, String engine, long tookMs) {}

  public record RebuildResponse(
      long tenantId, int indexed, Map<String, Integer> contributors, long tookMs) {}
}
