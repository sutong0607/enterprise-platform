package com.enterprise.platform.crm.service;

import com.enterprise.platform.common.event.BusinessEvent;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.search.dto.SearchDocument;
import com.enterprise.platform.search.event.SearchDocumentChangedEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Publishes search-index and webhook events for CRM writes. Search indexing is triggered through
 * SearchDocumentChangedEvent which a search listener applies only after the transaction commits.
 */
@Component
public class CrmSearchSync {

  private final ApplicationEventPublisher publisher;

  public CrmSearchSync(ApplicationEventPublisher publisher) {
    this.publisher = publisher;
  }

  public void customer(CrmCustomerEntity e, String action) {
    long tenant = e.getTenantId();
    if ("deleted".equals(action)) {
      publisher.publishEvent(
          SearchDocumentChangedEvent.deleted(tenant, "CUSTOMER", String.valueOf(e.getId())));
    } else {
      publisher.publishEvent(SearchDocumentChangedEvent.upsert(customerDocument(e)));
    }
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerId", String.valueOf(e.getId()));
    payload.put("customerNo", e.getCustomerNo());
    payload.put("customerName", e.getCustomerName());
    payload.put("ownerId", e.getOwnerId() == null ? null : String.valueOf(e.getOwnerId()));
    payload.put("deptId", e.getDeptId() == null ? null : String.valueOf(e.getDeptId()));
    publisher.publishEvent(
        BusinessEvent.of(
            tenant,
            "crm.customer." + action,
            "CUSTOMER",
            String.valueOf(e.getId()),
            e.getCustomerName(),
            "CRM 客户 " + action,
            payload));
  }

  public void opportunity(CrmOpportunityEntity e, String action) {
    long tenant = e.getTenantId();
    if ("deleted".equals(action)) {
      publisher.publishEvent(
          SearchDocumentChangedEvent.deleted(tenant, "OPPORTUNITY", String.valueOf(e.getId())));
    } else {
      publisher.publishEvent(SearchDocumentChangedEvent.upsert(opportunityDocument(e)));
    }
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("opportunityId", String.valueOf(e.getId()));
    payload.put("opportunityNo", e.getOpportunityNo());
    payload.put("opportunityName", e.getOpportunityName());
    payload.put("customerId", e.getCustomerId() == null ? null : String.valueOf(e.getCustomerId()));
    payload.put("stage", e.getStage());
    payload.put("status", e.getStatus());
    payload.put("ownerId", e.getOwnerId() == null ? null : String.valueOf(e.getOwnerId()));
    payload.put("deptId", e.getDeptId() == null ? null : String.valueOf(e.getDeptId()));
    publisher.publishEvent(
        BusinessEvent.of(
            tenant,
            "crm.opportunity." + action,
            "OPPORTUNITY",
            String.valueOf(e.getId()),
            e.getOpportunityName(),
            "CRM 商机 " + action,
            payload));
  }

  /** Canonical search document for a customer (also used by the rebuild contributor). */
  public static SearchDocument customerDocument(CrmCustomerEntity e) {
    return SearchDocument.builder()
        .tenantId(e.getTenantId())
        .docType("CUSTOMER")
        .docId(String.valueOf(e.getId()))
        .title(e.getCustomerName())
        .content(customerContent(e))
        .url("/crm/customer?id=" + e.getId())
        .permissionCode("crm:customer:list")
        .ownerId(e.getOwnerId())
        .deptId(e.getDeptId())
        .resourceCreatedBy(e.getCreatedBy())
        .build();
  }

  /** Canonical search document for an opportunity (also used by the rebuild contributor). */
  public static SearchDocument opportunityDocument(CrmOpportunityEntity e) {
    return SearchDocument.builder()
        .tenantId(e.getTenantId())
        .docType("OPPORTUNITY")
        .docId(String.valueOf(e.getId()))
        .title(e.getOpportunityName())
        .content(opportunityContent(e))
        .url("/crm/opportunity?id=" + e.getId())
        .permissionCode("crm:opportunity:list")
        .ownerId(e.getOwnerId())
        .deptId(e.getDeptId())
        .resourceCreatedBy(e.getCreatedBy())
        .build();
  }

  private static String customerContent(CrmCustomerEntity e) {
    StringBuilder sb = new StringBuilder();
    append(sb, e.getCustomerNo());
    append(sb, e.getShortName());
    append(sb, e.getIndustry());
    append(sb, e.getAddress());
    append(sb, e.getRemark());
    return sb.toString().trim();
  }

  private static String opportunityContent(CrmOpportunityEntity e) {
    StringBuilder sb = new StringBuilder();
    append(sb, e.getOpportunityNo());
    append(sb, e.getDescription());
    append(sb, e.getContractNo());
    return sb.toString().trim();
  }

  private static void append(StringBuilder sb, String value) {
    if (value == null || value.isBlank()) return;
    if (!sb.isEmpty()) sb.append(" | ");
    sb.append(value);
  }
}
