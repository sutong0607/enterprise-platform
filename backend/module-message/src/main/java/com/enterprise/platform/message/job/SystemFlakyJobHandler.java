package com.enterprise.platform.message.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Built-in retry drill handler: attempt 1 always fails, attempt >= 2 succeeds. Used for the manual
 * retry acceptance scenario (the seeded job has retry_count=0 so the first trigger fails).
 */
@Component
public class SystemFlakyJobHandler implements JobHandler {

  private static final Logger log = LoggerFactory.getLogger(SystemFlakyJobHandler.class);

  @Override
  public String name() {
    return "system.flaky";
  }

  @Override
  public void execute(JobContext context) {
    if (context.attempt() <= 1) {
      throw new IllegalStateException("模拟失败：首次执行失败，可手动重试");
    }
    log.info(
        "[JOB flaky] tenant={} job={} attempt={} recovered",
        context.tenantId(),
        context.jobName(),
        context.attempt());
  }
}
