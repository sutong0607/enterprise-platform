package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpFilter;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpSaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpView;
import com.enterprise.platform.crm.entity.CrmContactEntity;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.entity.CrmFollowUpEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.crm.mapper.CrmContactMapper;
import com.enterprise.platform.crm.mapper.CrmCustomerMapper;
import com.enterprise.platform.crm.mapper.CrmFollowUpMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityMapper;
import com.enterprise.platform.iam.datascope.DataScope;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CRM follow-ups: CRUD, customer timeline (descending paged) and side effects on customers. */
@Service
public class CrmFollowUpService {

  private final CrmFollowUpMapper followUpMapper;
  private final CrmCustomerMapper customerMapper;
  private final CrmContactMapper contactMapper;
  private final CrmOpportunityMapper opportunityMapper;
  private final CrmCustomerService customerService;
  private final UserDirectoryService userDirectory;

  public CrmFollowUpService(
      CrmFollowUpMapper followUpMapper,
      CrmCustomerMapper customerMapper,
      CrmContactMapper contactMapper,
      CrmOpportunityMapper opportunityMapper,
      CrmCustomerService customerService,
      UserDirectoryService userDirectory) {
    this.followUpMapper = followUpMapper;
    this.customerMapper = customerMapper;
    this.contactMapper = contactMapper;
    this.opportunityMapper = opportunityMapper;
    this.customerService = customerService;
    this.userDirectory = userDirectory;
  }

