package com.enterprise.platform.message.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.message.config.MessageProperties;
import com.enterprise.platform.message.dto.MessageDtos.JobLogView;
import com.enterprise.platform.message.dto.MessageDtos.JobSaveRequest;
import com.enterprise.platform.message.dto.MessageDtos.JobView;
import com.enterprise.platform.message.entity.SysJobEntity;
import com.enterprise.platform.message.entity.SysJobLogEntity;
import com.enterprise.platform.message.job.JobHandler;
import com.enterprise.platform.message.job.JobHandler.JobContext;
import com.enterprise.platform.message.job.JobHandlerRegistry;
import com.enterprise.platform.message.mapper.SysJobLogMapper;
import com.enterprise.platform.message.mapper.SysJobMapper;
import java.time.LocalDateTime;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

/** CRUD, manual trigger, retry and execution log queries for the lightweight scheduler. */
@Service
public class JobService {

  private static final int MAX_MESSAGE_LENGTH = 2000;

  private final SysJobMapper jobMapper;
  private final SysJobLogMapper jobLogMapper;
  private final JobHandlerRegistry handlerRegistry;
  private final MessageProperties properties;

  public JobService(
      SysJobMapper jobMapper,
      SysJobLogMapper jobLogMapper,
      JobHandlerRegistry handlerRegistry,
      MessageProperties properties) {
    this.jobMapper = jobMapper;
    this.jobLogMapper = jobLogMapper;
    this.handlerRegistry = handlerRegistry;
    this.properties = properties;
  }

