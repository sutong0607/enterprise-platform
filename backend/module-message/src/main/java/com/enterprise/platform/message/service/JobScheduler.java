package com.enterprise.platform.message.service;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.message.config.MessageProperties;
import com.enterprise.platform.message.entity.SysJobEntity;
import com.enterprise.platform.message.mapper.SysJobMapper;
import jakarta.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

/**
 * Lightweight scheduler: one daemon thread polls sys_job every configured interval, computes
 * next_run_at with Spring CronExpression, and runs due jobs through JobService (which writes
 * sys_job_log). Enabled jobs without next_run_at are initialized without immediate execution.
 */
@Component
@ConditionalOnProperty(
    name = "platform.message.scheduler-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class JobScheduler {

  private static final Logger log = LoggerFactory.getLogger(JobScheduler.class);

  private final SysJobMapper jobMapper;
  private final JobService jobService;
  private final MessageProperties properties;
  private final AtomicBoolean started = new AtomicBoolean(false);
  private ScheduledExecutorService executor;

  public JobScheduler(SysJobMapper jobMapper, JobService jobService, MessageProperties properties) {
    this.jobMapper = jobMapper;
    this.jobService = jobService;
    this.properties = properties;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void start() {
    if (!started.compareAndSet(false, true)) {
      return;
    }
    long interval = Math.max(1000L, properties.pollIntervalMs());
    executor =
        Executors.newSingleThreadScheduledExecutor(
            runnable -> {
              Thread thread = new Thread(runnable, "platform-job-scheduler");
              thread.setDaemon(true);
              return thread;
            });
    executor.scheduleWithFixedDelay(this::tickSafe, interval, interval, TimeUnit.MILLISECONDS);
    log.info("Lightweight job scheduler started, poll interval={}ms", interval);
  }

  private void tickSafe() {
    try {
      tick();
    } catch (Throwable ex) {
      log.warn("Job scheduler tick failed: {}", ex.getMessage(), ex);
    }
  }

  void tick() {
    LocalDateTime now = LocalDateTime.now();
    for (SysJobEntity job : jobMapper.selectEnabledJobsMissingNextRun()) {
      LocalDateTime next = nextRun(job, now);
      if (next != null) {
        updateNextRun(job, next);
      }
    }
    int due = 0;
    for (SysJobEntity job : jobMapper.selectDueJobs(now)) {
      due++;
      LocalDateTime next = nextRun(job, now);
      if (next == null) {
        updateNextRun(job, null);
        continue;
      }
      // Advance next_run_at before execution so a slow job does not run twice for one slot.
      updateNextRun(job, next);
      TenantContext.Snapshot snapshot =
          TenantContext.Snapshot.from(new CurrentUser(0L, job.getTenantId(), "job-scheduler"));
      try {
        TenantContext.runWith(
            snapshot,
            () -> {
              try {
                jobService.executeScheduled(job.getId());
              } catch (RuntimeException ex) {
                log.warn(
                    "Scheduled job {}({}) failed to run: {}",
                    job.getJobName(),
                    job.getId(),
                    ex.getMessage());
              }
            });
      } finally {
        TenantContext.clear();
      }
    }
    if (due > 0) {
      log.info("Job scheduler executed {} due job(s)", due);
    }
  }

  private LocalDateTime nextRun(SysJobEntity job, LocalDateTime after) {
    try {
      return CronExpression.parse(job.getCronExpression()).next(after);
    } catch (RuntimeException ex) {
      log.warn("Invalid cron for job {}({}): {}", job.getJobName(), job.getId(), ex.getMessage());
      return null;
    }
  }

  private void updateNextRun(SysJobEntity job, LocalDateTime next) {
    TenantContext.Snapshot snapshot =
        TenantContext.Snapshot.from(new CurrentUser(0L, job.getTenantId(), "job-scheduler"));
    try {
      TenantContext.runWith(
          snapshot,
          () -> {
            UpdateWrapper<SysJobEntity> update =
                new UpdateWrapper<SysJobEntity>()
                    .eq("id", job.getId())
                    .eq("tenant_id", job.getTenantId())
                    .set("next_run_at", next)
                    .set("updated_at", LocalDateTime.now());
            jobMapper.update(null, update);
          });
    } finally {
      TenantContext.clear();
    }
  }

  @PreDestroy
  public void stop() {
    if (executor != null) {
      executor.shutdownNow();
    }
  }
}
