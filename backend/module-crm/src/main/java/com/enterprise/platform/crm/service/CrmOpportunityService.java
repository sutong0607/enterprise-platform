package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.crm.dto.CrmDtos.ApprovalView;
import com.enterprise.platform.crm.dto.CrmDtos.BoardFilter;
import com.enterprise.platform.crm.dto.CrmDtos.BoardStageView;
import com.enterprise.platform.crm.dto.CrmDtos.BoardView;
import com.enterprise.platform.crm.dto.CrmDtos.FollowUpView;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityDetailView;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityFilter;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunitySaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.OpportunityView;
import com.enterprise.platform.crm.dto.CrmDtos.StageLogView;
import com.enterprise.platform.crm.dto.CrmDtos.StageMoveRequest;
import com.enterprise.platform.crm.entity.CrmContactEntity;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.entity.CrmFollowUpEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityApprovalEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityStageLogEntity;
import com.enterprise.platform.crm.mapper.CrmContactMapper;
import com.enterprise.platform.crm.mapper.CrmCustomerMapper;
import com.enterprise.platform.crm.mapper.CrmFollowUpMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityApprovalMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityStageLogMapper;
import com.enterprise.platform.iam.datascope.DataScope;
import com.enterprise.platform.iam.datascope.DataScopeCriteria;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CRM opportunities: data-scoped CRUD, advanced filters, kanban board and stage transitions. */
@Service
public class CrmOpportunityService {

  static final OpportunityFilter EMPTY_FILTER =
      new OpportunityFilter(
          null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
          null);

  private static final Map<String, String> SORTS =
      Map.of(
          "amount", "amount",
          "expectedCloseAt", "expected_close_at",
          "createdAt", "created_at",
          "updatedAt", "updated_at",
          "winRate", "win_rate",
          "stage", "stage",
          "opportunityName", "opportunity_name");

  private final CrmOpportunityMapper opportunityMapper;
  private final CrmOpportunityStageLogMapper stageLogMapper;
  private final CrmOpportunityApprovalMapper approvalMapper;
  private final CrmFollowUpMapper followUpMapper;
  private final CrmContactMapper contactMapper;
  private final CrmCustomerMapper customerMapper;
  private final CrmCustomerService customerService;
  private final UserDirectoryService userDirectory;
  private final CrmSearchSync searchSync;

  public CrmOpportunityService(
      CrmOpportunityMapper opportunityMapper,
      CrmOpportunityStageLogMapper stageLogMapper,
      CrmOpportunityApprovalMapper approvalMapper,
      CrmFollowUpMapper followUpMapper,
      CrmContactMapper contactMapper,
      CrmCustomerMapper customerMapper,
      CrmCustomerService customerService,
      UserDirectoryService userDirectory,
      CrmSearchSync searchSync) {
    this.opportunityMapper = opportunityMapper;
    this.stageLogMapper = stageLogMapper;
    this.approvalMapper = approvalMapper;
    this.followUpMapper = followUpMapper;
    this.contactMapper = contactMapper;
    this.customerMapper = customerMapper;
    this.customerService = customerService;
    this.userDirectory = userDirectory;
    this.searchSync = searchSync;
  }

  // ------------------------------------------------------------------ queries

