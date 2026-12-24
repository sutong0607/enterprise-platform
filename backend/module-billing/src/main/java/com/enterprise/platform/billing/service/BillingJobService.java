package com.enterprise.platform.billing.service;

import com.enterprise.platform.billing.dto.BillingDtos.BillingJobView;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.message.dto.MessageDtos.JobSaveRequest;
import com.enterprise.platform.message.dto.MessageDtos.JobView;
import com.enterprise.platform.message.service.JobService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Ensures the per-tenant billing cycle jobs exist in sys_job, reusing the Stage 7 JobService /
 * JobScheduler (no XXL-JOB / Spring Cloud). Jobs can then be executed by the platform scheduler or
 * triggered on demand through /ops/jobs/{id}/execute.
 */
@Service
public class BillingJobService {

  private static final String SUBSCRIPTION_TARGET = "billing.subscription.cycle";
  private static final String BILL_TARGET = "billing.bill.cycle";

  private final JobService jobService;

  public BillingJobService(JobService jobService) {
    this.jobService = jobService;
  }

  public List<BillingJobView> ensure() {
    Map<String, String[]> definitions = new LinkedHashMap<>();
    definitions.put(SUBSCRIPTION_TARGET, new String[] {"计费-订阅周期任务", "0 */5 * * * *"});
    definitions.put(BILL_TARGET, new String[] {"计费-账单周期任务", "0 5 0 * * *"});
    Map<String, JobView> existing = new LinkedHashMap<>();
    for (JobView view : existingJobs()) {
      existing.put(view.invokeTarget(), view);
    }
    List<BillingJobView> result = new ArrayList<>();
    for (Map.Entry<String, String[]> entry : definitions.entrySet()) {
      String target = entry.getKey();
      JobView job = existing.get(target);
      if (job == null) {
        job =
            jobService.create(
                new JobSaveRequest(
                    entry.getValue()[0],
                    "billing",
                    target,
                    entry.getValue()[1],
                    "3",
                    0,
                    1,
                    0,
                    0,
                    "计费模块周期任务，由 Stage 7 JobScheduler 调度"));
      }
      result.add(
          new BillingJobView(
              job.id(), job.jobName(), job.invokeTarget(), job.cronExpression(), job.status()));
    }
    return result;
  }

  public List<BillingJobView> list() {
    return existingJobs().stream()
        .map(
            j ->
                new BillingJobView(
                    j.id(), j.jobName(), j.invokeTarget(), j.cronExpression(), j.status()))
        .toList();
  }

  private List<JobView> existingJobs() {
    PageResult<JobView> page = jobService.list(1, 100, "billing.", null);
    List<JobView> result = new ArrayList<>();
    for (JobView view : page.list()) {
      if (SUBSCRIPTION_TARGET.equals(view.invokeTarget())
          || BILL_TARGET.equals(view.invokeTarget())) {
        result.add(view);
      }
    }
    return result;
  }
}
