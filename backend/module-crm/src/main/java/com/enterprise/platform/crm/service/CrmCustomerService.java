package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.crm.dto.CrmDtos.AssignRequest;
import com.enterprise.platform.crm.dto.CrmDtos.BatchFailure;
import com.enterprise.platform.crm.dto.CrmDtos.BatchResult;
import com.enterprise.platform.crm.dto.CrmDtos.ContactView;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerDetailView;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerFilter;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerOption;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerSaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.CustomerView;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpView;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityView;
import com.enterprise.platform.crm.dto.CrmDtos.TransferView;
import com.enterprise.platform.crm.entity.CrmContactEntity;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.entity.CrmCustomerTransferEntity;
import com.enterprise.platform.crm.entity.CrmFollowUpEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.crm.mapper.CrmContactMapper;
import com.enterprise.platform.crm.mapper.CrmCustomerMapper;
import com.enterprise.platform.crm.mapper.CrmCustomerTransferMapper;
import com.enterprise.platform.crm.mapper.CrmFollowUpMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityMapper;
import com.enterprise.platform.iam.datascope.DataScope;
import com.enterprise.platform.iam.datascope.DataScopeCriteria;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRM customers: data-scoped listing, advanced filters, CRUD, assignment/transfer and batch ops.
 */
@Service
public class CrmCustomerService {

  static final CustomerFilter EMPTY_FILTER =
      new CustomerFilter(
          null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
          null);

  private static final Map<String, String> SORTS =
      Map.of(
          "createdAt", "created_at",
          "updatedAt", "updated_at",
          "lastContactAt", "last_contact_at",
          "customerName", "customer_name",
          "customerLevel", "customer_level",
          "ownerId", "owner_id");

  private final CrmCustomerMapper customerMapper;
  private final CrmContactMapper contactMapper;
  private final CrmOpportunityMapper opportunityMapper;
  private final CrmFollowUpMapper followUpMapper;
  private final CrmCustomerTransferMapper transferMapper;
  private final UserDirectoryService userDirectory;
  private final CrmSearchSync searchSync;

  public CrmCustomerService(
      CrmCustomerMapper customerMapper,
      CrmContactMapper contactMapper,
      CrmOpportunityMapper opportunityMapper,
      CrmFollowUpMapper followUpMapper,
      CrmCustomerTransferMapper transferMapper,
      UserDirectoryService userDirectory,
      CrmSearchSync searchSync) {
    this.customerMapper = customerMapper;
    this.contactMapper = contactMapper;
    this.opportunityMapper = opportunityMapper;
    this.followUpMapper = followUpMapper;
    this.transferMapper = transferMapper;
    this.userDirectory = userDirectory;
    this.searchSync = searchSync;
  }

  // ------------------------------------------------------------------ queries

