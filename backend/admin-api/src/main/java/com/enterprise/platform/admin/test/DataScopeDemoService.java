package com.enterprise.platform.admin.test;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.admin.test.DataScopeDemoDtos.CreateRequest;
import com.enterprise.platform.admin.test.DataScopeDemoDtos.CustomerView;
import com.enterprise.platform.admin.test.DataScopeDemoDtos.UpdateRequest;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.datascope.DataScope;
import com.enterprise.platform.iam.datascope.DataScopeCriteria;
import com.enterprise.platform.iam.rbac.entity.SysDeptEntity;
import com.enterprise.platform.iam.rbac.mapper.SysDeptMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dev/test demo for @DataScope over crm_customer. This class is not a business CRM service. */
@Service
public class DataScopeDemoService {

  private final DataScopeCustomerMapper customerMapper;
  private final SysDeptMapper deptMapper;

  public DataScopeDemoService(DataScopeCustomerMapper customerMapper, SysDeptMapper deptMapper) {
    this.customerMapper = customerMapper;
    this.deptMapper = deptMapper;
  }

  @DataScope
  public List<CustomerView> list() {
    QueryWrapper<DataScopeCustomerEntity> wrapper =
        new QueryWrapper<DataScopeCustomerEntity>().orderByAsc("id");
    DataScopeCriteria.apply(wrapper);
    return customerMapper.selectList(wrapper).stream().map(this::toView).toList();
  }

  @DataScope
  public CustomerView get(long id) {
    return toView(requireVisible(id));
  }

  @Transactional
  public CustomerView create(CreateRequest request) {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    if (request.deptId() == null || request.deptId() <= 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "deptId 不能为空且必须为正数");
    }
    Long deptCount =
        deptMapper.selectCount(
            new QueryWrapper<SysDeptEntity>().eq("tenant_id", tenantId).eq("id", request.deptId()));
    if (deptCount == null || deptCount == 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "部门不存在或不属于当前租户");
    }
    long id = IdWorker.getId();
    DataScopeCustomerEntity customer = new DataScopeCustomerEntity();
    customer.setId(id);
    customer.setCustomerNo(
        request.customerNo() == null || request.customerNo().isBlank()
            ? "DS-" + id
            : request.customerNo().trim());
    customer.setCustomerName(request.customerName().trim());
    customer.setDeptId(request.deptId());
    Long currentUserId = TenantContext.getUserId();
    customer.setOwnerId(
        request.ownerId() == null || request.ownerId() <= 0 ? currentUserId : request.ownerId());
    customer.setStatus(1);
    customerMapper.insert(customer);
    return toView(customer);
  }

  @DataScope
  @Transactional
  public CustomerView update(long id, UpdateRequest request) {
    DataScopeCustomerEntity customer = requireVisible(id);
    customer.setCustomerName(request.customerName().trim());
    if (request.status() != null) {
      customer.setStatus(request.status());
    }
    customerMapper.updateById(customer);
    return toView(customer);
  }

  private DataScopeCustomerEntity requireVisible(long id) {
    QueryWrapper<DataScopeCustomerEntity> wrapper =
        new QueryWrapper<DataScopeCustomerEntity>().eq("id", id);
    DataScopeCriteria.apply(wrapper);
    DataScopeCustomerEntity customer = customerMapper.selectOne(wrapper);
    if (customer == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "数据不存在或无权访问");
    }
    return customer;
  }

  private CustomerView toView(DataScopeCustomerEntity customer) {
    return new CustomerView(
        customer.getId(),
        customer.getCustomerNo(),
        customer.getCustomerName(),
        customer.getDeptId(),
        customer.getOwnerId(),
        customer.getCreatedBy(),
        customer.getStatus());
  }
}
