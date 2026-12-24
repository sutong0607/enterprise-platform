package com.enterprise.platform.report.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationRequest;
import com.enterprise.platform.message.service.NotificationService;
import com.enterprise.platform.report.config.ReportProperties;
import com.enterprise.platform.report.dto.ReportDtos.DashboardPreviewView;
import com.enterprise.platform.report.dto.ReportDtos.DatasetRunResult;
import com.enterprise.platform.report.dto.ReportDtos.WidgetResult;
import com.enterprise.platform.report.entity.ReportDatasetEntity;
import com.enterprise.platform.report.entity.ReportSnapshotEntity;
import com.enterprise.platform.report.entity.ReportSubscriptionEntity;
import com.enterprise.platform.report.mapper.ReportDatasetMapper;
import com.enterprise.platform.report.mapper.ReportSnapshotMapper;
import com.enterprise.platform.report.mapper.ReportSubscriptionMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Executes one report subscription: builds a snapshot (row-limited) from the dashboard/dataset,
 * sends it through the Stage 7 notification centre (SITE/EMAIL channels) and records a
 * report_snapshot run. Row/column policies of the subscription creator are applied.
 */
@Service
public class ReportSubscriptionExecutionService {

  private static final Logger log =
      LoggerFactory.getLogger(ReportSubscriptionExecutionService.class);
  private static final Pattern EMAIL =
      Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

  private final ReportSubscriptionMapper subscriptionMapper;
  private final ReportSnapshotMapper snapshotMapper;
  private final ReportDatasetMapper datasetMapper;
  private final ReportDashboardService dashboardService;
  private final ReportDatasetService datasetService;
  private final ReportQueryExecutor queryExecutor;
  private final UserDirectoryService userDirectoryService;
  private final NotificationService notificationService;
  private final ReportParamSupport paramSupport;
  private final ReportProperties properties;
  private final JsonMapper jsonMapper;

  public ReportSubscriptionExecutionService(
      ReportSubscriptionMapper subscriptionMapper,
      ReportSnapshotMapper snapshotMapper,
      ReportDatasetMapper datasetMapper,
      ReportDashboardService dashboardService,
      ReportDatasetService datasetService,
      ReportQueryExecutor queryExecutor,
      UserDirectoryService userDirectoryService,
      NotificationService notificationService,
      ReportParamSupport paramSupport,
      ReportProperties properties,
      JsonMapper jsonMapper) {
    this.subscriptionMapper = subscriptionMapper;
    this.snapshotMapper = snapshotMapper;
    this.datasetMapper = datasetMapper;
    this.dashboardService = dashboardService;
    this.datasetService = datasetService;
    this.queryExecutor = queryExecutor;
    this.userDirectoryService = userDirectoryService;
    this.notificationService = notificationService;
    this.paramSupport = paramSupport;
    this.properties = properties;
    this.jsonMapper = jsonMapper;
  }

  /** Entry point for the scheduler job handler and manual "run now". */
  public ReportSnapshotEntity execute(long subscriptionId, String triggerType) {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    ReportSubscriptionEntity subscription =
        subscriptionMapper.selectOne(
            new QueryWrapper<ReportSubscriptionEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", subscriptionId));
    if (subscription == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "报表订阅不存在或无权访问");
    }
    long creator = subscription.getCreatedBy() == null ? 0L : subscription.getCreatedBy();
    TenantContext.Snapshot snapshot =
        TenantContext.Snapshot.from(new CurrentUser(creator, tenantId, "report-subscription"));
    ReportSnapshotEntity[] holder = new ReportSnapshotEntity[1];
    TenantContext.runWith(snapshot, () -> holder[0] = runAsCreator(subscription, triggerType));
    return holder[0];
  }

