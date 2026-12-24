package com.enterprise.platform.billing.job;

import com.enterprise.platform.billing.service.BillingSubscriptionService;
import com.enterprise.platform.message.job.JobHandler;
import org.springframework.stereotype.Component;

/** JobScheduler handler for billing.subscription.cycle (activate / auto-renew / expire). */
@Component
public class BillingSubscriptionJobHandler implements JobHandler {

  private final BillingSubscriptionService subscriptionService;

  public BillingSubscriptionJobHandler(BillingSubscriptionService subscriptionService) {
    this.subscriptionService = subscriptionService;
  }

  @Override
  public String name() {
    return "billing.subscription.cycle";
  }

  @Override
  public void execute(JobContext context) {
    BillingSubscriptionService.DueResult result = subscriptionService.processDue();
    if (result.activated() == 0 && result.renewed() == 0 && result.expired() == 0) {
      return;
    }
  }
}
