package com.enterprise.platform.kb.service;

import com.enterprise.platform.common.event.BusinessEvent;
import com.enterprise.platform.kb.entity.KbDocEntity;
import com.enterprise.platform.kb.entity.KbSpaceEntity;
import com.enterprise.platform.search.event.SearchDocumentChangedEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Publishes search-index and webhook events for knowledge-base writes (after commit). */
@Component
public class KbSearchSync {

  private final KbAccess access;
  private final ApplicationEventPublisher publisher;

  public KbSearchSync(KbAccess access, ApplicationEventPublisher publisher) {
    this.access = access;
    this.publisher = publisher;
  }

  public void index(KbSpaceEntity space, KbDocEntity doc) {
    publisher.publishEvent(SearchDocumentChangedEvent.upsert(access.toSearchDocument(space, doc)));
  }

  public void remove(long tenantId, long docId) {
    publisher.publishEvent(
        SearchDocumentChangedEvent.deleted(tenantId, "KB_DOC", String.valueOf(docId)));
  }

  public void webhook(
      KbSpaceEntity space, KbDocEntity doc, String action, Map<String, Object> extra) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("docId", String.valueOf(doc.getId()));
    payload.put("spaceId", String.valueOf(space.getId()));
    payload.put("docName", doc.getDocName());
    payload.put("status", doc.getStatus());
    payload.put("visibility", doc.getVisibility());
    payload.put("currentVersion", doc.getCurrentVersion());
    payload.put("publishedVersion", doc.getPublishedVersion());
    if (extra != null) payload.putAll(extra);
    String eventType = "kb.doc." + action;
    publisher.publishEvent(
        BusinessEvent.of(
            space.getTenantId(),
            eventType,
            "KB_DOC",
            String.valueOf(doc.getId()),
            doc.getDocName(),
            "知识库文档 " + action,
            payload));
  }
}
