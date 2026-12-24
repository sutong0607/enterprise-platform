package com.enterprise.platform.search.service;

import com.enterprise.platform.search.dto.SearchDocument;
import java.util.List;

/**
 * Pluggable search backend. The MySQL FULLTEXT implementation is the always-on canonical engine; an
 * optional Elasticsearch engine mirrors documents and serves queries when configured.
 */
public interface SearchEngine {

  void index(SearchDocument document);

  void update(SearchDocument document);

  void delete(long tenantId, String docType, String docId);

  List<SearchDocument> search(long tenantId, String keyword, List<String> docTypes, int limit);

  default void deleteTenant(long tenantId) {}
}
