package com.enterprise.platform.search.dto;

/**
 * Canonical index document shared by search producers (CRM, knowledge base) and engines. The ACL
 * columns let the query layer filter by the caller's data scope and knowledge-base visibility
 * without touching other modules' tables.
 */
public record SearchDocument(
    Long tenantId,
    String docType,
    String docId,
    String title,
    String content,
    String url,
    String permissionCode,
    Long ownerId,
    Long deptId,
    Long resourceCreatedBy,
    Long spaceId,
    Long spaceOwnerId,
    String spaceVisibility,
    String spaceRolesJson,
    String docVisibility,
    String docRolesJson) {

  public static Builder builder() {
    return new Builder();
  }

  public static final class Builder {
    private Long tenantId;
    private String docType;
    private String docId;
    private String title;
    private String content;
    private String url;
    private String permissionCode;
    private Long ownerId;
    private Long deptId;
    private Long resourceCreatedBy;
    private Long spaceId;
    private Long spaceOwnerId;
    private String spaceVisibility;
    private String spaceRolesJson;
    private String docVisibility;
    private String docRolesJson;

    public Builder tenantId(Long value) {
      this.tenantId = value;
      return this;
    }

    public Builder docType(String value) {
      this.docType = value;
      return this;
    }

    public Builder docId(String value) {
      this.docId = value;
      return this;
    }

    public Builder title(String value) {
      this.title = value;
      return this;
    }

    public Builder content(String value) {
      this.content = value;
      return this;
    }

    public Builder url(String value) {
      this.url = value;
      return this;
    }

    public Builder permissionCode(String value) {
      this.permissionCode = value;
      return this;
    }

    public Builder ownerId(Long value) {
      this.ownerId = value;
      return this;
    }

    public Builder deptId(Long value) {
      this.deptId = value;
      return this;
    }

    public Builder resourceCreatedBy(Long value) {
      this.resourceCreatedBy = value;
      return this;
    }

    public Builder spaceId(Long value) {
      this.spaceId = value;
      return this;
    }

    public Builder spaceOwnerId(Long value) {
      this.spaceOwnerId = value;
      return this;
    }

    public Builder spaceVisibility(String value) {
      this.spaceVisibility = value;
      return this;
    }

    public Builder spaceRolesJson(String value) {
      this.spaceRolesJson = value;
      return this;
    }

    public Builder docVisibility(String value) {
      this.docVisibility = value;
      return this;
    }

    public Builder docRolesJson(String value) {
      this.docRolesJson = value;
      return this;
    }

    public SearchDocument build() {
      return new SearchDocument(
          tenantId,
          docType,
          docId,
          title,
          content,
          url,
          permissionCode,
          ownerId,
          deptId,
          resourceCreatedBy,
          spaceId,
          spaceOwnerId,
          spaceVisibility,
          spaceRolesJson,
          docVisibility,
          docRolesJson);
    }
  }
}
