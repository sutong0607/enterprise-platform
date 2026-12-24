package com.enterprise.platform.workflow.service;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.workflow.entity.WfNodeExecEntity;
import com.enterprise.platform.workflow.mapper.WfNodeExecMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Scans due RUNNING approval nodes across all tenants and invokes engine timeout handling with an
 * explicit TenantContext snapshot per node. Invoked by the workflow.timeout.scan JobHandler.
 */
@Service
public class WorkflowTimeoutService {

  private static final Logger log = LoggerFactory.getLogger(WorkflowTimeoutService.class);

  private final WfNodeExecMapper nodeExecMapper;
  private final WorkflowEngineService engineService;

  public WorkflowTimeoutService(
      WfNodeExecMapper nodeExecMapper, WorkflowEngineService engineService) {
    this.nodeExecMapper = nodeExecMapper;
    this.engineService = engineService;
  }

  /** Returns the number of due nodes for which timeout handling was executed without error. */
  public int scanDue() {
    List<WfNodeExecEntity> due = nodeExecMapper.selectDue(LocalDateTime.now());
    if (due.isEmpty()) return 0;
    AtomicInteger handled = new AtomicInteger();
    for (WfNodeExecEntity node : due) {
      TenantContext.runWith(
          TenantContext.Snapshot.from(new CurrentUser(0L, node.getTenantId(), "workflow-timeout")),
          () -> {
            try {
              engineService.handleTimeout(node.getId());
              handled.incrementAndGet();
            } catch (RuntimeException ex) {
              log.warn(
                  "Workflow timeout handling failed for nodeExec {}: {}",
                  node.getId(),
                  ex.getMessage());
            }
          });
    }
    return handled.get();
  }
}
