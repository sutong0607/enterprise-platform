package com.enterprise.platform.search.service;

import com.enterprise.platform.search.config.SearchProperties;
import com.enterprise.platform.search.dto.SearchDocument;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Optional Elasticsearch REST adapter. It mirrors documents indexed into the MySQL canonical index
 * and serves queries while reachable. The search service catches every failure and degrades to the
 * MySQL FULLTEXT engine, so a configured-but-down ES node never breaks search.
 */
public class ElasticsearchSearchEngine implements SearchEngine {

  private static final Logger log = LoggerFactory.getLogger(ElasticsearchSearchEngine.class);

  private final SearchProperties properties;
  private final JsonMapper jsonMapper;
  private final HttpClient client =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

  public ElasticsearchSearchEngine(SearchProperties properties, JsonMapper jsonMapper) {
    this.properties = properties;
    this.jsonMapper = jsonMapper;
  }

  public boolean configured() {
    return properties.isEsEnabled()
        && properties.getEsUrl() != null
        && !properties.getEsUrl().isBlank();
  }

  @Override
  public void index(SearchDocument document) {
    update(document);
  }

  @Override
  public void update(SearchDocument document) {
    Map<String, Object> source = new LinkedHashMap<>();
    source.put("tenantId", document.tenantId());
    source.put("docType", document.docType());
    source.put("docId", document.docId());
    source.put("title", document.title());
    source.put("content", document.content());
    source.put("url", document.url());
    source.put("permissionCode", document.permissionCode());
    source.put("ownerId", document.ownerId());
    source.put("deptId", document.deptId());
    source.put("resourceCreatedBy", document.resourceCreatedBy());
    source.put("spaceId", document.spaceId());
    source.put("spaceOwnerId", document.spaceOwnerId());
    source.put("spaceVisibility", document.spaceVisibility());
    source.put("spaceRolesJson", document.spaceRolesJson());
    source.put("docVisibility", document.docVisibility());
    source.put("docRolesJson", document.docRolesJson());
    String id = document.tenantId() + ":" + document.docType() + ":" + document.docId();
    send(
        "PUT",
        "/" + properties.getEsIndex() + "/_doc/" + encode(id) + "?refresh=true",
        jsonMapper.writeValueAsString(source));
  }

  @Override
  public void delete(long tenantId, String docType, String docId) {
    try {
      send(
          "DELETE",
          "/"
              + properties.getEsIndex()
              + "/_doc/"
              + encode(tenantId + ":" + docType + ":" + docId)
              + "?refresh=true",
          null);
    } catch (RuntimeException ex) {
      log.debug("ES delete ignored for {}/{}/{}: {}", tenantId, docType, docId, ex.getMessage());
    }
  }

  @Override
  public void deleteTenant(long tenantId) {
    Map<String, Object> body =
        Map.of("query", Map.of("term", Map.of("tenantId", tenantId)), "conflicts", "proceed");
    send(
        "POST",
        "/" + properties.getEsIndex() + "/_delete_by_query?refresh=true&ignore_unavailable=true",
        jsonMapper.writeValueAsString(body));
  }

  @Override
  public List<SearchDocument> search(
      long tenantId, String keyword, List<String> docTypes, int limit) {
    Map<String, Object> bool = new LinkedHashMap<>();
    List<Map<String, Object>> filters = new ArrayList<>();
    filters.add(Map.of("term", Map.of("tenantId", tenantId)));
    filters.add(Map.of("terms", Map.of("docType", docTypes)));
    bool.put("filter", filters);
    bool.put(
        "must",
        List.of(
            Map.of(
                "multi_match", Map.of("query", keyword, "fields", List.of("title^2", "content")))));
    Map<String, Object> request = new LinkedHashMap<>();
    request.put("query", Map.of("bool", bool));
    request.put("size", limit);
    String response =
        send(
            "POST",
            "/" + properties.getEsIndex() + "/_search",
            jsonMapper.writeValueAsString(request));
    JsonNode root = jsonMapper.readTree(response);
    List<SearchDocument> out = new ArrayList<>();
    for (JsonNode hit : root.path("hits").path("hits")) {
      JsonNode source = hit.path("_source");
      if (source.isMissingNode() || source.isNull()) continue;
      out.add(jsonMapper.treeToValue(source, SearchDocument.class));
    }
    return out;
  }

  private String send(String method, String path, String body) {
    try {
      HttpRequest.Builder builder =
          HttpRequest.newBuilder(URI.create(stripTrailing(properties.getEsUrl()) + path))
              .timeout(Duration.ofSeconds(5))
              .header("Content-Type", "application/json");
      if (properties.getEsApiKey() != null && !properties.getEsApiKey().isBlank()) {
        builder.header("Authorization", "ApiKey " + properties.getEsApiKey());
      }
      if (body == null) {
        builder.method(method, HttpRequest.BodyPublishers.noBody());
      } else {
        builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
      }
      HttpResponse<String> response =
          client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      if (response.statusCode() >= 300
          && !(method.equals("DELETE") && response.statusCode() == 404)) {
        throw new IllegalStateException(
            "Elasticsearch " + method + " " + path + " returned " + response.statusCode());
      }
      return response.body();
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Elasticsearch request interrupted", ex);
    } catch (RuntimeException ex) {
      throw ex;
    } catch (Exception ex) {
      throw new IllegalStateException("Elasticsearch request failed: " + ex.getMessage(), ex);
    }
  }

  private String stripTrailing(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }

  private String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
  }
}
