package com.enterprise.platform.billing.job;

import com.enterprise.platform.billing.service.BillingBillService;
import com.enterprise.platform.message.job.JobHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** JobScheduler handler for billing.bill.cycle: generate bills for completed billing periods. */
@Component
public class BillingBillJobHandler implements JobHandler {

  private static final Logger log = LoggerFactory.getLogger(BillingBillJobHandler.class);

  private final BillingBillService billService;

  public BillingBillJobHandler(BillingBillService billService) {
    this.billService = billService;
  }

  @Override
  public String name() {
    return "billing.bill.cycle";
  }

  @Override
  public void execute(JobContext context) {
    int created = billService.generateDue();
    if (created > 0) {
      log.info("Billing bill cycle created {} bill(s) for tenant {}", created, context.tenantId());
    }
  }
}
