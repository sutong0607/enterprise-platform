package com.enterprise.platform.message.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Built-in demo handler that completes successfully and records a heartbeat line. */
@Component
public class SystemHeartbeatJobHandler implements JobHandler {

  private static final Logger log = LoggerFactory.getLogger(SystemHeartbeatJobHandler.class);

  @Override
  public String name() {
    return "system.heartbeat";
  }

  @Override
  public void execute(JobContext context) {
    log.info(
        "[JOB heartbeat] tenant={} job={}({}) attempt={} ok",
        context.tenantId(),
        context.jobName(),
        context.jobId(),
        context.attempt());
  }
}
