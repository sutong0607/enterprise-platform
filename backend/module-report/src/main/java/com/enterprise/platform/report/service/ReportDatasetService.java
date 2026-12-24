package com.enterprise.platform.report.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService.RoleBrief;
import com.enterprise.platform.report.config.ReportProperties;
import com.enterprise.platform.report.dto.ReportDtos.DatasetDetailView;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunRequest;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunResult;
import com.enterprise.platform.report.dto.ReportDtos.DatasetSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.DatasetView;
import com.enterprise.platform.report.dto.ReportDtos.FieldDef;
import com.enterprise.platform.report.dto.ReportDtos.ParamDef;
import com.enterprise.platform.report.dto.ReportDtos.RuleItem;
import com.enterprise.platform.report.dto.ReportDtos.RuleSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.RuleView;
import com.enterprise.platform.report.entity.ReportAccessRuleEntity;
import com.enterprise.platform.report.entity.ReportDatasetEntity;
import com.enterprise.platform.report.entity.ReportSubscriptionEntity;
import com.enterprise.platform.report.entity.ReportWidgetEntity;
import com.enterprise.platform.report.mapper.ReportAccessRuleMapper;
import com.enterprise.platform.report.mapper.ReportDatasetMapper;
import com.enterprise.platform.report.mapper.ReportSubscriptionMapper;
import com.enterprise.platform.report.mapper.ReportWidgetMapper;
import com.enterprise.platform.report.sql.ReportSqlValidator;
import com.enterprise.platform.report.sql.ReportSqlValidator.TemplateInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Dataset CRUD, parameter definitions, SQL guard validation and per-role row/column rules. */
@Service
public class ReportDatasetService {

  private final ReportDatasetMapper datasetMapper;
  private final ReportAccessRuleMapper ruleMapper;
  private final ReportWidgetMapper widgetMapper;
  private final ReportSubscriptionMapper subscriptionMapper;
  private final ReportSqlValidator sqlValidator;
  private final ReportParamSupport paramSupport;
  private final ReportQueryExecutor queryExecutor;
  private final ReportProperties properties;
  private final UserDirectoryService userDirectoryService;
  private final JsonMapper jsonMapper;

  public ReportDatasetService(
      ReportDatasetMapper datasetMapper,
      ReportAccessRuleMapper ruleMapper,
      ReportWidgetMapper widgetMapper,
      ReportSubscriptionMapper subscriptionMapper,
      ReportSqlValidator sqlValidator,
      ReportParamSupport paramSupport,
      ReportQueryExecutor queryExecutor,
      ReportProperties properties,
      UserDirectoryService userDirectoryService,
      JsonMapper jsonMapper) {
    this.datasetMapper = datasetMapper;
    this.ruleMapper = ruleMapper;
    this.widgetMapper = widgetMapper;
    this.subscriptionMapper = subscriptionMapper;
    this.sqlValidator = sqlValidator;
    this.paramSupport = paramSupport;
    this.queryExecutor = queryExecutor;
    this.properties = properties;
    this.userDirectoryService = userDirectoryService;
    this.jsonMapper = jsonMapper;
  }

