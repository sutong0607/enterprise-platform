package com.enterprise.platform.crm.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.crm.dto.CrmDtos.ImportErrorView;
import com.enterprise.platform.crm.dto.CrmDtos.JobFile;
import com.enterprise.platform.crm.dto.CrmDtos.JobView;
import com.enterprise.platform.crm.service.CrmAsyncJobService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/crm/jobs")
@Tag(
    name = "CRM Async Jobs",
    description = "Customer import/export jobs: progress, error details, download")
public class CrmJobController {

  private static final String JOB_READ_PERMS =
      "hasAnyAuthority('crm:customer:import','crm:customer:export')";

  private final CrmAsyncJobService jobService;

  public CrmJobController(CrmAsyncJobService jobService) {
    this.jobService = jobService;
  }

  @GetMapping
  @PreAuthorize(JOB_READ_PERMS)
  public Result<PageResult<JobView>> list(
      @RequestParam(defaultValue = "1") Integer page,
      @RequestParam(defaultValue = "10") Integer size,
      @RequestParam(required = false) String jobType,
      @RequestParam(required = false) String status) {
    return Result.success(jobService.list(page, size, jobType, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize(JOB_READ_PERMS)
  public Result<JobView> get(@PathVariable long id) {
    return Result.success(jobService.get(id));
  }

  @GetMapping("/{id}/errors")
  @PreAuthorize(JOB_READ_PERMS)
  public Result<PageResult<ImportErrorView>> errors(
      @PathVariable long id,
      @RequestParam(defaultValue = "1") Integer page,
      @RequestParam(defaultValue = "20") Integer size) {
    return Result.success(jobService.errors(id, page, size));
  }

  @GetMapping("/{id}/download")
  @PreAuthorize("hasAuthority('crm:customer:export')")
  public ResponseEntity<byte[]> download(@PathVariable long id) {
    JobFile file = jobService.download(id);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(file.contentType()))
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.fileName() + "\"")
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .body(file.bytes());
  }
}
