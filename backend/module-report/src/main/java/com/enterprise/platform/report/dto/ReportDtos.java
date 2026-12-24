package com.enterprise.platform.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Request/response payloads of the Stage 11 report module. */
public final class ReportDtos {

  private ReportDtos() {}

  // ------------------------------------------------------------------ dataset

  public record ParamDef(
      String name, String label, String type, String defaultValue, Boolean required) {}

  public record FieldDef(String name, String label, String type) {}

  public record DatasetSaveRequest(
      @NotBlank(message = "数据集名称不能为空") @Size(max = 128, message = "数据集名称不能超过 128 个字符") String datasetName,
      @Size(max = 500, message = "说明不能超过 500 个字符") String description,
      @NotBlank(message = "SQL 模板不能为空") @Size(max = 20000, message = "SQL 模板不能超过 20000 个字符") String sqlTemplate,
      List<ParamDef> params,
      List<FieldDef> fields,
      Integer timeoutSeconds,
      Integer maxRows,
      Integer cacheSeconds) {}

  public record DatasetView(
      Long id,
      String datasetName,
      String description,
      String sqlTemplate,
      List<ParamDef> params,
      List<FieldDef> fields,
      int timeoutSeconds,
      int maxRows,
      int cacheSeconds,
      Long createdBy,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record DatasetRunRequest(Map<String, Object> params) {}

  public record ColumnDef(String name, String label, String type) {}

  public record DatasetRunResult(
      String dataSource,
      List<ColumnDef> columns,
      List<Map<String, Object>> rows,
      boolean truncated,
      int rowCount,
      int maxRows,
      int durationMs,
      boolean cached) {}

  public record RuleItem(
      Long roleId,
      String ruleType,
      String rowColumn,
      String filterExpr,
      List<String> hiddenColumns) {}

  public record RuleSaveRequest(List<RuleItem> rules) {}

  public record RuleView(
      Long id,
      Long roleId,
      String roleCode,
      String roleName,
      String ruleType,
      String rowColumn,
      String filterExpr,
      List<String> hiddenColumns) {}

  public record DatasetDetailView(DatasetView dataset, List<RuleView> rules) {}

  // ------------------------------------------------------------------ dashboard

  public record WidgetSaveRequest(
      @Size(max = 128, message = "组件标题不能超过 128 个字符") String title,
      @NotBlank(message = "组件类型不能为空") String widgetType,
      @NotNull(message = "数据集不能为空") Long datasetId,
      Map<String, Object> params,
      Map<String, Object> fieldMap,
      Map<String, Object> options,
      Integer x,
      Integer y,
      Integer w,
      Integer h) {}

  public record WidgetView(
      Long id,
      String title,
      String widgetType,
      Long datasetId,
      String datasetName,
      Map<String, Object> params,
      Map<String, Object> fieldMap,
      Map<String, Object> options,
      int x,
      int y,
      int w,
      int h) {}

  public record DashboardSaveRequest(
      @NotBlank(message = "看板名称不能为空") @Size(max = 128, message = "看板名称不能超过 128 个字符") String dashboardName,
      @Size(max = 500, message = "说明不能超过 500 个字符") String description,
      Integer gridCols,
      List<Long> visibleRoleIds,
      Integer refreshSeconds,
      Integer cacheSeconds,
      List<WidgetSaveRequest> widgets) {}

  public record DashboardView(
      Long id,
      String dashboardName,
      String description,
      int gridCols,
      String status,
      List<Long> visibleRoleIds,
      int refreshSeconds,
      int cacheSeconds,
      boolean shareEnabled,
      String shareToken,
      LocalDateTime publishedAt,
      LocalDateTime createdAt,
      LocalDateTime updatedAt,
      List<WidgetView> widgets) {}

  public record DashboardSummary(
      Long id,
      String dashboardName,
      String description,
      int gridCols,
      String status,
      List<Long> visibleRoleIds,
      int refreshSeconds,
      int cacheSeconds,
      boolean shareEnabled,
      LocalDateTime publishedAt,
      LocalDateTime updatedAt,
      int widgetCount) {}

  public record WidgetResult(
      Long widgetId,
      String title,
      String widgetType,
      Map<String, Object> fieldMap,
      Map<String, Object> options,
      DatasetRunResult data,
      String error) {}

  public record AdhocPreviewRequest(
      List<WidgetSaveRequest> widgets,
      Integer gridCols,
      Integer refreshSeconds,
      Integer cacheSeconds) {}

  public record DashboardPreviewView(
      Long dashboardId,
      String dashboardName,
      int gridCols,
      int refreshSeconds,
      int cacheSeconds,
      List<WidgetView> widgets,
      List<WidgetResult> results) {}

  public record ShareRequest(Boolean enabled, Boolean regenerate) {}

  public record ShareView(boolean enabled, String shareToken, String sharePath) {}

  // ------------------------------------------------------------------ subscription

  public record Recipient(String type, String value) {}

  public record SubscriptionSaveRequest(
      @NotBlank(message = "订阅名称不能为空") @Size(max = 128, message = "订阅名称不能超过 128 个字符") String subscriptionName,
      @NotBlank(message = "目标类型不能为空") String targetType,
      @NotNull(message = "目标不能为空") Long targetId,
      @NotBlank(message = "Cron 表达式不能为空") @Size(max = 128, message = "Cron 表达式不能超过 128 个字符") String cronExpression,
      @NotEmpty(message = "接收人不能为空") List<Recipient> recipients,
      List<String> channels,
      Map<String, Object> params,
      Boolean enabled) {}

  public record SubscriptionView(
      Long id,
      String subscriptionName,
      String targetType,
      Long targetId,
      String targetName,
      String cronExpression,
      List<Recipient> recipients,
      List<String> channels,
      Map<String, Object> params,
      boolean enabled,
      Long jobId,
      LocalDateTime nextRunAt,
      LocalDateTime lastRunAt,
      String lastStatus,
      String lastMessage,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {}

  public record SnapshotView(
      Long id,
      Long subscriptionId,
      String triggerType,
      String status,
      String title,
      String summary,
      int recipientCount,
      int notifiedCount,
      String errorMessage,
      LocalDateTime createdAt) {}

  public record RunResult(
      Long snapshotId, String status, String message, int recipientCount, int notifiedCount) {}

  // ------------------------------------------------------------------ export / options

  public record ExportRequest(
      @NotBlank(message = "导出目标类型不能为空") String targetType,
      @NotNull(message = "导出目标不能为空") Long targetId,
      Map<String, Object> params) {}

  public record RoleOption(Long id, String code, String name) {}

  public record UserOption(Long id, String name, Long deptId) {}

  public record DatasetOption(Long id, String name) {}

  public record DashboardOption(Long id, String name, String status) {}

  public record DataSourceInfo(String active, boolean configured, String url, String username) {}

  public record ReportOptions(
      List<RoleOption> roles,
      List<UserOption> users,
      List<DatasetOption> datasets,
      List<DashboardOption> dashboards,
      DataSourceInfo dataSource) {}
}