  public PageResult<DatasetView> list(long page, long size, String keyword) {
    QueryWrapper<ReportDatasetEntity> wrapper =
        new QueryWrapper<ReportDatasetEntity>().eq("tenant_id", tenantId());
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("dataset_name", kw).or().like("description", kw));
    }
    wrapper.orderByDesc("updated_at").orderByDesc("id");
    Page<ReportDatasetEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<ReportDatasetEntity> result = datasetMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public DatasetDetailView detail(long id) {
    ReportDatasetEntity dataset = requireDataset(id);
    return new DatasetDetailView(view(dataset), rules(dataset.getId()));
  }

  public DatasetView get(long id) {
    return view(requireDataset(id));
  }

  @Transactional
  public DatasetView create(DatasetSaveRequest request) {
    ReportDatasetEntity entity = new ReportDatasetEntity();
    apply(entity, request);
    entity.setTenantId(tenantId());
    datasetMapper.insert(entity);
    return view(entity);
  }

  @Transactional
  public DatasetView update(long id, DatasetSaveRequest request) {
    ReportDatasetEntity entity = requireDataset(id);
    apply(entity, request);
    datasetMapper.updateById(entity);
    ReportDatasetEntity fresh = requireDataset(id);
    return view(fresh);
  }

  @Transactional
  public void delete(long id) {
    requireDataset(id);
    Long widgetRefs =
        widgetMapper.selectCount(
            new QueryWrapper<ReportWidgetEntity>()
                .eq("tenant_id", tenantId())
                .eq("dataset_id", id));
    if (widgetRefs != null && widgetRefs > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "数据集被 " + widgetRefs + " 个看板组件引用，无法删除");
    }
    Long subscriptions =
        subscriptionMapper.selectCount(
            new QueryWrapper<ReportSubscriptionEntity>()
                .eq("tenant_id", tenantId())
                .eq("target_type", "DATASET")
                .eq("target_id", id));
    if (subscriptions != null && subscriptions > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "数据集被 " + subscriptions + " 个定时订阅引用，无法删除");
    }
    ruleMapper.deleteByDataset(tenantId(), id);
    datasetMapper.deleteById(id);
  }

  public DatasetRunResult testRun(long id, DatasetRunRequest request) {
    ReportDatasetEntity dataset = requireDataset(id);
    Map<String, Object> params =
        request == null || request.params() == null ? Map.of() : request.params();
    return queryExecutor.execute(
        dataset, params, dataset.getCacheSeconds() == null ? 0 : dataset.getCacheSeconds());
  }

  // ------------------------------------------------------------------ access rules

  public List<RuleView> rules(long datasetId) {
    requireDataset(datasetId);
    return ruleViews(datasetId);
  }

  @Transactional
  public List<RuleView> saveRules(long datasetId, RuleSaveRequest request) {
    ReportDatasetEntity dataset = requireDataset(datasetId);
    List<RuleItem> items = request == null || request.rules() == null ? List.of() : request.rules();
    if (items.size() > 100) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "行列权限规则最多 100 条");
    }
    Map<Long, RoleBrief> roles = roleMap();
    Set<Long> seenRoles = new HashSet<>();
    List<ReportAccessRuleEntity> entities = new ArrayList<>();
    for (RuleItem item : items) {
      if (item == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "权限规则不能为空");
      }
      if (item.roleId() == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "权限规则必须指定角色");
      }
      if (!seenRoles.add(item.roleId())) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "同一角色只能配置一条行列权限规则");
      }
      RoleBrief role = roles.get(item.roleId());
      if (role == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "角色不存在或已停用：" + item.roleId());
      }
      String ruleType =
          item.ruleType() == null ? "ALL" : item.ruleType().trim().toUpperCase(Locale.ROOT);
      if (!Set.of("ALL", "SELF", "DEPT", "CUSTOM").contains(ruleType)) {
        throw new BusinessException(
            ErrorCode.PARAM_ERROR, "规则类型只能为 ALL/SELF/DEPT/CUSTOM：" + item.ruleType());
      }
      ReportAccessRuleEntity entity = new ReportAccessRuleEntity();
      entity.setTenantId(tenantId());
      entity.setDatasetId(datasetId);
      entity.setRoleId(item.roleId());
      entity.setRuleType(ruleType);
      if ("SELF".equals(ruleType) || "DEPT".equals(ruleType)) {
        sqlValidator.requireColumnRef(item.rowColumn(), "行过滤列");
        entity.setRowColumn(item.rowColumn().trim());
      } else if ("CUSTOM".equals(ruleType)) {
        Set<String> declared =
            paramSupport.parseParams(dataset.getParamsJson()).stream()
                .map(ParamDef::name)
                .collect(Collectors.toSet());
        String expr = item.filterExpr() == null ? null : item.filterExpr().trim();
        sqlValidator.validateFilterExpression(expr, declared);
        entity.setFilterExpr(expr);
      }
      List<String> hidden =
          item.hiddenColumns() == null
              ? List.of()
              : item.hiddenColumns().stream()
                  .filter(h -> h != null && !h.isBlank())
                  .map(h -> h.trim().toLowerCase(Locale.ROOT))
                  .distinct()
                  .toList();
      for (String column : hidden) {
        sqlValidator.requireSimpleIdentifier(column, "隐藏列");
      }
      if (hidden.size() > 100) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "隐藏列最多 100 个");
      }
      entity.setHiddenColumns(String.join(",", hidden));
      entities.add(entity);
    }
    ruleMapper.deleteByDataset(tenantId(), datasetId);
    for (ReportAccessRuleEntity entity : entities) {
      ruleMapper.insert(entity);
    }
    return ruleViews(datasetId);
  }

  private List<RuleView> ruleViews(long datasetId) {
    List<ReportAccessRuleEntity> rows =
        ruleMapper.selectList(
            new QueryWrapper<ReportAccessRuleEntity>()
                .eq("tenant_id", tenantId())
                .eq("dataset_id", datasetId)
                .orderByAsc("id"));
    Map<Long, RoleBrief> roles = roleMap();
    List<RuleView> out = new ArrayList<>();
    for (ReportAccessRuleEntity row : rows) {
      RoleBrief role = roles.get(row.getRoleId());
      out.add(
          new RuleView(
              row.getId(),
              row.getRoleId(),
              role == null ? null : role.code(),
              role == null ? "（角色已停用或删除）" : role.name(),
              row.getRuleType(),
              row.getRowColumn(),
              row.getFilterExpr(),
              ReportAccessResolver.splitCsv(row.getHiddenColumns())));
    }
    return out;
  }

  private Map<Long, RoleBrief> roleMap() {
    Map<Long, RoleBrief> map = new LinkedHashMap<>();
    for (RoleBrief role : userDirectoryService.listActiveRoles()) {
      map.put(role.id(), role);
    }
    return map;
  }

  // ------------------------------------------------------------------ validation / mapping

  private void apply(ReportDatasetEntity entity, DatasetSaveRequest request) {
    String name = request.datasetName().trim();
    if (name.length() > 128) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "数据集名称不能超过 128 个字符");
    }
    List<ParamDef> params = paramSupport.normalizeParams(request.params());
    List<FieldDef> fields = paramSupport.normalizeFields(request.fields());
    String sqlTemplate = request.sqlTemplate().trim();
    TemplateInfo info = sqlValidator.validateTemplate(sqlTemplate);
    Set<String> declared = params.stream().map(ParamDef::name).collect(Collectors.toSet());
    for (String used : info.namedParams()) {
      if ("currentUserId".equals(used) || "userDeptIds".equals(used)) {
        throw new BusinessException(
            ErrorCode.PARAM_ERROR, "数据集 SQL 不能直接使用保留占位符 :" + used + "，请在行列权限中配置");
      }
      if (!"tenantId".equals(used) && !declared.contains(used)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "SQL 使用了未定义参数：:" + used);
      }
    }
    int timeout =
        request.timeoutSeconds() == null
            ? properties.defaultTimeoutSeconds()
            : request.timeoutSeconds();
    if (timeout < properties.minTimeoutSeconds() || timeout > properties.maxTimeoutSeconds()) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR,
          "超时秒数必须在 "
              + properties.minTimeoutSeconds()
              + "–"
              + properties.maxTimeoutSeconds()
              + " 之间");
    }
    int maxRows = request.maxRows() == null ? properties.defaultMaxRows() : request.maxRows();
    if (maxRows < 1 || maxRows > properties.maxMaxRows()) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "返回行数上限必须在 1–" + properties.maxMaxRows() + " 之间");
    }
    int cacheSeconds = request.cacheSeconds() == null ? 0 : request.cacheSeconds();
    if (cacheSeconds < 0 || cacheSeconds > properties.maxCacheSeconds()) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "缓存秒数必须在 0–" + properties.maxCacheSeconds() + " 之间");
    }
    entity.setDatasetName(name);
    entity.setDescription(request.description());
    entity.setSqlTemplate(sqlTemplate);
    entity.setParamsJson(params.isEmpty() ? null : jsonMapper.writeValueAsString(params));
    entity.setFieldsJson(fields.isEmpty() ? null : jsonMapper.writeValueAsString(fields));
    entity.setTimeoutSeconds(timeout);
    entity.setMaxRows(maxRows);
    entity.setCacheSeconds(cacheSeconds);
  }

  private DatasetView view(ReportDatasetEntity e) {
    return new DatasetView(
        e.getId(),
        e.getDatasetName(),
        e.getDescription(),
        e.getSqlTemplate(),
        paramSupport.parseParams(e.getParamsJson()),
        paramSupport.parseFields(e.getFieldsJson()),
        e.getTimeoutSeconds() == null ? 15 : e.getTimeoutSeconds(),
        e.getMaxRows() == null ? properties.defaultMaxRows() : e.getMaxRows(),
        e.getCacheSeconds() == null ? 0 : e.getCacheSeconds(),
        e.getCreatedBy(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  public ReportDatasetEntity requireDataset(long id) {
    ReportDatasetEntity entity =
        datasetMapper.selectOne(
            new QueryWrapper<ReportDatasetEntity>().eq("tenant_id", tenantId()).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "数据集不存在或无权访问");
    }
    return entity;
  }

  private String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }
}
