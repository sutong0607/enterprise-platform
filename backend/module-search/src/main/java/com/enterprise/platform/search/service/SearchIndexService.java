package com.enterprise.platform.search.service;

import com.enterprise.platform.search.config.SearchProperties;
import com.enterprise.platform.search.dto.SearchDocument;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Writes the MySQL canonical index first, mirrors to Elasticsearch when configured (best effort),
 * and exposes a tenant-wide rebuild hook that each business module contributes to.
 */
@Service
public class SearchIndexService {

  private static final Logger log = LoggerFactory.getLogger(SearchIndexService.class);

  private final MysqlFullTextSearchEngine mysql;
  private final ObjectProvider<ElasticsearchSearchEngine> elasticsearch;
  private final SearchProperties properties;
  private final ObjectProvider<SearchIndexContributor> contributors;

  public SearchIndexService(
      MysqlFullTextSearchEngine mysql,
      ObjectProvider<ElasticsearchSearchEngine> elasticsearch,
      ObjectProvider<SearchIndexContributor> contributors,
      SearchProperties properties) {
    this.mysql = mysql;
    this.elasticsearch = elasticsearch;
    this.properties = properties;
    this.contributors = contributors;
  }

  public void index(SearchDocument document) {
    SearchDocument safe = normalize(document);
    mysql.index(safe);
    es().ifPresent(
            engine -> {
              if (engine.configured()) {
                try {
                  engine.index(safe);
                } catch (RuntimeException ex) {
                  log.warn(
                      "Elasticsearch mirror failed for {}/{}, MySQL index kept: {}",
                      safe.docType(),
                      safe.docId(),
                      ex.getMessage());
                }
              }
            });
  }

  public void update(SearchDocument document) {
    SearchDocument safe = normalize(document);
    mysql.update(safe);
    es().ifPresent(
            engine -> {
              if (engine.configured()) {
                try {
                  engine.update(safe);
                } catch (RuntimeException ex) {
                  log.warn(
                      "Elasticsearch mirror update failed for {}/{}, MySQL index kept: {}",
                      safe.docType(),
                      safe.docId(),
                      ex.getMessage());
                }
              }
            });
  }

  public void delete(long tenantId, String docType, String docId) {
    mysql.delete(tenantId, docType, docId);
    es().ifPresent(
            engine -> {
              if (engine.configured()) {
                try {
                  engine.delete(tenantId, docType, docId);
                } catch (RuntimeException ex) {
                  log.warn(
                      "Elasticsearch delete failed for {}/{}: {}", docType, docId, ex.getMessage());
                }
              }
            });
  }

  /** Remove the tenant's documents and ask every contributing module to rebuild its own index. */
  public Map<String, Integer> rebuild(long tenantId) {
    mysql.deleteTenant(tenantId);
    es().ifPresent(
            engine -> {
              if (engine.configured()) {
                try {
                  engine.deleteTenant(tenantId);
                } catch (RuntimeException ex) {
                  log.warn("Elasticsearch tenant clear failed: {}", ex.getMessage());
                }
              }
            });
    Map<String, Integer> counts = new LinkedHashMap<>();
    contributors.orderedStream().forEach(c -> counts.put(c.name(), c.rebuild(tenantId)));
    return counts;
  }

  private SearchDocument normalize(SearchDocument document) {
    int maxContent = Math.max(256, properties.getMaxContentLength());
    String title = document.title() == null ? "" : document.title();
    if (title.length() > 255) title = title.substring(0, 255);
    String content = document.content() == null ? "" : document.content();
    if (content.length() > maxContent) content = content.substring(0, maxContent);
    return new SearchDocument(
        document.tenantId(),
        truncate(document.docType(), 32),
        truncate(document.docId(), 64),
        title,
        content,
        truncate(document.url(), 500),
        truncate(document.permissionCode(), 128),
        document.ownerId(),
        document.deptId(),
        document.resourceCreatedBy(),
        document.spaceId(),
        document.spaceOwnerId(),
        truncate(document.spaceVisibility(), 16),
        document.spaceRolesJson(),
        truncate(document.docVisibility(), 16),
        document.docRolesJson());
  }

  private String truncate(String value, int max) {
    return value == null || value.length() <= max ? value : value.substring(0, max);
  }

  private java.util.Optional<ElasticsearchSearchEngine> es() {
    return java.util.Optional.ofNullable(elasticsearch.getIfAvailable());
  }
}
