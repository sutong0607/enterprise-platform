package com.enterprise.platform.kb.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.kb.dto.KbDtos.DocSaveRequest;
import com.enterprise.platform.kb.dto.KbDtos.DocUpdateRequest;
import com.enterprise.platform.kb.dto.KbDtos.DocView;
import com.enterprise.platform.kb.dto.KbDtos.PublishRequest;
import com.enterprise.platform.kb.dto.KbDtos.RollbackRequest;
import com.enterprise.platform.kb.dto.KbDtos.VersionView;
import com.enterprise.platform.kb.service.KbDocService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/kb/docs")
@Tag(
    name = "Knowledge Documents",
    description = "Markdown document tree, draft/publish, versions and rollback")
public class KbDocController {

  private final KbDocService docService;

  public KbDocController(KbDocService docService) {
    this.docService = docService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('kb:doc:list')")
  @Operation(
      summary =
          "List visible nodes of a space as a flat tree (parentId links); filter by keyword/status")
  public Result<List<DocView>> list(
      @RequestParam long spaceId,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String status) {
    return Result.success(docService.list(spaceId, keyword, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('kb:doc:read')")
  @Operation(summary = "Read a visible document (drafts only for creator/editor/publisher)")
  public Result<DocView> get(@PathVariable long id) {
    return Result.success(docService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('kb:doc:edit')")
  @AuditLog(module = "kb", action = "doc-create", resource = "kb_doc")
  @Operation(summary = "Create a draft directory or Markdown document")
  public Result<DocView> create(@Valid @RequestBody DocSaveRequest request) {
    return Result.success(docService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('kb:doc:edit')")
  @AuditLog(module = "kb", action = "doc-update", resource = "kb_doc")
  @Operation(
      summary =
          "Edit a document; a PUBLISHED document returns to DRAFT and leaves the search index")
  public Result<DocView> update(
      @PathVariable long id, @Valid @RequestBody DocUpdateRequest request) {
    return Result.success(docService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('kb:doc:delete')")
  @AuditLog(module = "kb", action = "doc-delete", resource = "kb_doc")
  @Operation(summary = "Delete a leaf node and remove it from the search index")
  public Result<Void> delete(@PathVariable long id) {
    docService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/publish")
  @PreAuthorize("hasAuthority('kb:doc:publish')")
  @AuditLog(module = "kb", action = "doc-publish", resource = "kb_doc")
  @Operation(summary = "Publish the current draft as a new immutable version and index it")
  public Result<DocView> publish(
      @PathVariable long id, @RequestBody(required = false) PublishRequest request) {
    return Result.success(docService.publish(id, request));
  }

  @PostMapping("/{id}/rollback/{versionNo}")
  @PreAuthorize("hasAuthority('kb:doc:rollback')")
  @AuditLog(module = "kb", action = "doc-rollback", resource = "kb_doc")
  @Operation(summary = "Roll back to a historical version by appending a new published version")
  public Result<DocView> rollback(
      @PathVariable long id,
      @PathVariable int versionNo,
      @RequestBody(required = false) RollbackRequest request) {
    return Result.success(docService.rollback(id, versionNo, request));
  }

  @GetMapping("/{id}/versions")
  @PreAuthorize("hasAuthority('kb:doc:read')")
  @Operation(summary = "Version history of a visible document (newest first, includes content)")
  public Result<List<VersionView>> versions(@PathVariable long id) {
    return Result.success(docService.versions(id));
  }
}
