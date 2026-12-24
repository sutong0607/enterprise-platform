package com.enterprise.platform.file.controller;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.file.dto.FileDtos.CompleteUploadRequest;
import com.enterprise.platform.file.dto.FileDtos.CompleteUploadResponse;
import com.enterprise.platform.file.dto.FileDtos.DirectPresignRequest;
import com.enterprise.platform.file.dto.FileDtos.DirectUploadResponse;
import com.enterprise.platform.file.dto.FileDtos.MultipartInitRequest;
import com.enterprise.platform.file.dto.FileDtos.MultipartInitResponse;
import com.enterprise.platform.file.dto.FileDtos.UploadProgressView;
import com.enterprise.platform.file.dto.FileDtos.UploadedPartView;
import com.enterprise.platform.file.service.FileUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/files/uploads")
@Tag(name = "File Uploads", description = "Pre-signed direct upload and resumable multipart upload")
public class FileUploadController {

  private final FileUploadService fileUploadService;

  public FileUploadController(FileUploadService fileUploadService) {
    this.fileUploadService = fileUploadService;
  }

  @PostMapping("/multipart")
  @PreAuthorize("hasAuthority('ops:file:upload')")
  @AuditLog(module = "ops", action = "file-upload-init", resource = "sys_file")
  @Operation(
      summary = "Initialize a multipart upload; returns instant=true when sha256 already exists")
  public Result<MultipartInitResponse> initMultipart(
      @Valid @RequestBody MultipartInitRequest request) {
    return Result.success(fileUploadService.initMultipart(request));
  }

  @PostMapping("/direct")
  @PreAuthorize("hasAuthority('ops:file:upload')")
  @AuditLog(module = "ops", action = "file-presign", resource = "sys_file")
  @Operation(summary = "Create a pre-signed PUT URL for direct browser/client upload")
  public Result<DirectUploadResponse> presignDirect(
      @Valid @RequestBody DirectPresignRequest request) {
    return Result.success(fileUploadService.presignDirect(request));
  }

  @GetMapping("/{uploadId}")
  @PreAuthorize("hasAuthority('ops:file:upload')")
  @Operation(summary = "Resume helper: upload session state and already uploaded part numbers")
  public Result<UploadProgressView> progress(@PathVariable String uploadId) {
    return Result.success(fileUploadService.progress(uploadId));
  }

  @PutMapping(
      value = "/{uploadId}/parts/{partNumber}",
      consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
  @PreAuthorize("hasAuthority('ops:file:upload')")
  @Operation(summary = "Upload one part as raw octet-stream; same part number can be retried")
  public Result<UploadedPartView> uploadPart(
      @PathVariable String uploadId, @PathVariable int partNumber, @RequestBody byte[] data) {
    return Result.success(fileUploadService.uploadPart(uploadId, partNumber, data));
  }

  @PostMapping("/{uploadId}/complete")
  @PreAuthorize("hasAuthority('ops:file:upload')")
  @AuditLog(module = "ops", action = "file-upload-complete", resource = "sys_file")
  @Operation(
      summary = "Complete a multipart upload or confirm a pre-signed direct upload (sha256 check)")
  public Result<CompleteUploadResponse> complete(
      @PathVariable String uploadId, @RequestBody(required = false) CompleteUploadRequest request) {
    return Result.success(fileUploadService.complete(uploadId, request));
  }

  @PostMapping("/{uploadId}/abort")
  @PreAuthorize("hasAuthority('ops:file:upload')")
  @Operation(summary = "Abort an upload session and clean up the unfinished storage upload")
  public Result<Void> abort(@PathVariable String uploadId) {
    fileUploadService.abort(uploadId);
    return Result.success();
  }
}
