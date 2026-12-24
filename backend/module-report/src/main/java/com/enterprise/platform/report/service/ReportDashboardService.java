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
import com.enterprise.platform.report.dto.ReportDtos.AdhocPreviewRequest;
import com.enterprise.platform.report.dto.ReportDtos.DashboardPreviewView;
import com.enterprise.platform.report.dto.ReportDtos.DashboardSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.DashboardSummary;
import com.enterprise.platform.report.dto.ReportDtos.DashboardView;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunResult;
import com.enterprise.platform.report.dto.ReportDtos.ShareRequest;
import com.enterprise.platform.report.dto.ReportDtos.ShareView;
import com.enterprise.platform.report.dto.ReportDtos.WidgetResult;
import com.enterprise.platform.report.dto.ReportDtos.WidgetSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.WidgetView;
import com.enterprise.platform.report.entity.ReportDashboardEntity;
import com.enterprise.platform.report.entity.ReportDatasetEntity;
import com.enterprise.platform.report.entity.ReportSubscriptionEntity;
import com.enterprise.platform.report.entity.ReportWidgetEntity;
import com.enterprise.platform.report.mapper.ReportDashboardMapper;
import com.enterprise.platform.report.mapper.ReportDatasetMapper;
import com.enterprise.platform.report.mapper.ReportSubscriptionMapper;
import com.enterprise.platform.report.mapper.ReportWidgetMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Dashboard/widget CRUD, ECharts preview data, publish flow, role visibility and share links. */
@Service
public class ReportDashboardService {

  public static final Set<String> WIDGET_TYPES = Set.of("METRIC", "LINE", "BAR", "PIE", "TABLE");

  private final ReportDashboardMapper dashboardMapper;
  private final ReportWidgetMapper widgetMapper;
  private final ReportDatasetMapper datasetMapper;
  private final ReportSubscriptionMapper subscriptionMapper;
  private final ReportDatasetService datasetService;
  private final ReportQueryExecutor queryExecutor;
  private final UserDirectoryService userDirectoryService;
  private final ReportProperties properties;
  private final JsonMapper jsonMapper;

  public ReportDashboardService(
      ReportDashboardMapper dashboardMapper,
      ReportWidgetMapper widgetMapper,
      ReportDatasetMapper datasetMapper,
      ReportSubscriptionMapper subscriptionMapper,
      ReportDatasetService datasetService,
      ReportQueryExecutor queryExecutor,
      UserDirectoryService userDirectoryService,
      ReportProperties properties,
      JsonMapper jsonMapper) {
    this.dashboardMapper = dashboardMapper;
    this.widgetMapper = widgetMapper;
    this.datasetMapper = datasetMapper;
    this.subscriptionMapper = subscriptionMapper;
    this.datasetService = datasetService;
    this.queryExecutor = queryExecutor;
    this.userDirectoryService = userDirectoryService;
    this.properties = properties;
    this.jsonMapper = jsonMapper;
  }

  // ------------------------------------------------------------------ CRUD