  private ReportSnapshotEntity runAsCreator(
      ReportSubscriptionEntity subscription, String triggerType) {
    String title = truncate("报表订阅：" + subscription.getSubscriptionName(), 250);
    try {
      Prepared prepared = prepare(subscription);
      return deliver(subscription, triggerType, title, prepared);
    } catch (BusinessException ex) {
      ReportSnapshotEntity failed =
          persistFailure(subscription, triggerType, title, ex.getMessage());
      throw ex;
    } catch (RuntimeException ex) {
      ReportSnapshotEntity failed =
          persistFailure(
              subscription,
              triggerType,
              title,
              ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
      throw new BusinessException(
          ErrorCode.BUSINESS_ERROR,
          "报表订阅执行失败："
              + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()));
    }
  }

  private record Prepared(
      String snapshotJson, String summary, String linkPath, String targetName, int totalRows) {}

  private Prepared prepare(ReportSubscriptionEntity subscription) {
    String targetType = subscription.getTargetType();
    int cap = Math.max(10, properties.maxSnapshotRows());
    if ("DASHBOARD".equals(targetType)) {
      DashboardPreviewView preview =
          dashboardService.previewForDesigner(subscription.getTargetId());
      List<WidgetResult> trimmed = new ArrayList<>();
      StringBuilder summary = new StringBuilder();
      summary.append("看板《").append(preview.dashboardName()).append("》");
      int totalRows = 0;
      for (WidgetResult result : preview.results()) {
        if (result.data() != null) {
          DatasetRunResult data = result.data();
          int keep = Math.min(cap, data.rows().size());
          List<Map<String, Object>> rows = new ArrayList<>(data.rows().subList(0, keep));
          DatasetRunResult limited =
              new DatasetRunResult(
                  data.dataSource(),
                  data.columns(),
                  rows,
                  data.truncated() || keep < data.rows().size(),
                  keep,
                  data.maxRows(),
                  data.durationMs(),
                  data.cached());
          trimmed.add(
              new WidgetResult(
                  result.widgetId(),
                  result.title(),
                  result.widgetType(),
                  result.fieldMap(),
                  result.options(),
                  limited,
                  result.error()));
          totalRows += keep;
          appendWidgetSummary(summary, result, rows);
        } else {
          trimmed.add(result);
        }
      }
      summary
          .append("，共 ")
          .append(preview.results().size())
          .append(" 个组件、")
          .append(totalRows)
          .append(" 行数据快照");
      DashboardPreviewView limitedView =
          new DashboardPreviewView(
              preview.dashboardId(),
              preview.dashboardName(),
              preview.gridCols(),
              preview.refreshSeconds(),
              preview.cacheSeconds(),
              preview.widgets(),
              trimmed);
      return new Prepared(
          jsonMapper.writeValueAsString(limitedView),
          truncate(summary.toString(), 1900),
          "/report/dashboard/view?id=" + subscription.getTargetId(),
          preview.dashboardName(),
          totalRows);
    }
    if ("DATASET".equals(targetType)) {
      ReportDatasetEntity dataset = datasetService.requireDataset(subscription.getTargetId());
      Map<String, Object> params = readMap(subscription.getParamsJson());
      DatasetRunResult result = queryExecutor.execute(dataset, params, 0);
      int keep = Math.min(cap, result.rows().size());
      List<Map<String, Object>> rows = new ArrayList<>(result.rows().subList(0, keep));
      DatasetRunResult limited =
          new DatasetRunResult(
              result.dataSource(),
              result.columns(),
              rows,
              result.truncated() || keep < result.rows().size(),
              keep,
              result.maxRows(),
              result.durationMs(),
              result.cached());
      StringBuilder summary = new StringBuilder();
      summary
          .append("数据集《")
          .append(dataset.getDatasetName())
          .append("》")
          .append("返回 ")
          .append(result.rowCount())
          .append(" 行（上限 ")
          .append(result.maxRows())
          .append("）");
      List<String> labels = result.columns().stream().map(c -> c.label()).toList();
      if (!labels.isEmpty()) {
        summary.append("，列：").append(String.join("、", labels));
      }
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("targetType", "DATASET");
      body.put("datasetName", dataset.getDatasetName());
      body.put("result", limited);
      return new Prepared(
          jsonMapper.writeValueAsString(body),
          truncate(summary.toString(), 1900),
          "/report/dataset?id=" + subscription.getTargetId(),
          dataset.getDatasetName(),
          result.rowCount());
    }
    throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅目标类型不合法：" + targetType);
  }

