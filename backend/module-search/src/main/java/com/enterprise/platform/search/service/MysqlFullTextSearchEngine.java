package com.enterprise.platform.search.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.search.dto.SearchDocument;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Canonical MySQL search implementation backed by {@code search_document}. On MySQL it queries the
 * FULLTEXT (ngram) index with {@code MATCH ... AGAINST}; when the backend is not MySQL (H2 tests)
 * or the fulltext query finds nothing for a short/odd keyword, it falls back to a bounded LIKE
 * scan.
 */
@Component
public class MysqlFullTextSearchEngine implements SearchEngine {

  private static final Logger log = LoggerFactory.getLogger(MysqlFullTextSearchEngine.class);

  private static final String COLUMNS =
      "tenant_id, doc_type, doc_id, title, content, url, permission_code, owner_id, dept_id, "
          + "resource_created_by, space_id, space_owner_id, space_visibility, space_roles_json, "
          + "doc_visibility, doc_roles_json";

  private final JdbcTemplate jdbc;
  private final boolean mysql;

  public MysqlFullTextSearchEngine(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
    this.mysql = detectMysql();
  }

  private boolean detectMysql() {
    try {
      String product =
          jdbc.execute(
              (ConnectionCallback<String>)
                  connection -> connection.getMetaData().getDatabaseProductName());
      return product != null && product.toLowerCase(Locale.ROOT).contains("mysql");
    } catch (RuntimeException ex) {
      log.debug(
          "Could not detect database product, using LIKE search fallback: {}", ex.getMessage());
      return false;
    }
  }

  public boolean isMysql() {
    return mysql;
  }

  @Override
  public void index(SearchDocument doc) {
    upsert(doc);
  }

  @Override
  public void update(SearchDocument doc) {
    upsert(doc);
  }

  private void upsert(SearchDocument doc) {
    int updated =
        jdbc.update(
            "UPDATE search_document SET title = ?, content = ?, url = ?, permission_code = ?, "
                + "owner_id = ?, dept_id = ?, resource_created_by = ?, space_id = ?, "
                + "space_owner_id = ?, space_visibility = ?, space_roles_json = ?, "
                + "doc_visibility = ?, doc_roles_json = ?, deleted = 0, version = version + 1, "
                + "updated_at = CURRENT_TIMESTAMP(3) "
                + "WHERE tenant_id = ? AND doc_type = ? AND doc_id = ?",
            doc.title(),
            doc.content(),
            doc.url(),
            doc.permissionCode(),
            doc.ownerId(),
            doc.deptId(),
            doc.resourceCreatedBy(),
            doc.spaceId(),
            doc.spaceOwnerId(),
            doc.spaceVisibility(),
            doc.spaceRolesJson(),
            doc.docVisibility(),
            doc.docRolesJson(),
            doc.tenantId(),
            doc.docType(),
            doc.docId());
    if (updated > 0) return;
    jdbc.update(
        "INSERT INTO search_document (id, tenant_id, doc_type, doc_id, title, content, url, "
            + "permission_code, owner_id, dept_id, resource_created_by, space_id, space_owner_id, "
            + "space_visibility, space_roles_json, doc_visibility, doc_roles_json, created_by, "
            + "updated_by, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, 0)",
        IdWorker.getId(),
        doc.tenantId(),
        doc.docType(),
        doc.docId(),
        doc.title(),
        doc.content(),
        doc.url(),
        doc.permissionCode(),
        doc.ownerId(),
        doc.deptId(),
        doc.resourceCreatedBy(),
        doc.spaceId(),
        doc.spaceOwnerId(),
        doc.spaceVisibility(),
        doc.spaceRolesJson(),
        doc.docVisibility(),
        doc.docRolesJson());
  }

  @Override
  public void delete(long tenantId, String docType, String docId) {
    jdbc.update(
        "UPDATE search_document SET deleted = 1, version = version + 1, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE tenant_id = ? AND doc_type = ? AND doc_id = ?",
        tenantId,
        docType,
        docId);
  }

