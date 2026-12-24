package com.enterprise.platform.search.service;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.datascope.DataScopeResolver;
import com.enterprise.platform.iam.datascope.ResolvedDataScope;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.search.config.SearchProperties;
import com.enterprise.platform.search.dto.SearchDocument;
import com.enterprise.platform.search.dto.SearchDtos.SearchGroup;
import com.enterprise.platform.search.dto.SearchDtos.SearchHit;
import com.enterprise.platform.search.dto.SearchDtos.SearchResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Permission-filtered global search. Every hit is checked twice: the capability code of its source
 * resource must be held by the caller, and the row-level rule (CRM data scope or knowledge-base
 * space/document visibility) must pass. Unauthorized documents are never returned.
 */
@Service
public class SearchService {

  private static final Logger log = LoggerFactory.getLogger(SearchService.class);

  public static final String TYPE_CUSTOMER = "CUSTOMER";
  public static final String TYPE_OPPORTUNITY = "OPPORTUNITY";
  public static final String TYPE_KB_DOC = "KB_DOC";

  private static final Map<String, String> LABELS =
      Map.of(TYPE_CUSTOMER, "客户", TYPE_OPPORTUNITY, "商机", TYPE_KB_DOC, "知识库");

  private final MysqlFullTextSearchEngine mysql;
  private final ObjectProvider<ElasticsearchSearchEngine> elasticsearch;
  private final SearchProperties properties;
  private final DataScopeResolver dataScopeResolver;
  private final UserDirectoryService userDirectory;

  public SearchService(
      MysqlFullTextSearchEngine mysql,
      ObjectProvider<ElasticsearchSearchEngine> elasticsearch,
      SearchProperties properties,
      DataScopeResolver dataScopeResolver,
      UserDirectoryService userDirectory) {
    this.mysql = mysql;
    this.elasticsearch = elasticsearch;
    this.properties = properties;
    this.dataScopeResolver = dataScopeResolver;
    this.userDirectory = userDirectory;
  }

  public SearchResponse search(String rawKeyword, String typesParam, Integer requestedLimit) {
    String keyword = rawKeyword == null ? "" : rawKeyword.trim();
    if (keyword.isEmpty()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "搜索关键词不能为空");
    }
    if (keyword.length() > 100) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "搜索关键词不能超过 100 个字符");
    }
    int limit = requestedLimit == null ? properties.getDefaultLimit() : requestedLimit;
    limit = Math.max(1, Math.min(limit, properties.getMaxLimit()));
    Set<String> types = parseTypes(typesParam);
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    long userId = TenantContext.getUserId() == null ? 0L : TenantContext.getUserId();
    Set<String> authorities = authorities();
    ResolvedDataScope scope = dataScopeResolver.current();
    Set<Long> roleIds = null;
    long started = System.nanoTime();
    boolean esConfigured = es() != null && es().configured();
    boolean usedEs = esConfigured;
    Map<String, List<SearchHit>> grouped = new LinkedHashMap<>();
    for (String type : types) {
      List<SearchDocument> docs;
      if (esConfigured) {
        try {
          docs = es().search(tenantId, keyword, List.of(type), limit * 2);
        } catch (RuntimeException ex) {
          log.warn("Elasticsearch search failed, degrading to MySQL FULLTEXT: {}", ex.getMessage());
          usedEs = false;
          docs = mysql.search(tenantId, keyword, List.of(type), limit * 2);
        }
      } else {
        docs = mysql.search(tenantId, keyword, List.of(type), limit * 2);
      }
      List<SearchHit> hits = new ArrayList<>();
      for (SearchDocument doc : docs) {
        if (hits.size() >= limit) break;
        if (doc.permissionCode() == null || !authorities.contains(doc.permissionCode())) continue;
        if (TYPE_CUSTOMER.equals(type) || TYPE_OPPORTUNITY.equals(type)) {
          if (!SearchVisibility.crmVisible(doc, scope)) continue;
        } else if (TYPE_KB_DOC.equals(type)) {
          if (roleIds == null) roleIds = Set.copyOf(userDirectory.findRoleIds(userId));
          if (!SearchVisibility.kbVisible(doc, userId, roleIds)) continue;
        } else {
          continue;
        }
        hits.add(
            new SearchHit(
                type,
                doc.docId(),
                doc.title(),
                snippet(doc.content(), keyword),
                doc.url(),
                doc.permissionCode()));
      }
      if (!hits.isEmpty()) grouped.put(type, hits);
    }
    List<SearchGroup> groups = new ArrayList<>();
    long total = 0;
    for (Map.Entry<String, List<SearchHit>> entry : grouped.entrySet()) {
      total += entry.getValue().size();
      groups.add(
          new SearchGroup(
              entry.getKey(), LABELS.getOrDefault(entry.getKey(), entry.getKey()),
              entry.getValue().size(), entry.getValue()));
    }
    long tookMs = (System.nanoTime() - started) / 1_000_000L;
    String engine = esConfigured && usedEs ? "es" : "mysql";
    return new SearchResponse(keyword, total, groups, engine, tookMs);
  }

  private Set<String> parseTypes(String typesParam) {
    Set<String> types = new LinkedHashSet<>();
    if (typesParam == null || typesParam.isBlank()) {
      types.addAll(List.of(TYPE_CUSTOMER, TYPE_OPPORTUNITY, TYPE_KB_DOC));
      return types;
    }
    for (String raw : typesParam.split(",")) {
      String type = raw.trim().toUpperCase(Locale.ROOT);
      if (LABELS.containsKey(type)) types.add(type);
    }
    if (types.isEmpty()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的搜索类型");
    }
    return types;
  }

  private Set<String> authorities() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || authentication.getAuthorities() == null) return Set.of();
    Set<String> out = new LinkedHashSet<>();
    for (GrantedAuthority authority : authentication.getAuthorities()) {
      if (authority != null && authority.getAuthority() != null) out.add(authority.getAuthority());
    }
    return out;
  }

  private String snippet(String content, String keyword) {
    if (content == null) return "";
    String flat = content.replaceAll("[#>*_`\\[\\]\\r\\n]+", " ").replaceAll("\\s+", " ").trim();
    if (flat.length() <= 160) return flat;
    int index = flat.toLowerCase(Locale.ROOT).indexOf(keyword.toLowerCase(Locale.ROOT));
    int from = index < 0 ? 0 : Math.max(0, index - 60);
    int to = Math.min(flat.length(), from + 160);
    return (from > 0 ? "…" : "") + flat.substring(from, to) + (to < flat.length() ? "…" : "");
  }

  private ElasticsearchSearchEngine es() {
    return elasticsearch.getIfAvailable();
  }
}
