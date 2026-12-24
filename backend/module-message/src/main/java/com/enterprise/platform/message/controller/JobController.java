package com.enterprise.platform.message.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.message.dto.MessageDtos.JobLogView;
import com.enterprise.platform.message.dto.MessageDtos.JobSaveRequest;
import com.enterprise.platform.message.dto.MessageDtos.JobView;
import com.enterprise.platform.message.service.JobService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@RequestMapping("/ops/jobs")
@Tag(name = "Jobs", description = "Lightweight scheduled jobs: CRUD, manual trigger, retry, logs")
public class JobController {

  private final JobService jobService;

  public JobController(JobService jobService) {
    this.jobService = jobService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('ops:job:list')")
  public Result<PageResult<JobView>> list(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) String keyword,
      @RequestParam(required = false) Integer status) {
    return Result.success(jobService.list(page, size, keyword, status));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:job:list')")
  public Result<JobView> get(@PathVariable long id) {
    return Result.success(jobService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('ops:job:create')")
  @AuditLog(module = "ops", action = "job-create", resource = "sys_job")
  public Result<JobView> create(@Valid @RequestBody JobSaveRequest request) {
    return Result.success(jobService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:job:update')")
  @AuditLog(module = "ops", action = "job-update", resource = "sys_job")
  public Result<JobView> update(@PathVariable long id, @Valid @RequestBody JobSaveRequest request) {
    return Result.success(jobService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('ops:job:delete')")
  @AuditLog(module = "ops", action = "job-delete", resource = "sys_job")
  public Result<Void> delete(@PathVariable long id) {
    jobService.delete(id);
    return Result.success();
  }

  @PostMapping("/{id}/execute")
  @PreAuthorize("hasAuthority('ops:job:execute')")
  @AuditLog(module = "ops", action = "job-execute", resource = "sys_job")
  @Operation(summary = "Manually execute a job now; returns the resulting sys_job_log row")
  public Result<JobLogView> execute(@PathVariable long id) {
    return Result.success(jobService.trigger(id));
  }

  @GetMapping("/logs")
  @PreAuthorize("hasAuthority('ops:job:log')")
  @Operation(summary = "Page execution logs, optionally filtered by jobId/success")
  public Result<PageResult<JobLogView>> logs(
      @RequestParam(defaultValue = "1") long page,
      @RequestParam(defaultValue = "10") long size,
      @RequestParam(required = false) Long jobId,
      @RequestParam(required = false) Integer success) {
    return Result.success(jobService.listLogs(page, size, jobId, success));
  }

  @PostMapping("/logs/{logId}/retry")
  @PreAuthorize("hasAuthority('ops:job:execute')")
  @AuditLog(module = "ops", action = "job-retry", resource = "sys_job_log")
  @Operation(summary = "Retry a failed execution log as the next attempt (attempt + 1)")
  public Result<JobLogView> retry(@PathVariable long logId) {
    return Result.success(jobService.retryLog(logId));
  }
}
