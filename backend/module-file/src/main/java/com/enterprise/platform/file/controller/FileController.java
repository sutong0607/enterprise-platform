package com.enterprise.platform.file.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.file.dto.FileDtos.DownloadUrlView;
import com.enterprise.platform.file.dto.FileDtos.FileStatsView;
import com.enterprise.platform.file.dto.FileDtos.FileView;
import com.enterprise.platform.file.dto.FileDtos.ThumbnailView;
import com.enterprise.platform.file.service.FileQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/files")
@Tag(name = "Files", description = "File center: list, recycle bin, signed download and thumbnails")
public class FileController {

  private final FileQueryService fileQueryService;

  public FileController(FileQueryService fileQueryService) {
    this.fileQueryService = fileQueryService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('ops:file:list')")
  @Operation(summary = "Page active files with keyword/extension filters and whitelisted sorting")
  public Result<PageResult<FileView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) String extension,
      @RequestParam(required = false) String sortBy,
      @RequestParam(required = false) String sortOrder) {
    return Result.success(
        fileQueryService.listActive(page, size, keyword, extension, sortBy, sortOrder));
  }

  @GetMapping("/trash")
  @PreAuthorize("hasAuthority('ops:file:list')")
  @Operation(summary = "Page logically deleted files (recycle bin)")
  public Result<PageResult<FileView>> trash(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword) {
    return Result.success(fileQueryService.listTrash(page, size, keyword));
  }

  @GetMapping("/stats")
  @PreAuthorize("hasAuthority('ops:file:list')")
  @Operation(summary = "Count and total size of active files and recycle bin")
  public Result<FileStatsView> stats() {
    return Result.success(fileQueryService.stats());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:file:list')")
  public Result<FileView> get(@PathVariable long id) {
    return Result.success(fileQueryService.get(id));
  }

  @GetMapping("/{id}/download")
  @PreAuthorize("hasAuthority('ops:file:download')")
  @Operation(summary = "Short-lived HMAC-signed download URL; expired or tampered links return 403")
  public Result<DownloadUrlView> downloadUrl(@PathVariable long id) {
    return Result.success(fileQueryService.downloadUrl(id));
  }

  @GetMapping("/{id}/thumbnail")
  @PreAuthorize("hasAuthority('ops:file:download')")
  @Operation(
      summary = "Generate/cache a PNG thumbnail bounded by width/height and return its signed URL")
  public Result<ThumbnailView> thumbnail(
      @PathVariable long id,
      @RequestParam(defaultValue = "200") int width,
      @RequestParam(defaultValue = "200") int height) {
    return Result.success(fileQueryService.thumbnail(id, width, height));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:file:delete')")
  @AuditLog(module = "ops", action = "file-delete", resource = "sys_file")
  @Operation(summary = "Move a file to the recycle bin (logical delete)")
  public Result<FileView> delete(@PathVariable long id) {
    return Result.success(fileQueryService.softDelete(id));
  }

  @PostMapping("/{id}/restore")
  @PreAuthorize("hasAuthority('ops:file:restore')")
  @AuditLog(module = "ops", action = "file-restore", resource = "sys_file")
  @Operation(summary = "Restore a file from the recycle bin")
  public Result<FileView> restore(@PathVariable long id) {
    return Result.success(fileQueryService.restore(id));
  }

  @DeleteMapping("/{id}/purge")
  @PreAuthorize("hasAuthority('ops:file:purge')")
  @AuditLog(module = "ops", action = "file-purge", resource = "sys_file")
  @Operation(summary = "Permanently delete a recycle-bin file: storage object plus database row")
  public Result<Void> purge(@PathVariable long id) {
    fileQueryService.purge(id);
    return Result.success();
  }
}
