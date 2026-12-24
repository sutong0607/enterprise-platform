package com.enterprise.platform.workflow.job;

import com.enterprise.platform.message.job.JobHandler;
import com.enterprise.platform.workflow.service.WorkflowTimeoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** JobHandler for the seeded job: scans due workflow nodes and handles timeout actions. */
@Component
public class WorkflowTimeoutJobHandler implements JobHandler {

  private static final Logger log = LoggerFactory.getLogger(WorkflowTimeoutJobHandler.class);

  private final WorkflowTimeoutService timeoutService;

  public WorkflowTimeoutJobHandler(WorkflowTimeoutService timeoutService) {
    this.timeoutService = timeoutService;
  }

  @Override
  public String name() {
    return "workflow.timeout.scan";
  }

  @Override
  public void execute(JobContext context) {
    int handled = timeoutService.scanDue();
    log.info(
        "[JOB workflow.timeout.scan] tenant={} attempt={} handled={}",
        context.tenantId(),
        context.attempt(),
        handled);
  }
}