  @DataScope
  public PageResult<CustomerView> list(CustomerFilter filter) {
    CustomerFilter f = filter == null ? EMPTY_FILTER : filter;
    QueryWrapper<CrmCustomerEntity> wrapper = buildWrapper(f);
    applyOrder(wrapper, f.sortBy(), f.sortOrder());
    Page<CrmCustomerEntity> query =
        new Page<>(CrmSupport.page(f.page()), CrmSupport.size(f.size()));
    Page<CrmCustomerEntity> result = customerMapper.selectPage(query, wrapper);
    return PageResult.of(
        toViews(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  @DataScope
  public List<CustomerView> exportViews(CustomerFilter filter) {
    CustomerFilter f = filter == null ? EMPTY_FILTER : filter;
    QueryWrapper<CrmCustomerEntity> wrapper = buildWrapper(f);
    applyOrder(wrapper, f.sortBy(), f.sortOrder());
    wrapper.last("LIMIT 50000");
    return toViews(customerMapper.selectList(wrapper));
  }

  @DataScope
  public List<CustomerOption> options(String keyword) {
    QueryWrapper<CrmCustomerEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId());
    DataScopeCriteria.apply(wrapper);
    String kw = CrmSupport.text(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("customer_name", kw).or().like("customer_no", kw));
    }
    wrapper.orderByDesc("updated_at").orderByDesc("id");
    wrapper.last("LIMIT 200");
    return customerMapper.selectList(wrapper).stream()
        .map(
            e ->
                new CustomerOption(
                    e.getId(),
                    e.getCustomerNo(),
                    e.getCustomerName(),
                    e.getOwnerId(),
                    e.getDeptId()))
        .toList();
  }

  @DataScope
  public CustomerDetailView get(long id) {
    CrmCustomerEntity entity = requireVisible(id);
    long tenant = CrmSupport.tenantId();
    List<CrmContactEntity> contactRows =
        contactMapper.selectList(
            new QueryWrapper<CrmContactEntity>()
                .eq("tenant_id", tenant)
                .eq("customer_id", id)
                .orderByDesc("is_primary")
                .orderByDesc("created_at")
                .orderByDesc("id")
                .last("LIMIT 200"));
    List<CrmOpportunityEntity> oppRows =
        opportunityMapper.selectList(
            new QueryWrapper<CrmOpportunityEntity>()
                .eq("tenant_id", tenant)
                .eq("customer_id", id)
                .orderByDesc("updated_at")
                .orderByDesc("id")
                .last("LIMIT 20"));
    List<CrmFollowUpEntity> followRows =
        followUpMapper.selectList(
            new QueryWrapper<CrmFollowUpEntity>()
                .eq("tenant_id", tenant)
                .eq("customer_id", id)
                .orderByDesc("created_at")
                .orderByDesc("id")
                .last("LIMIT 20"));
    List<CrmCustomerTransferEntity> transferRows =
        transferMapper.selectList(
            new QueryWrapper<CrmCustomerTransferEntity>()
                .eq("tenant_id", tenant)
                .eq("customer_id", id)
                .orderByDesc("created_at")
                .orderByDesc("id")
                .last("LIMIT 50"));

    Map<Long, String> contactNames = new HashMap<>();
    for (CrmContactEntity c : contactRows) contactNames.put(c.getId(), c.getContactName());
    Map<Long, String> oppNames = new HashMap<>();
    for (CrmOpportunityEntity o : oppRows) oppNames.put(o.getId(), o.getOpportunityName());
    Map<Long, String> userNames =
        userDirectory.displayNames(
            collect(ownerIdsOfOpportunities(oppRows), followUserIds(followRows)));
    Map<Long, String> deptNames = userDirectory.deptNames(deptIdsOfOpportunities(oppRows));

    List<ContactView> contacts =
        contactRows.stream().map(c -> CrmViews.contact(c, entity.getCustomerName())).toList();
    List<OpportunityView> opportunities =
        oppRows.stream()
            .map(
                o ->
                    CrmViews.opportunity(
                        o,
                        entity.getCustomerName(),
                        userNames.get(o.getOwnerId()),
                        deptNames.get(o.getDeptId())))
            .toList();
    List<FollowUpView> followUps =
        followRows.stream()
            .map(
                f ->
                    CrmViews.followUp(
                        f,
                        entity.getCustomerName(),
                        contactNames.get(f.getContactId()),
                        oppNames.get(f.getOpportunityId()),
                        userNames.get(f.getFollowUserId())))
            .toList();
    List<TransferView> transfers = toTransferViews(transferRows);
    return new CustomerDetailView(
        toViews(List.of(entity)).get(0), contacts, followUps, opportunities, transfers);
  }

  // ------------------------------------------------------------------ mutations

  @DataScope
  @Transactional
  public CustomerView create(CustomerSaveRequest request) {
    long tenant = CrmSupport.tenantId();
    String name = CrmSupport.requiredText(request.customerName(), "客户名称");
    if (name.length() > 255) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "客户名称不能超过 255 个字符");
    }
    OwnerTarget target =
        resolveTarget(request.ownerId(), request.deptId(), CrmSupport.userId(), null);
    long id = IdWorker.getId();
    String customerNo = CrmSupport.text(request.customerNo());
    if (customerNo == null) {
      customerNo = "CUS-" + id;
    } else {
      if (customerNo.length() > 64) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "客户编号不能超过 64 个字符");
      }
      if (customerMapper.countByCustomerNo(tenant, customerNo) > 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "客户编号已存在：" + customerNo);
      }
    }
    CrmCustomerEntity entity = new CrmCustomerEntity();
    entity.setId(id);
    entity.setTenantId(tenant);
    entity.setCustomerNo(customerNo);
    entity.setCustomerName(name);
    entity.setShortName(CrmSupport.text(request.shortName()));
    entity.setCustomerType(CrmSupport.normalizeCustomerType(request.customerType()));
    entity.setIndustry(CrmSupport.text(request.industry()));
    entity.setCustomerLevel(CrmSupport.normalizeLevel(request.customerLevel()));
    entity.setCustomerSource(CrmSupport.normalizeSource(request.customerSource()));
    entity.setPhone(CrmSupport.text(request.phone()));
    entity.setEmail(CrmSupport.text(request.email()));
    entity.setWebsite(CrmSupport.text(request.website()));
    entity.setAddress(CrmSupport.text(request.address()));
    entity.setOwnerId(target.ownerId());
    entity.setDeptId(target.deptId());
    entity.setStatus(CrmSupport.normalizeCustomerStatus(request.status()));
    entity.setRemark(CrmSupport.text(request.remark()));
    customerMapper.insert(entity);
    CrmCustomerEntity saved = customerMapper.selectById(id);
    searchSync.customer(saved, "created");
    return toView(saved);
  }

  @DataScope
  @Transactional
  public CustomerView update(long id, CustomerSaveRequest request) {
    long tenant = CrmSupport.tenantId();
    CrmCustomerEntity entity = requireVisible(id);
    String name = CrmSupport.requiredText(request.customerName(), "客户名称");
    if (name.length() > 255) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "客户名称不能超过 255 个字符");
    }
    if (request.ownerId() != null && !request.ownerId().equals(entity.getOwnerId())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "负责人变更请使用客户分配/转移接口");
    }
    if (request.deptId() != null && !request.deptId().equals(entity.getDeptId())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "归属部门变更请使用客户分配/转移接口");
    }
    String customerNo = CrmSupport.text(request.customerNo());
    if (customerNo != null && !customerNo.equals(entity.getCustomerNo())) {
      if (customerNo.length() > 64) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "客户编号不能超过 64 个字符");
      }
      if (customerMapper.countByCustomerNoExcluding(tenant, customerNo, id) > 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "客户编号已存在：" + customerNo);
      }
      entity.setCustomerNo(customerNo);
    }
    entity.setCustomerName(name);
    entity.setShortName(CrmSupport.text(request.shortName()));
    entity.setCustomerType(CrmSupport.normalizeCustomerType(request.customerType()));
    entity.setIndustry(CrmSupport.text(request.industry()));
    entity.setCustomerLevel(CrmSupport.normalizeLevel(request.customerLevel()));
    entity.setCustomerSource(CrmSupport.normalizeSource(request.customerSource()));
    entity.setPhone(CrmSupport.text(request.phone()));
    entity.setEmail(CrmSupport.text(request.email()));
    entity.setWebsite(CrmSupport.text(request.website()));
    entity.setAddress(CrmSupport.text(request.address()));
    if (request.status() != null) {
      entity.setStatus(CrmSupport.normalizeCustomerStatus(request.status()));
    }
    entity.setRemark(CrmSupport.text(request.remark()));
    int rows = customerMapper.updateById(entity);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "客户已被修改，请刷新后重试");
    }
    CrmCustomerEntity saved = customerMapper.selectById(id);
    searchSync.customer(saved, "updated");
    return toView(saved);
  }

  @DataScope
  @Transactional
  public void delete(long id) {
    CrmCustomerEntity entity = requireVisible(id);
    customerMapper.deleteById(entity.getId());
    searchSync.customer(entity, "deleted");
  }

  @DataScope
  @Transactional
  public CustomerView assign(long id, AssignRequest request) {
    return changeOwner(id, request, "ASSIGN");
  }

  @DataScope
  @Transactional
  public CustomerView transfer(long id, AssignRequest request) {
    return changeOwner(id, request, "TRANSFER");
  }

  @DataScope
  @Transactional
  public BatchResult batchAssign(
      List<Long> ids, Long ownerId, Long deptId, String reason, String type) {
    OwnerTarget target = resolveTarget(ownerId, deptId, null, null);
    List<BatchFailure> failures = new ArrayList<>();
    int success = 0;
    for (Long id : new LinkedHashSet<>(ids)) {
      if (id == null) continue;
      CrmCustomerEntity entity = findVisible(id);
      if (entity == null) {
        failures.add(new BatchFailure(id, "客户不存在或无权访问"));
        continue;
      }
      applyTransfer(entity, target, reason, type);
      success++;
    }
    return new BatchResult(success, failures);
  }

  @DataScope
  @Transactional
  public BatchResult batchDelete(List<Long> ids) {
    List<BatchFailure> failures = new ArrayList<>();
    int success = 0;
    for (Long id : new LinkedHashSet<>(ids)) {
      if (id == null) continue;
      CrmCustomerEntity entity = findVisible(id);
      if (entity == null) {
        failures.add(new BatchFailure(id, "客户不存在或无权访问"));
        continue;
      }
      customerMapper.deleteById(entity.getId());
      searchSync.customer(entity, "deleted");
      success++;
    }
    return new BatchResult(success, failures);
  }

  @DataScope
  public List<TransferView> transfers(long id) {
    requireVisible(id);
    List<CrmCustomerTransferEntity> rows =
        transferMapper.selectList(
            new QueryWrapper<CrmCustomerTransferEntity>()
                .eq("tenant_id", CrmSupport.tenantId())
                .eq("customer_id", id)
                .orderByDesc("created_at")
                .orderByDesc("id"));
    return toTransferViews(rows);
  }

  /**
   * Finds a customer visible under the caller's data scope; must run inside a @DataScope method.
   */
  private CrmCustomerEntity findVisible(long id) {
    QueryWrapper<CrmCustomerEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId()).eq("id", id);
    DataScopeCriteria.apply(wrapper);
    return customerMapper.selectOne(wrapper);
  }

  /**
   * Public visibility check used by contact/opportunity/follow-up services (caller holds scope).
   */
  public CrmCustomerEntity requireVisible(long id) {
    CrmCustomerEntity entity = findVisible(id);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "客户不存在或无权访问");
    }
    return entity;
  }

  // ------------------------------------------------------------------ internals

  private CustomerView changeOwner(long id, AssignRequest request, String type) {
    CrmCustomerEntity entity = requireVisible(id);
    OwnerTarget target =
        resolveTarget(request.ownerId(), request.deptId(), entity.getOwnerId(), entity.getDeptId());
    applyTransfer(entity, target, request.reason(), type);
    return toView(requireVisible(id));
  }

  private void applyTransfer(
      CrmCustomerEntity entity, OwnerTarget target, String reason, String type) {
    if (Objects.equals(entity.getOwnerId(), target.ownerId())
        && Objects.equals(entity.getDeptId(), target.deptId())) {
      return;
    }
    long tenant = CrmSupport.tenantId();
    CrmCustomerTransferEntity history = new CrmCustomerTransferEntity();
    history.setTenantId(tenant);
    history.setCustomerId(entity.getId());
    history.setTransferType(type);
    history.setFromOwnerId(entity.getOwnerId() == null ? 0L : entity.getOwnerId());
    history.setToOwnerId(target.ownerId());
    history.setFromDeptId(entity.getDeptId() == null ? 0L : entity.getDeptId());
    history.setToDeptId(target.deptId());
    history.setReason(CrmSupport.text(reason));
    transferMapper.insert(history);

    entity.setOwnerId(target.ownerId());
    entity.setDeptId(target.deptId());
    int rows = customerMapper.updateById(entity);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "客户已被修改，请刷新后重试");
    }
    UpdateWrapper<CrmOpportunityEntity> sync =
        new UpdateWrapper<CrmOpportunityEntity>()
            .eq("tenant_id", tenant)
            .eq("customer_id", entity.getId())
            .eq("deleted", 0)
            .set("owner_id", target.ownerId())
            .set("dept_id", target.deptId())
            .set("updated_by", CrmSupport.userId())
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    opportunityMapper.update(null, sync);
    for (CrmOpportunityEntity opportunity :
        opportunityMapper.selectList(
            new QueryWrapper<CrmOpportunityEntity>()
                .eq("tenant_id", tenant)
                .eq("customer_id", entity.getId()))) {
      searchSync.opportunity(opportunity, "updated");
    }
    searchSync.customer(entity, "updated");
  }

  private OwnerTarget resolveTarget(
      Long ownerId, Long deptId, Long fallbackOwner, Long fallbackDept) {
    long owner =
        ownerId == null ? (fallbackOwner == null ? CrmSupport.userId() : fallbackOwner) : ownerId;
    if (owner <= 0 || !userDirectory.existsActiveUser(owner)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "负责人不存在或未启用：" + owner);
    }
    long dept;
    if (deptId != null) {
      if (deptId <= 0 || !userDirectory.existsDept(deptId)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "部门不存在：" + deptId);
      }
      dept = deptId;
    } else {
      Long fromOwner = userDirectory.findUserDeptId(owner);
      if (fromOwner != null && fromOwner > 0) {
        dept = fromOwner;
      } else if (fallbackDept != null && fallbackDept > 0) {
        dept = fallbackDept;
      } else {
        Long ownDept = userDirectory.findUserDeptId(CrmSupport.userId());
        dept = ownDept == null ? 0L : ownDept;
      }
    }
    return new OwnerTarget(owner, dept);
  }

  private QueryWrapper<CrmCustomerEntity> buildWrapper(CustomerFilter f) {
    QueryWrapper<CrmCustomerEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId());
    DataScopeCriteria.apply(wrapper);
    String keyword = CrmSupport.text(f.keyword());
    if (keyword != null) {
      wrapper.and(
          w ->
              w.like("customer_name", keyword)
                  .or()
                  .like("customer_no", keyword)
                  .or()
                  .like("short_name", keyword)
                  .or()
                  .like("phone", keyword));
    }
    if (f.ownerId() != null) wrapper.eq("owner_id", f.ownerId());
    if (f.deptId() != null) wrapper.eq("dept_id", f.deptId());
    String level = CrmSupport.normalizeLevel(f.customerLevel());
    if (level != null) wrapper.eq("customer_level", level);
    if (f.customerType() != null) wrapper.eq("customer_type", f.customerType());
    String industry = CrmSupport.text(f.industry());
    if (industry != null) wrapper.like("industry", industry);
    String source = CrmSupport.text(f.customerSource());
    if (source != null) wrapper.eq("customer_source", CrmSupport.normalizeSource(source));
    if (f.status() != null) wrapper.eq("status", f.status());
    CrmSupport.applyTimeRange(wrapper, "created_at", f.createdStart(), f.createdEnd(), "created");
    CrmSupport.applyTimeRange(
        wrapper, "last_contact_at", f.lastContactStart(), f.lastContactEnd(), "lastContact");
    return wrapper;
  }

  private void applyOrder(
      QueryWrapper<CrmCustomerEntity> wrapper, String sortBy, String sortOrder) {
    String key = CrmSupport.text(sortBy);
    if (key != null) {
      String column = SORTS.get(key);
      if (column == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的排序字段：" + key);
      }
      if ("asc".equalsIgnoreCase(sortOrder)) wrapper.orderByAsc(column);
      else wrapper.orderByDesc(column);
    } else {
      wrapper.orderByDesc("created_at");
    }
    wrapper.orderByDesc("id");
  }

  private List<CustomerView> toViews(List<CrmCustomerEntity> rows) {
    Map<Long, String> userNames = userDirectory.displayNames(ownerIds(rows));
    Map<Long, String> deptNames = userDirectory.deptNames(deptIds(rows));
    return rows.stream()
        .map(e -> CrmViews.customer(e, userNames.get(e.getOwnerId()), deptNames.get(e.getDeptId())))
        .toList();
  }

  private CustomerView toView(CrmCustomerEntity entity) {
    return toViews(List.of(entity)).get(0);
  }

  private List<TransferView> toTransferViews(List<CrmCustomerTransferEntity> rows) {
    Set<Long> userIds = new LinkedHashSet<>();
    Set<Long> deptIds = new LinkedHashSet<>();
    for (CrmCustomerTransferEntity row : rows) {
      userIds.add(row.getFromOwnerId());
      userIds.add(row.getToOwnerId());
      userIds.add(row.getCreatedBy());
      deptIds.add(row.getFromDeptId());
      deptIds.add(row.getToDeptId());
    }
    Map<Long, String> userNames = userDirectory.displayNames(userIds);
    Map<Long, String> deptNames = userDirectory.deptNames(deptIds);
    return rows.stream()
        .map(
            row ->
                CrmViews.transfer(
                    row,
                    userNames.get(row.getFromOwnerId()),
                    userNames.get(row.getToOwnerId()),
                    deptNames.get(row.getFromDeptId()),
                    deptNames.get(row.getToDeptId()),
                    userNames.get(row.getCreatedBy())))
        .toList();
  }

  private static Set<Long> ownerIds(List<CrmCustomerEntity> rows) {
    Set<Long> ids = new LinkedHashSet<>();
    for (CrmCustomerEntity row : rows) ids.add(row.getOwnerId());
    return ids;
  }

  private static Set<Long> deptIds(List<CrmCustomerEntity> rows) {
    Set<Long> ids = new LinkedHashSet<>();
    for (CrmCustomerEntity row : rows) ids.add(row.getDeptId());
    return ids;
  }

  private static Set<Long> deptIdsOfOpportunities(List<CrmOpportunityEntity> rows) {
    Set<Long> ids = new LinkedHashSet<>();
    for (CrmOpportunityEntity row : rows) ids.add(row.getDeptId());
    return ids;
  }

  private static Set<Long> ownerIdsOfOpportunities(List<CrmOpportunityEntity> rows) {
    Set<Long> ids = new LinkedHashSet<>();
    for (CrmOpportunityEntity row : rows) ids.add(row.getOwnerId());
    return ids;
  }

  private static Set<Long> followUserIds(List<CrmFollowUpEntity> rows) {
    Set<Long> ids = new LinkedHashSet<>();
    for (CrmFollowUpEntity row : rows) ids.add(row.getFollowUserId());
    return ids;
  }

  private static Set<Long> collect(Set<Long> a, Set<Long> b) {
    Set<Long> ids = new LinkedHashSet<>();
    if (a != null) ids.addAll(a);
    if (b != null) ids.addAll(b);
    return ids;
  }

  private record OwnerTarget(long ownerId, long deptId) {}
}
