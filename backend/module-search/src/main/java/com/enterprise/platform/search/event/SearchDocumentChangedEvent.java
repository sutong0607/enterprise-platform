package com.enterprise.platform.search.event;

import com.enterprise.platform.search.dto.SearchDocument;

/** Published by owning modules on a write; indexed after the surrounding transaction commits. */
public record SearchDocumentChangedEvent(SearchDocument document, boolean deleted) {

  public static SearchDocumentChangedEvent upsert(SearchDocument document) {
    return new SearchDocumentChangedEvent(document, false);
  }

  public static SearchDocumentChangedEvent deleted(long tenantId, String docType, String docId) {
    return new SearchDocumentChangedEvent(
        SearchDocument.builder()
            .tenantId(tenantId)
            .docType(docType)
            .docId(docId)
            .title("")
            .content("")
            .build(),
        true);
  }
}
