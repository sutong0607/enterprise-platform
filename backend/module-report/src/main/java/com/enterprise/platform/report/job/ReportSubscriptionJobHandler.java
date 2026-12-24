package com.enterprise.platform.report.job;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.message.job.JobHandler;
import com.enterprise.platform.report.entity.ReportSubscriptionEntity;
import com.enterprise.platform.report.mapper.ReportSubscriptionMapper;
import com.enterprise.platform.report.service.ReportSubscriptionExecutionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * JobScheduler handler for {@code report.subscription}. The scheduler passes its own tenant
 * context; the subscription is looked up by job id and executed as its creator (row policies).
 */
@Component
public class ReportSubscriptionJobHandler implements JobHandler {

  private static final Logger log = LoggerFactory.getLogger(ReportSubscriptionJobHandler.class);

  private final ReportSubscriptionMapper subscriptionMapper;
  private final ReportSubscriptionExecutionService executionService;

  public ReportSubscriptionJobHandler(
      ReportSubscriptionMapper subscriptionMapper,
      ReportSubscriptionExecutionService executionService) {
    this.subscriptionMapper = subscriptionMapper;
    this.executionService = executionService;
  }

  @Override
  public String name() {
    return "report.subscription";
  }

  @Override
  public void execute(JobContext context) {
    ReportSubscriptionEntity subscription =
        subscriptionMapper.selectOne(
            new QueryWrapper<ReportSubscriptionEntity>()
                .eq("tenant_id", context.tenantId())
                .eq("job_id", context.jobId()));
    if (subscription == null) {
      log.warn(
          "report.subscription job {} (tenant {}) has no subscription; skipped",
          context.jobId(),
          context.tenantId());
      return;
    }
    executionService.execute(subscription.getId(), "SCHEDULE");
  }
}
