package com.enterprise.platform.search.service;

/** A business module contributes its own rebuildable entity types to the search index. */
public interface SearchIndexContributor {

  /** Stable short name shown in the rebuild response, e.g. crm or knowledge-base. */
  String name();

  /** Re-index all active documents of the tenant; returns the number of indexed documents. */
  int rebuild(long tenantId);
}
