package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.crm.dto.CrmDtos.ApprovalSubmitRequest;
import com.enterprise.platform.crm.dto.CrmDtos.ApprovalView;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityApprovalEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.crm.mapper.CrmOpportunityApprovalMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityMapper;
import com.enterprise.platform.iam.datascope.DataScope;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceDetailView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceStartRequest;
import com.enterprise.platform.workflow.service.WorkflowEngineService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRM → workflow linkage: submits contract/discount approvals through the workflow engine with
 * formKey + businessKey (form engine validates data, $form.* conditions and FORM_FIELD approvers
 * keep working). Approval status is written back by {@link CrmApprovalEventListener}.
 */
@Service
public class CrmApprovalService {

  private final CrmOpportunityApprovalMapper approvalMapper;
  private final CrmOpportunityMapper opportunityMapper;
  private final CrmOpportunityService opportunityService;
  private final CrmCustomerService customerService;
  private final WorkflowEngineService workflowEngineService;
  private final UserDirectoryService userDirectory;

  public CrmApprovalService(
      CrmOpportunityApprovalMapper approvalMapper,
      CrmOpportunityMapper opportunityMapper,
      CrmOpportunityService opportunityService,
      CrmCustomerService customerService,
      WorkflowEngineService workflowEngineService,
      UserDirectoryService userDirectory) {
    this.approvalMapper = approvalMapper;
    this.opportunityMapper = opportunityMapper;
    this.opportunityService = opportunityService;
    this.customerService = customerService;
    this.workflowEngineService = workflowEngineService;
    this.userDirectory = userDirectory;
  }

  @DataScope
  public List<ApprovalView> listByOpportunity(long opportunityId) {
    opportunityService.requireVisible(opportunityId);
    List<CrmOpportunityApprovalEntity> rows =
        approvalMapper.selectList(
            new QueryWrapper<CrmOpportunityApprovalEntity>()
                .eq("tenant_id", CrmSupport.tenantId())
                .eq("opportunity_id", opportunityId)
                .orderByDesc("created_at")
                .orderByDesc("id"));
    return toViews(rows);
  }

  @DataScope
  @Transactional
  public ApprovalView submit(long opportunityId, ApprovalSubmitRequest request) {
    CrmOpportunityEntity opportunity = opportunityService.requireVisible(opportunityId);
    if (!"OPEN".equals(opportunity.getStatus())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "已结束的商机不可发起审批");
    }
    Long running =
        approvalMapper.selectCount(
            new QueryWrapper<CrmOpportunityApprovalEntity>()
                .eq("tenant_id", CrmSupport.tenantId())
                .eq("opportunity_id", opportunityId)
                .eq("status", "RUNNING"));
    if (running != null && running > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该商机已有审批中的申请，请等待处理完成");
    }
    CrmCustomerEntity customer = customerService.requireVisible(opportunity.getCustomerId());

    Map<String, Object> formData = new LinkedHashMap<>();
    formData.put("opportunityId", opportunityId);
    formData.put("opportunityName", opportunity.getOpportunityName());
    formData.put("customerId", opportunity.getCustomerId());
    formData.put("customerName", customer.getCustomerName());
    formData.put("amount", opportunity.getAmount());
    formData.put("discountRate", request.discountRate());
    formData.put("contractNo", CrmSupport.text(request.contractNo()));
    formData.put("contractAmount", request.contractAmount());
    formData.put("remark", CrmSupport.text(request.remark()));
    if (request.formData() != null) formData.putAll(request.formData());

    Map<String, Object> variables = new LinkedHashMap<>();
    variables.put("opportunityId", opportunityId);
    variables.put("customerId", opportunity.getCustomerId());
    variables.put("ownerId", opportunity.getOwnerId());
    variables.put("deptId", opportunity.getDeptId());
    variables.put("amount", opportunity.getAmount());
    variables.put("discountRate", request.discountRate());

    String businessKey = "CRM-OPP-" + opportunityId + "-" + IdWorker.getId();
    String title = "商机审批：" + opportunity.getOpportunityName();
    if (title.length() > 255) title = title.substring(0, 255);
    InstanceDetailView detail =
        workflowEngineService.start(
            new InstanceStartRequest(
                request.defKey().trim(),
                businessKey,
                "CRM_OPPORTUNITY",
                title,
                formData,
                variables,
                request.formKey().trim(),
                request.formVersion()));
    long instanceId = detail.instance().id();
    String status = detail.instance().status();

    CrmOpportunityApprovalEntity entity = new CrmOpportunityApprovalEntity();
    entity.setTenantId(CrmSupport.tenantId());
    entity.setOpportunityId(opportunityId);
    entity.setInstanceId(instanceId);
    entity.setDefKey(request.defKey().trim());
    entity.setFormKey(request.formKey().trim());
    entity.setBusinessKey(businessKey);
    entity.setDiscountRate(request.discountRate());
    entity.setContractNo(CrmSupport.text(request.contractNo()));
    entity.setContractAmount(request.contractAmount());
    entity.setStatus(status);
    entity.setRemark(CrmSupport.text(request.remark()));
    approvalMapper.insert(entity);

    opportunity.setApprovalStatus(status);
    opportunity.setApprovalInstanceId(instanceId);
    if (request.discountRate() != null) opportunity.setDiscountRate(request.discountRate());
    if (request.contractNo() != null)
      opportunity.setContractNo(CrmSupport.text(request.contractNo()));
    if (request.contractAmount() != null) opportunity.setContractAmount(request.contractAmount());
    int rows = opportunityMapper.updateById(opportunity);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "商机已被修改，请刷新后重试");
    }
    return toViews(List.of(approvalMapper.selectById(entity.getId()))).get(0);
  }

  private List<ApprovalView> toViews(List<CrmOpportunityApprovalEntity> rows) {
    Map<Long, String> names =
        userDirectory.displayNames(
            rows.stream().map(CrmOpportunityApprovalEntity::getCreatedBy).toList());
    return rows.stream().map(r -> CrmViews.approval(r, names.get(r.getCreatedBy()))).toList();
  }
}