  @DataScope
  public PageResult<FollowUpView> list(FollowUpFilter filter) {
    FollowUpFilter f =
        filter == null
            ? new FollowUpFilter(null, null, null, null, null, null, null, null, null)
            : filter;
    QueryWrapper<CrmFollowUpEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId());
    CrmScopeSupport.applyCustomerScope(wrapper, "customer_id");
    if (f.customerId() != null) wrapper.eq("customer_id", f.customerId());
    if (f.opportunityId() != null) wrapper.eq("opportunity_id", f.opportunityId());
    if (f.followUserId() != null) wrapper.eq("follow_user_id", f.followUserId());
    String type = CrmSupport.text(f.followType());
    if (type != null) wrapper.eq("follow_type", CrmSupport.normalizeFollowType(type));
    String keyword = CrmSupport.text(f.keyword());
    if (keyword != null) {
      wrapper.and(w -> w.like("content", keyword).or().like("result", keyword));
    }
    CrmSupport.applyTimeRange(wrapper, "created_at", f.createdStart(), f.createdEnd(), "created");
    wrapper.orderByDesc("created_at").orderByDesc("id");
    Page<CrmFollowUpEntity> query =
        new Page<>(CrmSupport.page(f.page()), CrmSupport.size(f.size()));
    Page<CrmFollowUpEntity> result = followUpMapper.selectPage(query, wrapper);
    return PageResult.of(
        toViews(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  @DataScope
  public PageResult<FollowUpView> timeline(long customerId, Integer page, Integer size) {
    customerService.requireVisible(customerId);
    QueryWrapper<CrmFollowUpEntity> wrapper = new QueryWrapper<>();
    wrapper
        .eq("tenant_id", CrmSupport.tenantId())
        .eq("customer_id", customerId)
        .orderByDesc("created_at")
        .orderByDesc("id");
    Page<CrmFollowUpEntity> query = new Page<>(CrmSupport.page(page), CrmSupport.size(size));
    Page<CrmFollowUpEntity> result = followUpMapper.selectPage(query, wrapper);
    return PageResult.of(
        toViews(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  @DataScope
  public FollowUpView get(long id) {
    return toViews(List.of(requireVisible(id))).get(0);
  }

  @DataScope
  @Transactional
  public FollowUpView create(FollowUpSaveRequest request) {
    CrmCustomerEntity customer = customerService.requireVisible(request.customerId());
    validateRelations(request.customerId(), request.contactId(), request.opportunityId());
    String content = CrmSupport.requiredText(request.content(), "跟进内容");
    if (content.length() > 5000) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "跟进内容不能超过 5000 个字符");
    }
    long followUser = resolveFollowUser(request.followUserId(), CrmSupport.userId());
    CrmFollowUpEntity entity = new CrmFollowUpEntity();
    entity.setTenantId(CrmSupport.tenantId());
    entity.setCustomerId(request.customerId());
    entity.setContactId(request.contactId() == null ? 0L : request.contactId());
    entity.setOpportunityId(request.opportunityId() == null ? 0L : request.opportunityId());
    entity.setFollowUserId(followUser);
    entity.setFollowType(CrmSupport.normalizeFollowType(request.followType()));
    entity.setContent(content);
    entity.setNextFollowAt(CrmSupport.parseTime(request.nextFollowAt(), "nextFollowAt"));
    entity.setResult(CrmSupport.text(request.result()));
    followUpMapper.insert(entity);
    LocalDateTime now = LocalDateTime.now();
    UpdateWrapper<CrmCustomerEntity> touchCustomer =
        new UpdateWrapper<CrmCustomerEntity>()
            .eq("tenant_id", CrmSupport.tenantId())
            .eq("id", customer.getId())
            .eq("deleted", 0)
            .set("last_contact_at", now)
            .set("updated_by", CrmSupport.userId())
            .set("updated_at", now)
            .setSql("version = version + 1");
    customerMapper.update(null, touchCustomer);
    if (entity.getOpportunityId() > 0 && entity.getNextFollowAt() != null) {
      touchOpportunityNextFollow(entity.getOpportunityId(), entity.getNextFollowAt(), now);
    }
    return toViews(List.of(requireVisible(entity.getId()))).get(0);
  }

  @DataScope
  @Transactional
  public FollowUpView update(long id, FollowUpSaveRequest request) {
    CrmFollowUpEntity entity = requireVisible(id);
    if (!entity.getCustomerId().equals(request.customerId())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "跟进记录不可切换到其他客户");
    }
    validateRelations(entity.getCustomerId(), request.contactId(), request.opportunityId());
    String content = CrmSupport.requiredText(request.content(), "跟进内容");
    if (content.length() > 5000) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "跟进内容不能超过 5000 个字符");
    }
    entity.setContactId(request.contactId() == null ? 0L : request.contactId());
    entity.setOpportunityId(request.opportunityId() == null ? 0L : request.opportunityId());
    if (request.followUserId() != null) {
      entity.setFollowUserId(resolveFollowUser(request.followUserId(), entity.getFollowUserId()));
    }
    if (request.followType() != null) {
      entity.setFollowType(CrmSupport.normalizeFollowType(request.followType()));
    }
    entity.setContent(content);
    if (request.nextFollowAt() != null) {
      entity.setNextFollowAt(CrmSupport.parseTime(request.nextFollowAt(), "nextFollowAt"));
    }
    if (request.result() != null) entity.setResult(CrmSupport.text(request.result()));
    int rows = followUpMapper.updateById(entity);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "跟进记录已被修改，请刷新后重试");
    }
    if (entity.getOpportunityId() > 0 && entity.getNextFollowAt() != null) {
      touchOpportunityNextFollow(
          entity.getOpportunityId(), entity.getNextFollowAt(), LocalDateTime.now());
    }
    return toViews(List.of(requireVisible(id))).get(0);
  }

  @DataScope
  @Transactional
  public void delete(long id) {
    CrmFollowUpEntity entity = requireVisible(id);
    followUpMapper.deleteById(entity.getId());
  }

  private CrmFollowUpEntity requireVisible(long id) {
    QueryWrapper<CrmFollowUpEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId()).eq("id", id);
    CrmScopeSupport.applyCustomerScope(wrapper, "customer_id");
    CrmFollowUpEntity entity = followUpMapper.selectOne(wrapper);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "跟进记录不存在或无权访问");
    }
    return entity;
  }

  private void validateRelations(long customerId, Long contactId, Long opportunityId) {
    long tenant = CrmSupport.tenantId();
    if (contactId != null && contactId > 0) {
      CrmContactEntity contact =
          contactMapper.selectOne(
              new QueryWrapper<CrmContactEntity>().eq("tenant_id", tenant).eq("id", contactId));
      if (contact == null || !contact.getCustomerId().equals(customerId)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "联系人不存在或不属于该客户");
      }
    }
    if (opportunityId != null && opportunityId > 0) {
      CrmOpportunityEntity opportunity =
          opportunityMapper.selectOne(
              new QueryWrapper<CrmOpportunityEntity>()
                  .eq("tenant_id", tenant)
                  .eq("id", opportunityId));
      if (opportunity == null || !opportunity.getCustomerId().equals(customerId)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "商机不存在或不属于该客户");
      }
    }
  }

  private long resolveFollowUser(Long requested, long fallback) {
    long user = requested == null || requested <= 0 ? fallback : requested;
    if (user <= 0 || !userDirectory.existsActiveUser(user)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "跟进人不存在或未启用：" + user);
    }
    return user;
  }

  private void touchOpportunityNextFollow(
      long opportunityId, LocalDateTime nextFollowAt, LocalDateTime now) {
    UpdateWrapper<CrmOpportunityEntity> update =
        new UpdateWrapper<CrmOpportunityEntity>()
            .eq("tenant_id", CrmSupport.tenantId())
            .eq("id", opportunityId)
            .eq("deleted", 0)
            .set("next_follow_at", nextFollowAt)
            .set("updated_by", CrmSupport.userId())
            .set("updated_at", now)
            .setSql("version = version + 1");
    opportunityMapper.update(null, update);
  }

  private List<FollowUpView> toViews(List<CrmFollowUpEntity> rows) {
    Set<Long> customerIds = new LinkedHashSet<>();
    Set<Long> contactIds = new LinkedHashSet<>();
    Set<Long> opportunityIds = new LinkedHashSet<>();
    Set<Long> userIds = new LinkedHashSet<>();
    for (CrmFollowUpEntity row : rows) {
      customerIds.add(row.getCustomerId());
      if (row.getContactId() != null && row.getContactId() > 0) contactIds.add(row.getContactId());
      if (row.getOpportunityId() != null && row.getOpportunityId() > 0) {
        opportunityIds.add(row.getOpportunityId());
      }
      userIds.add(row.getFollowUserId());
      userIds.add(row.getCreatedBy());
    }
    Map<Long, String> customerNames = new HashMap<>();
    if (!customerIds.isEmpty()) {
      for (CrmCustomerEntity c :
          customerMapper.selectList(
              new QueryWrapper<CrmCustomerEntity>()
                  .eq("tenant_id", CrmSupport.tenantId())
                  .in("id", customerIds))) {
        customerNames.put(c.getId(), c.getCustomerName());
      }
    }
    Map<Long, String> contactNames = new HashMap<>();
    if (!contactIds.isEmpty()) {
      for (CrmContactEntity c :
          contactMapper.selectList(
              new QueryWrapper<CrmContactEntity>()
                  .eq("tenant_id", CrmSupport.tenantId())
                  .in("id", contactIds))) {
        contactNames.put(c.getId(), c.getContactName());
      }
    }
    Map<Long, String> opportunityNames = new HashMap<>();
    if (!opportunityIds.isEmpty()) {
      for (CrmOpportunityEntity o :
          opportunityMapper.selectList(
              new QueryWrapper<CrmOpportunityEntity>()
                  .eq("tenant_id", CrmSupport.tenantId())
                  .in("id", opportunityIds))) {
        opportunityNames.put(o.getId(), o.getOpportunityName());
      }
    }
    Map<Long, String> userNames = userDirectory.displayNames(userIds);
    return rows.stream()
        .map(
            e ->
                CrmViews.followUp(
                    e,
                    customerNames.get(e.getCustomerId()),
                    contactNames.get(e.getContactId()),
                    opportunityNames.get(e.getOpportunityId()),
                    userNames.get(e.getFollowUserId())))
        .toList();
  }
}
