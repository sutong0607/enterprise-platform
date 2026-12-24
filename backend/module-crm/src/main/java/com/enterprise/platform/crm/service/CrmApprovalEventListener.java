package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.enterprise.platform.crm.entity.CrmOpportunityApprovalEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.crm.mapper.CrmOpportunityApprovalMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityMapper;
import com.enterprise.platform.workflow.event.WorkflowEvent;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Writes workflow approval outcomes (approved/rejected/canceled) back to CRM approval rows. */
@Component
public class CrmApprovalEventListener {

  private static final Logger log = LoggerFactory.getLogger(CrmApprovalEventListener.class);
  private static final String BUSINESS_PREFIX = "CRM-OPP-";

  private final CrmOpportunityApprovalMapper approvalMapper;
  private final CrmOpportunityMapper opportunityMapper;

  public CrmApprovalEventListener(
      CrmOpportunityApprovalMapper approvalMapper, CrmOpportunityMapper opportunityMapper) {
    this.approvalMapper = approvalMapper;
    this.opportunityMapper = opportunityMapper;
  }

  @EventListener
  public void onWorkflowEvent(WorkflowEvent event) {
    if (event == null
        || event.instanceId() == null
        || event.businessKey() == null
        || !event.businessKey().startsWith(BUSINESS_PREFIX)) {
      return;
    }
    String status =
        switch (event.type()) {
          case "INSTANCE_APPROVED" -> "APPROVED";
          case "INSTANCE_REJECTED" -> "REJECTED";
          case "INSTANCE_CANCELED" -> "CANCELED";
          default -> null;
        };
    if (status == null) return;
    try {
      long tenant = event.tenantId();
      LocalDateTime now = LocalDateTime.now();
      UpdateWrapper<CrmOpportunityApprovalEntity> update =
          new UpdateWrapper<CrmOpportunityApprovalEntity>()
              .eq("tenant_id", tenant)
              .eq("instance_id", event.instanceId())
              .eq("deleted", 0)
              .set("status", status)
              .set("updated_at", now);
      if (event.actorId() != null) update.set("updated_by", event.actorId());
      int updated = approvalMapper.update(null, update);
      if (updated == 0) return;
      List<CrmOpportunityApprovalEntity> rows =
          approvalMapper.selectList(
              new QueryWrapper<CrmOpportunityApprovalEntity>()
                  .eq("tenant_id", tenant)
                  .eq("instance_id", event.instanceId())
                  .eq("deleted", 0));
      for (CrmOpportunityApprovalEntity row : rows) {
        UpdateWrapper<CrmOpportunityEntity> opportunityUpdate =
            new UpdateWrapper<CrmOpportunityEntity>()
                .eq("tenant_id", tenant)
                .eq("id", row.getOpportunityId())
                .eq("approval_instance_id", event.instanceId())
                .eq("deleted", 0)
                .set("approval_status", status)
                .set("updated_at", now)
                .setSql("version = version + 1");
        if (event.actorId() != null) opportunityUpdate.set("updated_by", event.actorId());
        opportunityMapper.update(null, opportunityUpdate);
      }
    } catch (Exception ex) {
      // A CRM write-back failure must never break the workflow transaction.
      log.warn(
          "CRM approval status write-back failed: instance={} type={}",
          event.instanceId(),
          event.type(),
          ex);
    }
  }
}