  private void appendWidgetSummary(
      StringBuilder summary, WidgetResult result, List<Map<String, Object>> rows) {
    summary.append("\n· ").append(result.title() == null ? "组件" : result.title());
    if (result.error() != null) {
      summary.append("（失败：").append(result.error()).append("）");
      return;
    }
    if ("METRIC".equals(result.widgetType()) && !rows.isEmpty()) {
      Map<String, Object> fieldMap = result.fieldMap();
      String valueField =
          fieldMap == null ? null : String.valueOf(fieldMap.getOrDefault("valueField", ""));
      if (valueField != null && !valueField.isBlank() && !"null".equals(valueField)) {
        Object value = rows.get(0).get(valueField);
        summary.append("：").append(value == null ? "-" : value);
      }
    } else {
      summary.append("：").append(rows.size()).append(" 行");
    }
  }

  private ReportSnapshotEntity deliver(
      ReportSubscriptionEntity subscription, String triggerType, String title, Prepared prepared) {
    Long tenantId = TenantContext.getTenantId();
    List<String> channels = splitChannels(subscription.getChannels());
    Set<Long> userIds = new LinkedHashSet<>();
    Set<String> externalEmails = new LinkedHashSet<>();
    List<String> skipped = new ArrayList<>();
    List<Map<String, Object>> recipients = parseRecipients(subscription.getRecipientsJson());
    for (Map<String, Object> recipient : recipients) {
      String type = String.valueOf(recipient.getOrDefault("type", "")).toUpperCase();
      String value = String.valueOf(recipient.getOrDefault("value", "")).trim();
      if ("USER".equals(type)) {
        Long userId = parseLong(value);
        if (userId != null && userDirectoryService.existsActiveUser(userId)) {
          userIds.add(userId);
        } else {
          skipped.add("USER:" + value);
        }
      } else if ("ROLE".equals(type)) {
        Long roleId = parseLong(value);
        if (roleId != null) {
          List<Long> roleUsers = userDirectoryService.findActiveUserIdsByRoleId(roleId);
          if (roleUsers.isEmpty()) {
            skipped.add("ROLE:" + value);
          }
          userIds.addAll(roleUsers);
        } else {
          skipped.add("ROLE:" + value);
        }
      } else if ("EMAIL".equals(type)) {
        if (EMAIL.matcher(value).matches()) {
          List<Long> emailUsers = userDirectoryService.findActiveUserIdsByEmail(value);
          if (!emailUsers.isEmpty()) {
            userIds.addAll(emailUsers);
          } else {
            externalEmails.add(value);
          }
        } else {
          skipped.add("EMAIL:" + value);
        }
      } else {
        skipped.add(type + ":" + value);
      }
    }

    String content =
        truncate(
            "【报表订阅】"
                + subscription.getSubscriptionName()
                + "\n"
                + prepared.summary()
                + "\n查看："
                + prepared.linkPath(),
            9000);
    int notified = 0;
    int failed = 0;
    String notificationFailure = null;
    for (Long userId : userIds) {
      try {
        notificationService.send(
            new SendNotificationRequest(
                userId, "SYSTEM", title, content, channels, null, null, prepared.linkPath()));
        notified++;
      } catch (RuntimeException ex) {
        failed++;
        notificationFailure = ex.getMessage();
        log.warn(
            "Report subscription {} notification to user {} failed: {}",
            subscription.getId(),
            userId,
            ex.getMessage());
      }
    }
    for (String email : externalEmails) {
      // Stage 7 e-mail channel is a Mock: log the delivery for addresses without a system user.
      log.info(
          "[MOCK EMAIL][REPORT] tenant={} to={} title={} content={}",
          tenantId,
          email,
          title,
          content);
      notified++;
    }
    String summary = truncate(prepared.summary(), 1900);
    if (!skipped.isEmpty()) {
      summary = truncate(summary + "\n未解析接收人：" + String.join(", ", skipped), 1900);
    }
    boolean success = failed == 0 && notified > 0;
    ReportSnapshotEntity snapshot = new ReportSnapshotEntity();
    snapshot.setTenantId(tenantId);
    snapshot.setSubscriptionId(subscription.getId());
    snapshot.setTriggerType(triggerType);
    snapshot.setStatus(success ? "SUCCESS" : "FAILED");
    snapshot.setTitle(title);
    snapshot.setSummary(summary);
    snapshot.setSnapshotJson(prepared.snapshotJson());
    snapshot.setRecipientCount(userIds.size() + externalEmails.size());
    snapshot.setNotifiedCount(notified);
    snapshot.setErrorMessage(
        success
            ? null
            : (notificationFailure != null
                ? truncate("通知发送失败：" + notificationFailure, 500)
                : "没有可用接收人（或通知全部失败）"));
    snapshotMapper.insert(snapshot);
    updateSubscriptionStatus(subscription, snapshot.getStatus(), summary);
    log.info(
        "report-subscription executed id={} name={} trigger={} status={} recipients={} notified={} rows={}",
        subscription.getId(),
        subscription.getSubscriptionName(),
        triggerType,
        snapshot.getStatus(),
        snapshot.getRecipientCount(),
        notified,
        prepared.totalRows());
    if (!success) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, snapshot.getErrorMessage());
    }
    return snapshot;
  }

  private ReportSnapshotEntity persistFailure(
      ReportSubscriptionEntity subscription, String triggerType, String title, String message) {
    Long tenantId = TenantContext.getTenantId();
    String error = truncate(message == null ? "订阅执行失败" : message, 900);
    ReportSnapshotEntity snapshot = new ReportSnapshotEntity();
    snapshot.setTenantId(tenantId);
    snapshot.setSubscriptionId(subscription.getId());
    snapshot.setTriggerType(triggerType);
    snapshot.setStatus("FAILED");
    snapshot.setTitle(title);
    snapshot.setSummary(truncate("订阅执行失败：" + error, 1900));
    snapshot.setSnapshotJson(null);
    snapshot.setRecipientCount(0);
    snapshot.setNotifiedCount(0);
    snapshot.setErrorMessage(error);
    snapshotMapper.insert(snapshot);
    updateSubscriptionStatus(subscription, "FAILED", truncate("订阅执行失败：" + error, 1000));
    return snapshot;
  }

  private void updateSubscriptionStatus(
      ReportSubscriptionEntity subscription, String status, String message) {
    // Load the full row first: clearable fields use FieldStrategy.ALWAYS (paramsJson), so a
    // partial patch entity would wipe them.
    ReportSubscriptionEntity loaded = subscriptionMapper.selectById(subscription.getId());
    ReportSubscriptionEntity target = loaded == null ? subscription : loaded;
    target.setLastRunAt(LocalDateTime.now());
    target.setLastStatus(status);
    target.setLastMessage(truncate(message, 1000));
    subscriptionMapper.updateById(target);
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> parseRecipients(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      List<Map<String, Object>> list = jsonMapper.readValue(json, List.class);
      return list == null ? List.of() : list;
    } catch (Exception ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅接收人配置损坏");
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
      throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅参数配置损坏");
    }
  }

  private List<String> splitChannels(String csv) {
    if (csv == null || csv.isBlank()) {
      return List.of("SITE");
    }
    List<String> out = new ArrayList<>();
    for (String part : csv.split(",")) {
      String trimmed = part.trim().toUpperCase();
      if (!trimmed.isEmpty()) {
        out.add(trimmed);
      }
    }
    return out.isEmpty() ? List.of("SITE") : out;
  }

  private Long parseLong(String value) {
    try {
      return Long.parseLong(value);
    } catch (RuntimeException ex) {
      return null;
    }
  }

  private static String truncate(String value, int max) {
    if (value == null) {
      return null;
    }
    return value.length() <= max ? value : value.substring(0, max);
  }
}