  @DataScope
  public PageResult<OpportunityView> list(OpportunityFilter filter) {
    OpportunityFilter f = filter == null ? EMPTY_FILTER : filter;
    QueryWrapper<CrmOpportunityEntity> wrapper = buildWrapper(f);
    applyOrder(wrapper, f.sortBy(), f.sortOrder());
    Page<CrmOpportunityEntity> query =
        new Page<>(CrmSupport.page(f.page()), CrmSupport.size(f.size()));
    Page<CrmOpportunityEntity> result = opportunityMapper.selectPage(query, wrapper);
    return PageResult.of(
        toViews(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  @DataScope
  public BoardView board(BoardFilter filter) {
    BoardFilter f = filter == null ? new BoardFilter(null, null, null, null, null, null) : filter;
    QueryWrapper<CrmOpportunityEntity> wrapper =
        buildWrapper(
            new OpportunityFilter(
                f.keyword(),
                null,
                f.stage(),
                f.status(),
                f.ownerId(),
                f.deptId(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null));
    wrapper.orderByDesc("updated_at").orderByDesc("id").last("LIMIT 2000");
    List<CrmOpportunityEntity> rows = opportunityMapper.selectList(wrapper);
    List<OpportunityView> views = toViews(rows);
    int limit = f.limitPerStage() == null ? 50 : Math.max(1, Math.min(f.limitPerStage(), 200));
    Map<String, List<OpportunityView>> grouped = new LinkedHashMap<>();
    for (String stage : CrmSupport.STAGES) grouped.put(stage, new ArrayList<>());
    for (OpportunityView view : views) {
      grouped.computeIfAbsent(view.stage(), k -> new ArrayList<>()).add(view);
    }
    List<BoardStageView> stages = new ArrayList<>();
    BigDecimal totalAmount = BigDecimal.ZERO;
    for (String stage : CrmSupport.STAGES) {
      List<OpportunityView> all = grouped.getOrDefault(stage, List.of());
      BigDecimal sum = BigDecimal.ZERO;
      for (OpportunityView view : all) {
        if (view.amount() != null) sum = sum.add(view.amount());
      }
      totalAmount = totalAmount.add(sum);
      List<OpportunityView> items = all.size() <= limit ? all : all.subList(0, limit);
      stages.add(new BoardStageView(stage, all.size(), sum, items));
    }
    return new BoardView(stages, views.size(), totalAmount);
  }

  @DataScope
  public OpportunityDetailView get(long id) {
    CrmOpportunityEntity entity = requireVisible(id);
    long tenant = CrmSupport.tenantId();
    List<CrmOpportunityStageLogEntity> logs =
        stageLogMapper.selectList(
            new QueryWrapper<CrmOpportunityStageLogEntity>()
                .eq("tenant_id", tenant)
                .eq("opportunity_id", id)
                .orderByAsc("created_at")
                .orderByAsc("id"));
    List<CrmOpportunityApprovalEntity> approvals =
        approvalMapper.selectList(
            new QueryWrapper<CrmOpportunityApprovalEntity>()
                .eq("tenant_id", tenant)
                .eq("opportunity_id", id)
                .orderByDesc("created_at")
                .orderByDesc("id"));
    List<CrmFollowUpEntity> followUps =
        followUpMapper.selectList(
            new QueryWrapper<CrmFollowUpEntity>()
                .eq("tenant_id", tenant)
                .eq("opportunity_id", id)
                .orderByDesc("created_at")
                .orderByDesc("id")
                .last("LIMIT 20"));
    CrmCustomerEntity customerRow = customerMapper.selectById(entity.getCustomerId());
    String customerName = customerRow == null ? null : customerRow.getCustomerName();

    Map<Long, String> userNames = userDirectory.displayNames(userIds(logs, approvals, followUps));
    Map<Long, String> contactNames = new HashMap<>();
    Set<Long> contactIds = new LinkedHashSet<>();
    for (CrmFollowUpEntity row : followUps) {
      if (row.getContactId() != null && row.getContactId() > 0) contactIds.add(row.getContactId());
    }
    if (!contactIds.isEmpty()) {
      for (CrmContactEntity c :
          contactMapper.selectList(
              new QueryWrapper<CrmContactEntity>().eq("tenant_id", tenant).in("id", contactIds))) {
        contactNames.put(c.getId(), c.getContactName());
      }
    }
    List<StageLogView> stageLogs =
        logs.stream().map(l -> CrmViews.stageLog(l, userNames.get(l.getOperatorId()))).toList();
    List<ApprovalView> approvalViews =
        approvals.stream().map(a -> CrmViews.approval(a, userNames.get(a.getCreatedBy()))).toList();
    List<FollowUpView> followViews =
        followUps.stream()
            .map(
                f ->
                    CrmViews.followUp(
                        f,
                        customerName,
                        contactNames.get(f.getContactId()),
                        entity.getOpportunityName(),
                        userNames.get(f.getFollowUserId())))
            .toList();
    OpportunityView view = toViews(List.of(entity)).get(0);
    return new OpportunityDetailView(view, stageLogs, approvalViews, followViews);
  }

  @DataScope
  public List<CrmOpportunityEntity> exportEntities(OpportunityFilter filter) {
    QueryWrapper<CrmOpportunityEntity> wrapper =
        buildWrapper(filter == null ? EMPTY_FILTER : filter);
    wrapper.orderByDesc("updated_at").orderByDesc("id").last("LIMIT 50000");
    return opportunityMapper.selectList(wrapper);
  }

  // ------------------------------------------------------------------ mutations

  @DataScope
  @Transactional
  public OpportunityView create(OpportunitySaveRequest request) {
    long tenant = CrmSupport.tenantId();
    CrmCustomerEntity customer = customerService.requireVisible(request.customerId());
    String name = CrmSupport.requiredText(request.opportunityName(), "商机名称");
    if (name.length() > 255) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "商机名称不能超过 255 个字符");
    }
    String stage = CrmSupport.normalizeStage(request.stage());
    if (stage == null) stage = "LEAD";
    if (CrmSupport.TERMINAL_STAGES.contains(stage)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "新建商机的阶段不能为终态（WON/LOST）");
    }
    OwnerTarget target = resolveTarget(request.ownerId(), customer, request.customerId());
    Integer winRate = CrmSupport.optionalWinRate(request.winRate());
    int finalWinRate = winRate == null ? CrmSupport.STAGE_DEFAULT_WIN_RATE.get(stage) : winRate;

    long id = IdWorker.getId();
    String opportunityNo = CrmSupport.text(request.opportunityNo());
    if (opportunityNo == null) {
      opportunityNo = "OPP-" + id;
    } else {
      if (opportunityNo.length() > 64) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "商机编号不能超过 64 个字符");
      }
      if (opportunityMapper.countByOpportunityNo(tenant, opportunityNo) > 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "商机编号已存在：" + opportunityNo);
      }
    }
    CrmOpportunityEntity entity = new CrmOpportunityEntity();
    entity.setId(id);
    entity.setTenantId(tenant);
    entity.setCustomerId(request.customerId());
    entity.setOpportunityNo(opportunityNo);
    entity.setOpportunityName(name);
    entity.setOwnerId(target.ownerId());
    entity.setDeptId(target.deptId());
    entity.setStage(stage);
    entity.setAmount(request.amount() == null ? BigDecimal.ZERO : request.amount());
    entity.setCurrency(normalizeCurrency(request.currency()));
    entity.setWinRate(finalWinRate);
    entity.setExpectedCloseAt(CrmSupport.parseTime(request.expectedCloseAt(), "expectedCloseAt"));
    entity.setStatus("OPEN");
    entity.setDescription(CrmSupport.text(request.description()));
    entity.setNextFollowAt(CrmSupport.parseTime(request.nextFollowAt(), "nextFollowAt"));
    entity.setDiscountRate(request.discountRate());
    entity.setContractNo(CrmSupport.text(request.contractNo()));
    entity.setContractAmount(request.contractAmount());
    opportunityMapper.insert(entity);
    CrmOpportunityEntity saved = requireVisible(id);
    searchSync.opportunity(saved, "created");
    return toViews(List.of(saved)).get(0);
  }

  @DataScope
  @Transactional
  public OpportunityView update(long id, OpportunitySaveRequest request) {
    long tenant = CrmSupport.tenantId();
    CrmOpportunityEntity entity = requireVisible(id);
    if (!entity.getCustomerId().equals(request.customerId())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "商机不可更换客户");
    }
    String stage = CrmSupport.normalizeStage(request.stage());
    if (stage != null && !stage.equals(entity.getStage())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "商机阶段变更请使用阶段流转接口");
    }
    String name = CrmSupport.requiredText(request.opportunityName(), "商机名称");
    if (name.length() > 255) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "商机名称不能超过 255 个字符");
    }
    String opportunityNo = CrmSupport.text(request.opportunityNo());
    if (opportunityNo != null && !opportunityNo.equals(entity.getOpportunityNo())) {
      if (opportunityNo.length() > 64) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "商机编号不能超过 64 个字符");
      }
      if (opportunityMapper.countByOpportunityNoExcluding(tenant, opportunityNo, id) > 0) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "商机编号已存在：" + opportunityNo);
      }
      entity.setOpportunityNo(opportunityNo);
    }
    if (request.ownerId() != null && !request.ownerId().equals(entity.getOwnerId())) {
      if (request.ownerId() <= 0 || !userDirectory.existsActiveUser(request.ownerId())) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "负责人不存在或未启用：" + request.ownerId());
      }
      entity.setOwnerId(request.ownerId());
      Long dept = userDirectory.findUserDeptId(request.ownerId());
      if (dept != null && dept > 0) entity.setDeptId(dept);
    }
    entity.setOpportunityName(name);
    if (request.amount() != null) entity.setAmount(request.amount());
    if (request.currency() != null) entity.setCurrency(normalizeCurrency(request.currency()));
    if (request.winRate() != null) {
      entity.setWinRate(CrmSupport.optionalWinRate(request.winRate()));
    }
    if (request.expectedCloseAt() != null) {
      entity.setExpectedCloseAt(CrmSupport.parseTime(request.expectedCloseAt(), "expectedCloseAt"));
    }
    if (request.description() != null)
      entity.setDescription(CrmSupport.text(request.description()));
    if (request.nextFollowAt() != null) {
      entity.setNextFollowAt(CrmSupport.parseTime(request.nextFollowAt(), "nextFollowAt"));
    }
    if (request.discountRate() != null) entity.setDiscountRate(request.discountRate());
    if (request.contractNo() != null) entity.setContractNo(CrmSupport.text(request.contractNo()));
    if (request.contractAmount() != null) entity.setContractAmount(request.contractAmount());
    int rows = opportunityMapper.updateById(entity);
    if (rows != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "商机已被修改，请刷新后重试");
    }
    CrmOpportunityEntity saved = requireVisible(id);
    searchSync.opportunity(saved, "updated");
    return toViews(List.of(saved)).get(0);
  }

  @DataScope
  @Transactional
  public void delete(long id) {
    CrmOpportunityEntity entity = requireVisible(id);
    opportunityMapper.deleteById(entity.getId());
    searchSync.opportunity(entity, "deleted");
  }

  @DataScope
  @Transactional
  public OpportunityView moveStage(long id, StageMoveRequest request) {
    CrmOpportunityEntity entity = requireVisible(id);
    String targetStage = CrmSupport.normalizeStage(request.stage());
    if (targetStage == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "stage 不能为空");
    }
    if (targetStage.equals(entity.getStage())) {
      return toViews(List.of(entity)).get(0);
    }
    if (CrmSupport.TERMINAL_STAGES.contains(entity.getStage())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "已结束的商机（WON/LOST）不可再变更阶段");
    }
    String targetStatus = CrmSupport.TERMINAL_STAGES.contains(targetStage) ? targetStage : "OPEN";
    Integer requestRate = CrmSupport.optionalWinRate(request.winRate());
    int winRate =
        requestRate == null ? CrmSupport.STAGE_DEFAULT_WIN_RATE.get(targetStage) : requestRate;
    LocalDateTime expectedCloseAt =
        request.expectedCloseAt() == null
            ? entity.getExpectedCloseAt()
            : CrmSupport.parseTime(request.expectedCloseAt(), "expectedCloseAt");
    long tenant = CrmSupport.tenantId();
    UpdateWrapper<CrmOpportunityEntity> update =
        new UpdateWrapper<CrmOpportunityEntity>()
            .eq("tenant_id", tenant)
            .eq("id", id)
            .eq("version", entity.getVersion())
            .eq("deleted", 0)
            .set("stage", targetStage)
            .set("status", targetStatus)
            .set("win_rate", winRate)
            .set("expected_close_at", expectedCloseAt)
            .set("updated_by", CrmSupport.userId())
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    if (opportunityMapper.update(null, update) != 1) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "商机已被修改，请刷新后重试");
    }
    CrmOpportunityStageLogEntity log = new CrmOpportunityStageLogEntity();
    log.setTenantId(tenant);
    log.setOpportunityId(id);
    log.setFromStage(entity.getStage());
    log.setToStage(targetStage);
    log.setFromStatus(entity.getStatus());
    log.setToStatus(targetStatus);
    log.setRemark(CrmSupport.text(request.remark()));
    log.setOperatorId(CrmSupport.userId());
    stageLogMapper.insert(log);
    CrmOpportunityEntity saved = requireVisible(id);
    searchSync.opportunity(saved, "stage_changed");
    return toViews(List.of(saved)).get(0);
  }

  /** Visible lookup; must be invoked within a @DataScope-annotated service method. */
  public CrmOpportunityEntity requireVisible(long id) {
    QueryWrapper<CrmOpportunityEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId()).eq("id", id);
    DataScopeCriteria.apply(wrapper);
    CrmOpportunityEntity entity = opportunityMapper.selectOne(wrapper);
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "商机不存在或无权访问");
    }
    return entity;
  }

  // ------------------------------------------------------------------ internals

  private QueryWrapper<CrmOpportunityEntity> buildWrapper(OpportunityFilter f) {
    QueryWrapper<CrmOpportunityEntity> wrapper = new QueryWrapper<>();
    wrapper.eq("tenant_id", CrmSupport.tenantId());
    DataScopeCriteria.apply(wrapper);
    String keyword = CrmSupport.text(f.keyword());
    if (keyword != null) {
      wrapper.and(w -> w.like("opportunity_name", keyword).or().like("opportunity_no", keyword));
    }
    if (f.customerId() != null) wrapper.eq("customer_id", f.customerId());
    String stage = CrmSupport.normalizeStage(f.stage());
    if (stage != null) wrapper.eq("stage", stage);
    String status = CrmSupport.normalizeOpportunityStatus(f.status());
    if (status != null) wrapper.eq("status", status);
    if (f.ownerId() != null) wrapper.eq("owner_id", f.ownerId());
    if (f.deptId() != null) wrapper.eq("dept_id", f.deptId());
    CrmSupport.applyTimeRange(
        wrapper,
        "expected_close_at",
        f.expectedCloseStart(),
        f.expectedCloseEnd(),
        "expectedClose");
    CrmSupport.applyTimeRange(wrapper, "created_at", f.createdStart(), f.createdEnd(), "created");
    if (f.amountMin() != null) wrapper.ge("amount", f.amountMin());
    if (f.amountMax() != null) wrapper.le("amount", f.amountMax());
    return wrapper;
  }

  private void applyOrder(
      QueryWrapper<CrmOpportunityEntity> wrapper, String sortBy, String sortOrder) {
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

  private OwnerTarget resolveTarget(Long ownerId, CrmCustomerEntity customer, long customerId) {
    long owner =
        ownerId == null
            ? (customer.getOwnerId() == null ? CrmSupport.userId() : customer.getOwnerId())
            : ownerId;
    if (owner <= 0 || !userDirectory.existsActiveUser(owner)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "负责人不存在或未启用：" + owner);
    }
    Long dept = userDirectory.findUserDeptId(owner);
    long deptId =
        dept != null && dept > 0
            ? dept
            : (customer.getDeptId() == null ? 0L : customer.getDeptId());
    return new OwnerTarget(owner, deptId);
  }

  private String normalizeCurrency(String raw) {
    String v = CrmSupport.text(raw);
    if (v == null) return "CNY";
    String upper = v.toUpperCase(Locale.ROOT);
    if (upper.length() != 3) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "currency 必须为 3 位字母代码");
    }
    return upper;
  }

  private List<OpportunityView> toViews(List<CrmOpportunityEntity> rows) {
    Set<Long> customerIds = new LinkedHashSet<>();
    Set<Long> ownerIds = new LinkedHashSet<>();
    Set<Long> deptIds = new LinkedHashSet<>();
    for (CrmOpportunityEntity row : rows) {
      customerIds.add(row.getCustomerId());
      ownerIds.add(row.getOwnerId());
      deptIds.add(row.getDeptId());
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
    Map<Long, String> userNames = userDirectory.displayNames(ownerIds);
    Map<Long, String> deptNames = userDirectory.deptNames(deptIds);
    return rows.stream()
        .map(
            e ->
                CrmViews.opportunity(
                    e,
                    customerNames.get(e.getCustomerId()),
                    userNames.get(e.getOwnerId()),
                    deptNames.get(e.getDeptId())))
        .toList();
  }

  private static Set<Long> userIds(
      List<CrmOpportunityStageLogEntity> logs,
      List<CrmOpportunityApprovalEntity> approvals,
      List<CrmFollowUpEntity> followUps) {
    Set<Long> ids = new LinkedHashSet<>();
    for (CrmOpportunityStageLogEntity l : logs) ids.add(l.getOperatorId());
    for (CrmOpportunityApprovalEntity a : approvals) {
      ids.add(a.getCreatedBy());
      ids.add(a.getUpdatedBy());
    }
    for (CrmFollowUpEntity f : followUps) ids.add(f.getFollowUserId());
    return ids;
  }

  private record OwnerTarget(long ownerId, long deptId) {}
}
