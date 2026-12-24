package com.enterprise.platform.kb.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.kb.dto.KbDtos.SpaceSaveRequest;
import com.enterprise.platform.kb.dto.KbDtos.SpaceView;
import com.enterprise.platform.kb.service.KbSpaceService;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/kb/spaces")
@Tag(name = "Knowledge Spaces", description = "Spaces with PUBLIC / ROLES / PRIVATE visibility")
public class KbSpaceController {

  private final KbSpaceService spaceService;

  public KbSpaceController(KbSpaceService spaceService) {
    this.spaceService = spaceService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('kb:space:list')")
  @Operation(summary = "List spaces visible to the caller")
  public Result<List<SpaceView>> list() {
    return Result.success(spaceService.list());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('kb:space:list')")
  @Operation(summary = "Get a visible space")
  public Result<SpaceView> get(@PathVariable long id) {
    return Result.success(spaceService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('kb:space:create')")
  @AuditLog(module = "kb", action = "space-create", resource = "kb_space")
  @Operation(summary = "Create a knowledge space")
  public Result<SpaceView> create(@Valid @RequestBody SpaceSaveRequest request) {
    return Result.success(spaceService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('kb:space:update')")
  @AuditLog(module = "kb", action = "space-update", resource = "kb_space")
  @Operation(summary = "Update a space (role changes re-index all visible published docs)")
  public Result<SpaceView> update(
      @PathVariable long id, @Valid @RequestBody SpaceSaveRequest request) {
    return Result.success(spaceService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('kb:space:delete')")
  @AuditLog(module = "kb", action = "space-delete", resource = "kb_space")
  @Operation(summary = "Delete an empty space")
  public Result<Void> delete(@PathVariable long id) {
    spaceService.delete(id);
    return Result.success();
  }
}
