package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.crm.dto.CrmDtos.ContactFilter;
import com.enterprise.platform.crm.dto.CrmDtos.ContactSaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.ContactView;
import com.enterprise.platform.crm.entity.CrmContactEntity;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.mapper.CrmContactMapper;
import com.enterprise.platform.crm.mapper.CrmCustomerMapper;
import com.enterprise.platform.iam.datascope.DataScope;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CRM contacts, always attached to a data-scope-visible customer. */
@Service
public class CrmContactService {

  private final CrmContactMapper contactMapper;
  private final CrmCustomerMapper customerMapper;
  private final CrmCustomerService customerService;

  public CrmContactService(
      CrmContactMapper contactMapper,
      CrmCustomerMapper customerMapper,
      CrmCustomerService customerService) {
    this.contactMapper = contactMapper;
    this.customerMapper = customerMapper;
    this.customerService = customerService;
  }

  @DataScope
  public PageResult<ContactView> list(ContactFilter filter) {
    ContactFilter f = filter == null ? new ContactFilter(null, null, null, null, null) : filter;
    QueryWrapper<CrmContactEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId());
    CrmScopeSupport.applyCustomerScope(wrapper, "customer_id");
    if (f.customerId() != null) wrapper.eq("customer_id", f.customerId());
    if (f.isPrimary() != null) wrapper.eq("is_primary", f.isPrimary());
    String keyword = CrmSupport.text(f.keyword());
    if (keyword != null) {
      wrapper.and(
          w ->
              w.like("contact_name", keyword)
                  .or()
                  .like("mobile", keyword)
                  .or()
                  .like("email", keyword)
                  .or()
                  .like("title", keyword));
    }
    wrapper.orderByDesc("is_primary").orderByDesc("created_at").orderByDesc("id");
    Page<CrmContactEntity> query = new Page<>(CrmSupport.page(f.page()), CrmSupport.size(f.size()));
    Page<CrmContactEntity> result = contactMapper.selectPage(query, wrapper);
    return PageResult.of(
        toViews(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  @DataScope
  public ContactView get(long id) {
    return toView(requireVisible(id));
  }

  @DataScope
  @Transactional
  public ContactView create(ContactSaveRequest request) {
    customerService.requireVisible(request.customerId());
    String name = CrmSupport.requiredText(request.contactName(), "联系人姓名");
    if (name.length() > 128) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "联系人姓名不能超过 128 个字符");
    }
    CrmContactEntity entity = new CrmContactEntity();
    entity.setTenantId(CrmSupport.tenantId());
    entity.setCustomerId(request.customerId());
    entity.setContactName(name);
    entity.setTitle(CrmSupport.text(request.title()));
    entity.setMobile(CrmSupport.text(request.mobile()));
    entity.setEmail(CrmSupport.text(request.email()));
    entity.setGender(gender(request.gender(), 0));
    int primary = primary(request.isPrimary(), 0);
    entity.setIsPrimary(primary);
    entity.setRemark(CrmSupport.text(request.remark()));
    if (primary == 1) {
      clearOtherPrimary(request.customerId(), null);
    }
    contactMapper.insert(entity);
    return toView(requireVisible(entity.getId()));
  }

  @DataScope
  @Transactional
  public ContactView update(long id, ContactSaveRequest request) {
    CrmContactEntity entity = requireVisible(id);
    if (!entity.getCustomerId().equals(request.customerId())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "联系人不可切换到其他客户");
    }
    String name = CrmSupport.requiredText(request.contactName(), "联系人姓名");
    if (name.length() > 128) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "联系人姓名不能超过 128 个字符");
    }
    entity.setContactName(name);
    entity.setTitle(CrmSupport.text(request.title()));
    entity.setMobile(CrmSupport.text(request.mobile()));
    entity.setEmail(CrmSupport.text(request.email()));
    if (request.gender() != null) entity.setGender(gender(request.gender(), 0));
    if (request.isPrimary() != null) {
      int primary = primary(request.isPrimary(), 0);
      if (primary == 1) clearOtherPrimary(entity.getCustomerId(), id);
      entity.setIsPrimary(primary);
    }
    entity.setRemark(CrmSupport.text(request.remark()));
    int rows = contactMapper.updateById(entity);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "联系人已被修改，请刷新后重试");
    }
    return toView(requireVisible(id));
  }

  @DataScope
  @Transactional
  public void delete(long id) {
    CrmContactEntity entity = requireVisible(id);
    contactMapper.deleteById(entity.getId());
  }

  private CrmContactEntity requireVisible(long id) {
    QueryWrapper<CrmContactEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId()).eq("id", id);
    CrmScopeSupport.applyCustomerScope(wrapper, "customer_id");
    CrmContactEntity entity = contactMapper.selectOne(wrapper);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "联系人不存在或无权访问");
    }
    return entity;
  }

  private void clearOtherPrimary(long customerId, Long excludeId) {
    UpdateWrapper<CrmContactEntity> update =
        new UpdateWrapper<CrmContactEntity>()
            .eq("tenant_id", CrmSupport.tenantId())
            .eq("customer_id", customerId)
            .eq("deleted", 0)
            .eq("is_primary", 1)
            .set("is_primary", 0);
    if (excludeId != null) update.ne("id", excludeId);
    contactMapper.update(null, update);
  }

  private int gender(Integer raw, int fallback) {
    int value = raw == null ? fallback : raw;
    if (value < 0 || value > 2) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "gender 只能为 0/1/2");
    }
    return value;
  }

  private int primary(Integer raw, int fallback) {
    int value = raw == null ? fallback : raw;
    if (value != 0 && value != 1) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "isPrimary 只能为 0 或 1");
    }
    return value;
  }

  private ContactView toView(CrmContactEntity entity) {
    return toViews(List.of(entity)).get(0);
  }

  private List<ContactView> toViews(List<CrmContactEntity> rows) {
    Set<Long> customerIds = new LinkedHashSet<>();
    for (CrmContactEntity row : rows) customerIds.add(row.getCustomerId());
    Map<Long, String> names = new HashMap<>();
    if (!customerIds.isEmpty()) {
      for (CrmCustomerEntity customer :
          customerMapper.selectList(
              new QueryWrapper<CrmCustomerEntity>()
                  .eq("tenant_id", CrmSupport.tenantId())
                  .in("id", customerIds))) {
        names.put(customer.getId(), customer.getCustomerName());
      }
    }
    return rows.stream().map(e -> CrmViews.contact(e, names.get(e.getCustomerId()))).toList();
  }
}