  public PageResult<JobView> list(long page, long size, String keyword, Integer status) {
    QueryWrapper<SysJobEntity> wrapper =
        new QueryWrapper<SysJobEntity>().eq("tenant_id", tenantId());
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("job_name", kw).or().like("invoke_target", kw));
    }
    if (status != null) {
      wrapper.eq("status", status);
    }
    wrapper.orderByAsc("id");
    Page<SysJobEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<SysJobEntity> result = jobMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(JobView::from).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public JobView get(long id) {
    return JobView.from(requireJob(id));
  }

  public JobView create(JobSaveRequest request) {
    SysJobEntity entity = new SysJobEntity();
    entity.setTenantId(tenantId());
    apply(entity, request);
    jobMapper.insert(entity);
    return JobView.from(entity);
  }

  public JobView update(long id, JobSaveRequest request) {
    SysJobEntity entity = requireJob(id);
    apply(entity, request);
    jobMapper.updateById(entity);
    return JobView.from(entity);
  }

  public void delete(long id) {
    requireJob(id);
    jobMapper.deleteById(id);
  }

  /** Manual execution: attempt 1 of a new chain, with configured automatic retries on failure. */
  public JobLogView trigger(long jobId) {
    SysJobEntity job = requireJob(jobId);
    return runAttemptChain(job, 1, "MANUAL", null);
  }

  /** Retry a failed execution log as the next attempt; successful logs cannot be retried. */
  public JobLogView retryLog(long logId) {
    SysJobLogEntity log = jobLogMapper.selectById(logId);
    if (log == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "任务日志不存在或无权访问");
    }
    if (Integer.valueOf(1).equals(log.getSuccess())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "只有失败的任务日志可以重试");
    }
    SysJobEntity job = jobMapper.selectById(log.getJobId());
    if (job == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "原任务不存在或已删除，无法重试");
    }
    int nextAttempt = (log.getAttempt() == null ? 1 : log.getAttempt()) + 1;
    return runAttemptChain(job, nextAttempt, "RETRY", logId);
  }

  public PageResult<JobLogView> listLogs(long page, long size, Long jobId, Integer success) {
    QueryWrapper<SysJobLogEntity> wrapper =
        new QueryWrapper<SysJobLogEntity>().eq("tenant_id", tenantId());
    if (jobId != null) {
      wrapper.eq("job_id", jobId);
    }
    if (success != null) {
      wrapper.eq("success", success);
    }
    wrapper.orderByDesc("id");
    Page<SysJobLogEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<SysJobLogEntity> result = jobLogMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(JobLogView::from).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  /** Entry point used by the scheduler; the caller must hold the job's tenant context. */
  public JobLogView executeScheduled(long jobId) {
    SysJobEntity job = requireJob(jobId);
    return runAttemptChain(job, 1, "SCHEDULE", null);
  }

  private JobLogView runAttemptChain(
      SysJobEntity job, int firstAttempt, String triggerType, Long retryOf) {
    int attempt = firstAttempt;
    int autoRetries =
        job.getRetryCount() == null ? 0 : Math.max(0, Math.min(job.getRetryCount(), 5));
    JobLogView last = null;
    int attemptsDone = 0;
    while (true) {
      last = executeAttempt(job, attempt, triggerType, retryOf);
      attemptsDone++;
      boolean failed = !Integer.valueOf(1).equals(last.success());
      if (!failed || attemptsDone > autoRetries) {
        break;
      }
      int interval = job.getRetryIntervalSeconds() == null ? 0 : job.getRetryIntervalSeconds();
      if (interval > 0) {
        try {
          Thread.sleep(Math.min(interval, 60) * 1000L);
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
          break;
        }
      }
      attempt++;
    }
    return last;
  }

  private JobLogView executeAttempt(
      SysJobEntity job, int attempt, String triggerType, Long retryOf) {
    LocalDateTime startAt = LocalDateTime.now();
    long startNanos = System.nanoTime();
    boolean success = true;
    String message;
    JobHandler handler = handlerRegistry.find(job.getInvokeTarget());
    if (handler == null) {
      success = false;
      message = "未注册的任务处理器：" + job.getInvokeTarget();
    } else {
      try {
        handler.execute(new JobContext(job.getTenantId(), job.getId(), job.getJobName(), attempt));
        message = "执行成功";
      } catch (Throwable ex) {
        success = false;
        message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
      }
    }
    LocalDateTime endAt = LocalDateTime.now();
    long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
    SysJobLogEntity log = new SysJobLogEntity();
    log.setTenantId(job.getTenantId());
    log.setJobId(job.getId());
    log.setJobName(job.getJobName());
    log.setJobGroup(job.getJobGroup());
    log.setAttempt(attempt);
    log.setRetryOf(retryOf);
    log.setTriggerType(triggerType);
    log.setInvokeTarget(job.getInvokeTarget());
    log.setSuccess(success ? 1 : 0);
    log.setMessage(truncate(message, MAX_MESSAGE_LENGTH));
    log.setStartAt(startAt);
    log.setEndAt(endAt);
    log.setDurationMs(durationMs);
    jobLogMapper.insert(log);
    UpdateWrapper<SysJobEntity> update =
        new UpdateWrapper<SysJobEntity>()
            .eq("id", job.getId())
            .eq("tenant_id", job.getTenantId())
            .set("last_run_at", endAt)
            .set("updated_at", endAt)
            .set("updated_by", 0L);
    jobMapper.update(null, update);
    job.setLastRunAt(endAt);
    return JobLogView.from(log);
  }

  private void apply(SysJobEntity entity, JobSaveRequest request) {
    String jobName = request.jobName().trim();
    String invokeTarget = request.invokeTarget().trim();
    String cronText = request.cronExpression().trim();
    if (handlerRegistry.find(invokeTarget) == null) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR,
          "未注册的任务处理器：" + invokeTarget + "（可用：" + String.join(", ", handlerRegistry.names()) + "）");
    }
    CronExpression cron;
    try {
      cron = CronExpression.parse(cronText);
    } catch (IllegalArgumentException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "Cron 表达式不合法（Spring 6 段格式）：" + cronText);
    }
    int status = request.status() == null ? 1 : request.status();
    if (status != 0 && status != 1) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "任务状态只能为 0 或 1");
    }
    int concurrentFlag = request.concurrentFlag() == null ? 1 : request.concurrentFlag();
    if (concurrentFlag != 0 && concurrentFlag != 1) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "是否允许并发只能为 0 或 1");
    }
    entity.setJobName(jobName);
    entity.setJobGroup(
        request.jobGroup() == null || request.jobGroup().isBlank()
            ? "DEFAULT"
            : request.jobGroup().trim());
    entity.setInvokeTarget(invokeTarget);
    entity.setCronExpression(cronText);
    entity.setMisfirePolicy(
        request.misfirePolicy() == null || request.misfirePolicy().isBlank()
            ? "DEFAULT"
            : request.misfirePolicy().trim());
    entity.setConcurrentFlag(concurrentFlag);
    entity.setStatus(status);
    entity.setRetryCount(request.retryCount() == null ? 0 : request.retryCount());
    entity.setRetryIntervalSeconds(
        request.retryIntervalSeconds() == null ? 0 : request.retryIntervalSeconds());
    entity.setRemark(request.remark());
    entity.setNextRunAt(status == 1 ? cron.next(LocalDateTime.now()) : null);
  }

  private SysJobEntity requireJob(long id) {
    SysJobEntity job = jobMapper.selectById(id);
    if (job == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "任务不存在或无权访问");
    }
    return job;
  }

  private String truncate(String value, int max) {
    if (value == null) {
      return null;
    }
    return value.length() <= max ? value : value.substring(0, max);
  }

  private String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }

  private long userId() {
    CurrentUser user = TenantContext.get();
    if (user == null) {
      throw new UnauthenticatedException();
    }
    return user.userId();
  }
}