  public PageResult<DashboardSummary> list(long page, long size, String keyword, String status) {
    QueryWrapper<ReportDashboardEntity> wrapper =
        new QueryWrapper<ReportDashboardEntity>().eq("tenant_id", tenantId());
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("dashboard_name", kw).or().like("description", kw));
    }
    String st = trimToNull(status);
    if (st != null) {
      wrapper.eq("status", st.toUpperCase(Locale.ROOT));
    }
    wrapper.orderByDesc("updated_at").orderByDesc("id");
    Page<ReportDashboardEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<ReportDashboardEntity> result = dashboardMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::summary).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  /** Published dashboards visible to the current user's roles (browse list). */
  public List<DashboardSummary> available() {
    return listAllCurrentTenant().stream()
        .filter(d -> "PUBLISHED".equals(d.getStatus()))
        .filter(this::visibleToCurrentUser)
        .filter(d -> visibleRoleIds(d).isEmpty() || visibleToCurrentUser(d))
        .map(this::summary)
        .toList();
  }

  public DashboardView detail(long id) {
    ReportDashboardEntity entity = requireDashboard(id);
    return view(entity);
  }

  @Transactional
  public DashboardView create(DashboardSaveRequest request) {
    ReportDashboardEntity entity = new ReportDashboardEntity();
    applyMeta(entity, request);
    entity.setTenantId(tenantId());
    entity.setStatus("DRAFT");
    entity.setShareEnabled(0);
    dashboardMapper.insert(entity);
    List<WidgetSaveRequest> widgets = request.widgets() == null ? List.of() : request.widgets();
    replaceWidgets(entity, widgets);
    return view(requireDashboard(entity.getId()));
  }

  @Transactional
  public DashboardView update(long id, DashboardSaveRequest request) {
    ReportDashboardEntity entity = requireDashboard(id);
    applyMeta(entity, request);
    dashboardMapper.updateById(entity);
    if (request.widgets() != null) {
      replaceWidgets(entity, request.widgets());
    }
    return view(requireDashboard(id));
  }

  @Transactional
  public DashboardView saveWidgets(long id, List<WidgetSaveRequest> widgets) {
    ReportDashboardEntity entity = requireDashboard(id);
    replaceWidgets(entity, widgets == null ? List.of() : widgets);
    return view(requireDashboard(id));
  }

  @Transactional
  public void delete(long id) {
    requireDashboard(id);
    Long subscriptions =
        subscriptionMapper.selectCount(
            new QueryWrapper<ReportSubscriptionEntity>()
                .eq("tenant_id", tenantId())
                .eq("target_type", "DASHBOARD")
                .eq("target_id", id));
    if (subscriptions != null && subscriptions > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "看板被 " + subscriptions + " 个定时订阅引用，无法删除");
    }
    widgetMapper.delete(
        new QueryWrapper<ReportWidgetEntity>().eq("tenant_id", tenantId()).eq("dashboard_id", id));
    dashboardMapper.deleteById(id);
  }

  @Transactional
  public DashboardView publish(long id, boolean published) {
    ReportDashboardEntity entity = requireDashboard(id);
    entity.setStatus(published ? "PUBLISHED" : "DRAFT");
    entity.setPublishedAt(published ? LocalDateTime.now() : null);
    dashboardMapper.updateById(entity);
    return view(requireDashboard(id));
  }

  @Transactional
  public ShareView share(long id, ShareRequest request) {
    ReportDashboardEntity entity = requireDashboard(id);
    boolean enable = request != null && Boolean.TRUE.equals(request.enabled());
    boolean regenerate = request != null && Boolean.TRUE.equals(request.regenerate());
    if (enable
        && (entity.getShareToken() == null || entity.getShareToken().isBlank() || regenerate)) {
      entity.setShareToken(UUID.randomUUID().toString().replace("-", ""));
    }
    entity.setShareEnabled(enable ? 1 : 0);
    dashboardMapper.updateById(entity);
    String token = entity.getShareToken();
    String path = token == null ? null : "/report/dashboard/view?share=" + token;
    return new ShareView(enable, token, path);
  }

  // ------------------------------------------------------------------ previews

  /**
   * Designer preview: draft allowed, role visibility ignored; requires update/create permission.
   */
  public DashboardPreviewView previewForDesigner(long id) {
    ReportDashboardEntity entity = requireDashboard(id);
    return preview(entity, entity.getCacheSeconds() == null ? 0 : entity.getCacheSeconds());
  }

  /** Ad-hoc designer preview of unsaved widgets. */
  public DashboardPreviewView previewAdhoc(AdhocPreviewRequest request) {
    List<WidgetSaveRequest> widgets =
        request == null || request.widgets() == null ? List.of() : request.widgets();
    if (widgets.size() > 60) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "看板组件最多 60 个");
    }
    int gridCols = normalizeGridCols(request == null ? null : request.gridCols());
    int cacheSeconds = normalizeCacheSeconds(request == null ? null : request.cacheSeconds());
    List<WidgetView> views = new ArrayList<>();
    List<WidgetResult> results = new ArrayList<>();
    int index = 0;
    for (WidgetSaveRequest requestWidget : widgets) {
      WidgetSaveRequest normalized = normalizeWidget(requestWidget, gridCols, index++);
      WidgetView view = widgetView(normalized, datasetNames());
      views.add(view);
      results.add(runWidget(view, cacheSeconds));
    }
    return new DashboardPreviewView(
        null,
        "未保存预览",
        gridCols,
        request == null || request.refreshSeconds() == null ? 0 : request.refreshSeconds(),
        cacheSeconds,
        views,
        results);
  }

  /** Published viewer path: published + role visibility are enforced. */
  public DashboardPreviewView viewForViewer(long id) {
    ReportDashboardEntity entity = requireDashboard(id);
    if (!"PUBLISHED".equals(entity.getStatus())) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "看板尚未发布，无法浏览");
    }
    if (!visibleForCurrentRoles(entity)) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "当前角色无权查看该看板");
    }
    return preview(entity, entity.getCacheSeconds() == null ? 0 : entity.getCacheSeconds());
  }

  /**
   * Share-link path: token must be enabled on a published dashboard; role visibility is skipped.
   */
  public DashboardPreviewView viewByShareToken(String token) {
    String clean = token == null ? "" : token.trim();
    if (clean.isEmpty()) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "分享链接不存在或已失效");
    }
    ReportDashboardEntity entity =
        dashboardMapper.selectOne(
            new QueryWrapper<ReportDashboardEntity>()
                .eq("tenant_id", tenantId())
                .eq("share_token", clean));
    if (entity == null
        || !Integer.valueOf(1).equals(entity.getShareEnabled())
        || !"PUBLISHED".equals(entity.getStatus())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "分享链接不存在或已失效");
    }
    return preview(entity, entity.getCacheSeconds() == null ? 0 : entity.getCacheSeconds());
  }

  private DashboardPreviewView preview(ReportDashboardEntity entity, int cacheSeconds) {
    List<ReportWidgetEntity> widgets = widgets(entity.getId());
    Map<Long, String> names = datasetNames();
    List<WidgetView> views = new ArrayList<>();
    List<WidgetResult> results = new ArrayList<>();
    for (ReportWidgetEntity widget : widgets) {
      WidgetView view = widgetView(widget, names);
      views.add(view);
      results.add(runWidget(view, cacheSeconds));
    }
    return new DashboardPreviewView(
        entity.getId(),
        entity.getDashboardName(),
        entity.getGridCols() == null ? 12 : entity.getGridCols(),
        entity.getRefreshSeconds() == null ? 0 : entity.getRefreshSeconds(),
        cacheSeconds,
        views,
        results);
  }

  private WidgetResult runWidget(WidgetView view, int cacheSeconds) {
    try {
      ReportDatasetEntity dataset = datasetService.requireDataset(view.datasetId());
      DatasetRunResult result = queryExecutor.execute(dataset, view.params(), cacheSeconds);
      return new WidgetResult(
          view.id(),
          view.title(),
          view.widgetType(),
          view.fieldMap(),
          view.options(),
          result,
          null);
    } catch (BusinessException ex) {
      return new WidgetResult(
          view.id(),
          view.title(),
          view.widgetType(),
          view.fieldMap(),
          view.options(),
          null,
          ex.getMessage());
    }
  }

  // ------------------------------------------------------------------ visibility

  public boolean visibleForCurrentRoles(ReportDashboardEntity entity) {
    List<Long> visible = visibleRoleIds(entity);
    if (visible.isEmpty()) {
      return true;
    }
    List<Long> roles = userDirectoryService.findRoleIds(currentUserId());
    return visible.stream().anyMatch(roles::contains);
  }

  private boolean visibleToCurrentUser(ReportDashboardEntity entity) {
    List<Long> visible = visibleRoleIds(entity);
    if (visible.isEmpty()) {
      return true;
    }
    return visible.stream().anyMatch(userDirectoryService.findRoleIds(currentUserId())::contains);
  }

  public List<Long> visibleRoleIds(ReportDashboardEntity entity) {
    return parseLongs(entity.getVisibleRolesJson());
  }

  // ------------------------------------------------------------------ internals

  private void applyMeta(ReportDashboardEntity entity, DashboardSaveRequest request) {
    entity.setDashboardName(request.dashboardName().trim());
    entity.setDescription(request.description());
    entity.setGridCols(normalizeGridCols(request.gridCols()));
    int refresh = request.refreshSeconds() == null ? 0 : request.refreshSeconds();
    if (refresh < 0 || refresh > 3600) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "自动刷新秒数必须在 0–3600 之间");
    }
    entity.setRefreshSeconds(refresh);
    entity.setCacheSeconds(normalizeCacheSeconds(request.cacheSeconds()));
    List<Long> visible =
        request.visibleRoleIds() == null
            ? List.of()
            : request.visibleRoleIds().stream().distinct().toList();
    if (visible.size() > 100) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "可见角色最多 100 个");
    }
    Set<Long> validRoles = new HashSet<>();
    for (RoleBrief role : userDirectoryService.listActiveRoles()) {
      validRoles.add(role.id());
    }
    for (Long roleId : visible) {
      if (!validRoles.contains(roleId)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "可见角色不存在或已停用：" + roleId);
      }
    }
    entity.setVisibleRolesJson(visible.isEmpty() ? null : jsonMapper.writeValueAsString(visible));
  }

  private int normalizeGridCols(Integer gridCols) {
    int value = gridCols == null ? 12 : gridCols;
    if (value < 1 || value > 24) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "栅格列数必须在 1–24 之间");
    }
    return value;
  }

  private int normalizeCacheSeconds(Integer cacheSeconds) {
    int value = cacheSeconds == null ? 60 : cacheSeconds;
    if (value < 0 || value > properties.maxCacheSeconds()) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "缓存秒数必须在 0–" + properties.maxCacheSeconds() + " 之间");
    }
    return value;
  }

  private void replaceWidgets(ReportDashboardEntity dashboard, List<WidgetSaveRequest> widgets) {
    if (widgets.size() > 60) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "看板组件最多 60 个");
    }
    int gridCols = dashboard.getGridCols() == null ? 12 : dashboard.getGridCols();
    List<WidgetSaveRequest> normalized = new ArrayList<>();
    int index = 0;
    for (WidgetSaveRequest widget : widgets) {
      normalized.add(normalizeWidget(widget, gridCols, index++));
    }
    widgetMapper.delete(
        new QueryWrapper<ReportWidgetEntity>()
            .eq("tenant_id", tenantId())
            .eq("dashboard_id", dashboard.getId()));
    for (int i = 0; i < normalized.size(); i++) {
      WidgetSaveRequest request = normalized.get(i);
      ReportWidgetEntity entity = new ReportWidgetEntity();
      entity.setTenantId(tenantId());
      entity.setDashboardId(dashboard.getId());
      entity.setTitle(request.title());
      entity.setWidgetType(request.widgetType());
      entity.setDatasetId(request.datasetId());
      entity.setParamsJson(toJson(request.params()));
      entity.setFieldMapJson(toJson(request.fieldMap()));
      entity.setOptionsJson(toJson(request.options()));
      entity.setPosX(request.x());
      entity.setPosY(request.y());
      entity.setWidth(request.w());
      entity.setHeight(request.h());
      entity.setSortNo(i);
      widgetMapper.insert(entity);
    }
  }

  private WidgetSaveRequest normalizeWidget(WidgetSaveRequest request, int gridCols, int index) {
    if (request == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "看板组件不能为空");
    }
    String type =
        request.widgetType() == null ? "" : request.widgetType().trim().toUpperCase(Locale.ROOT);
    if (!WIDGET_TYPES.contains(type)) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "组件类型只能为 METRIC/LINE/BAR/PIE/TABLE：" + request.widgetType());
    }
    if (request.datasetId() == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "看板组件必须绑定数据集");
    }
    datasetService.requireDataset(request.datasetId());
    String title = request.title() == null ? "" : request.title().trim();
    if (title.isEmpty()) {
      title = type + " 组件";
    }
    if (title.length() > 128) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "组件标题不能超过 128 个字符");
    }
    int defaultW =
        switch (type) {
          case "METRIC" -> Math.min(3, gridCols);
          case "TABLE" -> gridCols;
          case "PIE" -> Math.min(4, gridCols);
          default -> Math.min(6, gridCols);
        };
    int defaultH =
        switch (type) {
          case "METRIC" -> 2;
          case "TABLE" -> 4;
          default -> 4;
        };
    int w = request.w() == null ? defaultW : request.w();
    int h = request.h() == null ? defaultH : request.h();
    int x = request.x() == null ? 0 : request.x();
    int y = request.y() == null ? 0 : request.y();
    if (w < 1 || w > gridCols) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "组件宽度必须在 1–" + gridCols + " 之间");
    }
    if (h < 1 || h > 60) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "组件高度必须在 1–60 之间");
    }
    if (x < 0 || x + w > gridCols) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "组件超出栅格列范围（x + w ≤ " + gridCols + "）");
    }
    if (y < 0 || y > 500) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "组件行位置必须在 0–500 之间");
    }
    if (request.params() != null && request.params().size() > 50) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "组件参数最多 50 个");
    }
    return new WidgetSaveRequest(
        title,
        type,
        request.datasetId(),
        request.params(),
        request.fieldMap(),
        request.options(),
        x,
        y,
        w,
        h);
  }

  private WidgetView widgetView(WidgetSaveRequest request, Map<Long, String> datasetNames) {
    return new WidgetView(
        null,
        request.title(),
        request.widgetType(),
        request.datasetId(),
        datasetNames.get(request.datasetId()),
        request.params() == null ? Map.of() : request.params(),
        request.fieldMap() == null ? Map.of() : request.fieldMap(),
        request.options() == null ? Map.of() : request.options(),
        request.x(),
        request.y(),
        request.w(),
        request.h());
  }

  private WidgetView widgetView(ReportWidgetEntity widget, Map<Long, String> datasetNames) {
    return new WidgetView(
        widget.getId(),
        widget.getTitle(),
        widget.getWidgetType(),
        widget.getDatasetId(),
        datasetNames.get(widget.getDatasetId()),
        readMap(widget.getParamsJson()),
        readMap(widget.getFieldMapJson()),
        readMap(widget.getOptionsJson()),
        widget.getPosX() == null ? 0 : widget.getPosX(),
        widget.getPosY() == null ? 0 : widget.getPosY(),
        widget.getWidth() == null ? 4 : widget.getWidth(),
        widget.getHeight() == null ? 4 : widget.getHeight());
  }

  private DashboardView view(ReportDashboardEntity entity) {
    Map<Long, String> names = datasetNames();
    List<WidgetView> widgets =
        widgets(entity.getId()).stream().map(w -> widgetView(w, names)).toList();
    return new DashboardView(
        entity.getId(),
        entity.getDashboardName(),
        entity.getDescription(),
        entity.getGridCols() == null ? 12 : entity.getGridCols(),
        entity.getStatus(),
        visibleRoleIds(entity),
        entity.getRefreshSeconds() == null ? 0 : entity.getRefreshSeconds(),
        entity.getCacheSeconds() == null ? 0 : entity.getCacheSeconds(),
        Integer.valueOf(1).equals(entity.getShareEnabled()),
        entity.getShareToken(),
        entity.getPublishedAt(),
        entity.getCreatedAt(),
        entity.getUpdatedAt(),
        widgets);
  }

  private DashboardSummary summary(ReportDashboardEntity entity) {
    Long count =
        widgetMapper.selectCount(
            new QueryWrapper<ReportWidgetEntity>()
                .eq("tenant_id", tenantId())
                .eq("dashboard_id", entity.getId()));
    return new DashboardSummary(
        entity.getId(),
        entity.getDashboardName(),
        entity.getDescription(),
        entity.getGridCols() == null ? 12 : entity.getGridCols(),
        entity.getStatus(),
        visibleRoleIds(entity),
        entity.getRefreshSeconds() == null ? 0 : entity.getRefreshSeconds(),
        entity.getCacheSeconds() == null ? 0 : entity.getCacheSeconds(),
        Integer.valueOf(1).equals(entity.getShareEnabled()),
        entity.getPublishedAt(),
        entity.getUpdatedAt(),
        count == null ? 0 : count.intValue());
  }

  private List<ReportDashboardEntity> listAllCurrentTenant() {
    return dashboardMapper.selectList(
        new QueryWrapper<ReportDashboardEntity>()
            .eq("tenant_id", tenantId())
            .orderByDesc("updated_at")
            .orderByDesc("id"));
  }

  private List<ReportWidgetEntity> widgets(long dashboardId) {
    return widgetMapper.selectList(
        new QueryWrapper<ReportWidgetEntity>()
            .eq("tenant_id", tenantId())
            .eq("dashboard_id", dashboardId)
            .orderByAsc("sort_no")
            .orderByAsc("id"));
  }

  private Map<Long, String> datasetNames() {
    Map<Long, String> names = new HashMap<>();
    for (ReportDatasetEntity dataset :
        datasetMapper.selectList(
            new QueryWrapper<ReportDatasetEntity>().eq("tenant_id", tenantId()))) {
      names.put(dataset.getId(), dataset.getDatasetName());
    }
    return names;
  }

  private List<Long> parseLongs(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      Long[] arr = jsonMapper.readValue(json, Long[].class);
      return arr == null ? List.of() : List.of(arr);
    } catch (Exception ex) {
      return List.of();
    }
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> readMap(String json) {
    if (json == null || json.isBlank()) {
      return new LinkedHashMap<>();
    }
    try {
      Map<String, Object> map = jsonMapper.readValue(json, Map.class);
      return map == null ? new LinkedHashMap<>() : map;
    } catch (Exception ex) {
      return new LinkedHashMap<>();
    }
  }

  private String toJson(Map<String, Object> map) {
    if (map == null || map.isEmpty()) {
      return null;
    }
    return jsonMapper.writeValueAsString(map);
  }

  private ReportDashboardEntity requireDashboard(long id) {
    ReportDashboardEntity entity =
        dashboardMapper.selectOne(
            new QueryWrapper<ReportDashboardEntity>().eq("tenant_id", tenantId()).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "看板不存在或无权访问");
    }
    return entity;
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long currentUserId() {
    Long userId = TenantContext.getUserId();
    if (userId == null) {
      throw new UnauthenticatedException();
    }
    return userId;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }
}