  @Override
  public void deleteTenant(long tenantId) {
    jdbc.update(
        "UPDATE search_document SET deleted = 1, version = version + 1, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE tenant_id = ? AND deleted = 0",
        tenantId);
  }

  @Override
  public List<SearchDocument> search(
      long tenantId, String keyword, List<String> docTypes, int limit) {
    if (docTypes == null || docTypes.isEmpty() || keyword == null || keyword.isBlank()) {
      return List.of();
    }
    String typePlaceholders = String.join(",", Collections.nCopies(docTypes.size(), "?"));
    List<Object> baseArgs = new ArrayList<>();
    baseArgs.add(tenantId);
    baseArgs.addAll(docTypes);
    List<SearchDocument> hits = List.of();
    if (mysql) {
      String booleanQuery = booleanQuery(keyword);
      List<Object> fulltextArgs = new ArrayList<>();
      fulltextArgs.add(booleanQuery);
      fulltextArgs.addAll(baseArgs);
      fulltextArgs.add(keyword);
      fulltextArgs.add(limit);
      hits =
          jdbc.query(
              "SELECT "
                  + COLUMNS
                  + " FROM search_document WHERE MATCH(title, content) AGAINST (? IN BOOLEAN MODE) "
                  + "AND deleted = 0 AND tenant_id = ? AND doc_type IN ("
                  + typePlaceholders
                  + ") ORDER BY MATCH(title, content) AGAINST (?) DESC, updated_at DESC LIMIT ?",
              this::mapDoc,
              fulltextArgs.toArray());
    }
    if (hits.isEmpty()) {
      String like = "%" + keyword.toLowerCase(Locale.ROOT) + "%";
      String contentExpr = mysql ? "LOWER(content)" : "LOWER(CAST(content AS VARCHAR))";
      List<Object> likeArgs = new ArrayList<>(baseArgs);
      likeArgs.add(like);
      likeArgs.add(like);
      likeArgs.add(limit);
      hits =
          jdbc.query(
              "SELECT "
                  + COLUMNS
                  + " FROM search_document WHERE deleted = 0 AND tenant_id = ? "
                  + "AND doc_type IN ("
                  + typePlaceholders
                  + ") AND (LOWER(title) LIKE ? OR "
                  + contentExpr
                  + " LIKE ?) ORDER BY updated_at DESC, id DESC LIMIT ?",
              this::mapDoc,
              likeArgs.toArray());
    }
    return hits;
  }

  private String booleanQuery(String keyword) {
    String cleaned = keyword.replaceAll("[+\\-><()~*\"@]", " ").trim();
    if (cleaned.isEmpty()) return "''";
    StringBuilder sb = new StringBuilder();
    for (String token : cleaned.split("\\s+")) {
      if (!sb.isEmpty()) sb.append(' ');
      sb.append(token).append('*');
    }
    return sb.toString();
  }

  private SearchDocument mapDoc(ResultSet rs, int rowNum) throws SQLException {
    return SearchDocument.builder()
        .tenantId(rs.getLong("tenant_id"))
        .docType(rs.getString("doc_type"))
        .docId(rs.getString("doc_id"))
        .title(rs.getString("title"))
        .content(rs.getString("content"))
        .url(rs.getString("url"))
        .permissionCode(rs.getString("permission_code"))
        .ownerId(nullableLong(rs, "owner_id"))
        .deptId(nullableLong(rs, "dept_id"))
        .resourceCreatedBy(nullableLong(rs, "resource_created_by"))
        .spaceId(nullableLong(rs, "space_id"))
        .spaceOwnerId(nullableLong(rs, "space_owner_id"))
        .spaceVisibility(rs.getString("space_visibility"))
        .spaceRolesJson(rs.getString("space_roles_json"))
        .docVisibility(rs.getString("doc_visibility"))
        .docRolesJson(rs.getString("doc_roles_json"))
        .build();
  }

  private Long nullableLong(ResultSet rs, String column) throws SQLException {
    long value = rs.getLong(column);
    return rs.wasNull() ? null : value;
  }
}
