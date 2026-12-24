package com.enterprise.platform.search.service;

import com.enterprise.platform.search.event.SearchDocumentChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Index updates run only after the business transaction commits, preventing phantom documents. */
@Component
public class SearchIndexEventListener {

  private static final Logger log = LoggerFactory.getLogger(SearchIndexEventListener.class);

  private final SearchIndexService indexService;

  public SearchIndexEventListener(SearchIndexService indexService) {
    this.indexService = indexService;
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  public void onDocumentChanged(SearchDocumentChangedEvent event) {
    try {
      if (event.deleted()) {
        indexService.delete(
            event.document().tenantId(), event.document().docType(), event.document().docId());
      } else {
        indexService.index(event.document());
      }
    } catch (RuntimeException ex) {
      // Never fail a committed business write because the search index is temporarily unavailable;
      // the rebuild endpoint is the recovery path.
      log.error(
          "Search index update failed for {}/{}; rebuild is required: {}",
          event.document().docType(),
          event.document().docId(),
          ex.getMessage());
    }
  }
}
