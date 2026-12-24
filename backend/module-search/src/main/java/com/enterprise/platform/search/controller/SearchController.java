package com.enterprise.platform.search.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.search.dto.SearchDtos.RebuildResponse;
import com.enterprise.platform.search.dto.SearchDtos.SearchResponse;
import com.enterprise.platform.search.service.SearchIndexService;
import com.enterprise.platform.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/search")
@Tag(name = "Unified Search", description = "Permission-filtered global search and index rebuild")
public class SearchController {

  private final SearchService searchService;
  private final SearchIndexService indexService;

  public SearchController(SearchService searchService, SearchIndexService indexService) {
    this.searchService = searchService;
    this.indexService = indexService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('search:global:use')")
  @Operation(summary = "Global grouped search (customers, opportunities, knowledge documents)")
  public Result<SearchResponse> search(
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String types,
      @RequestParam(required = false) Integer limit) {
    return Result.success(searchService.search(keyword, types, limit));
  }

  @PostMapping("/rebuild")
  @PreAuthorize("hasAuthority('search:index:rebuild')")
  @AuditLog(module = "search", action = "index-rebuild", resource = "search_document")
  @Operation(summary = "Rebuild the tenant search index from every contributing module")
  public Result<RebuildResponse> rebuild() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少租户上下文");
    }
    long started = System.nanoTime();
    Map<String, Integer> contributors = indexService.rebuild(tenantId);
    int indexed = contributors.values().stream().mapToInt(Integer::intValue).sum();
    long tookMs = (System.nanoTime() - started) / 1_000_000L;
    return Result.success(new RebuildResponse(tenantId, indexed, contributors, tookMs));
  }
}
