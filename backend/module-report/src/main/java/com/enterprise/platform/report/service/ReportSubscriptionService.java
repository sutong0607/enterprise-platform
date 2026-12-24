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
import com.enterprise.platform.message.dto.MessageDtos.JobSaveRequest;
import com.enterprise.platform.message.dto.MessageDtos.JobView;
import com.enterprise.platform.message.service.JobService;
import com.enterprise.platform.report.dto.ReportDtos.Recipient;
import com.enterprise.platform.report.dto.ReportDtos.RunResult;
import com.enterprise.platform.report.dto.ReportDtos.SnapshotView;
import com.enterprise.platform.report.dto.ReportDtos.SubscriptionSaveRequest;
import com.enterprise.platform.report.dto.ReportDtos.SubscriptionView;
import com.enterprise.platform.report.entity.ReportDashboardEntity;
import com.enterprise.platform.report.entity.ReportDatasetEntity;
import com.enterprise.platform.report.entity.ReportSnapshotEntity;
import com.enterprise.platform.report.entity.ReportSubscriptionEntity;
import com.enterprise.platform.report.mapper.ReportDashboardMapper;
import com.enterprise.platform.report.mapper.ReportDatasetMapper;
import com.enterprise.platform.report.mapper.ReportSnapshotMapper;
import com.enterprise.platform.report.mapper.ReportSubscriptionMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Subscription CRUD. Every subscription owns a sys_job row (invoke_target=report.subscription)
 * managed through the Stage 7 JobService; the existing JobScheduler triggers it on cron and the
 * registered ReportSubscriptionJobHandler builds the snapshot + sends notifications.
 */
@Service
public class ReportSubscriptionService {

  private static final Pattern EMAIL =
      Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
  private static final Set<String> CHANNELS = Set.of("SITE", "EMAIL");

  private final ReportSubscriptionMapper subscriptionMapper;
  private final ReportSnapshotMapper snapshotMapper;
  private final ReportDashboardMapper dashboardMapper;
  private final ReportDatasetMapper datasetMapper;
  private final ReportSubscriptionExecutionService executionService;
  private final JobService jobService;
  private final UserDirectoryService userDirectoryService;
  private final JsonMapper jsonMapper;

  public ReportSubscriptionService(
      ReportSubscriptionMapper subscriptionMapper,
      ReportSnapshotMapper snapshotMapper,
      ReportDashboardMapper dashboardMapper,
      ReportDatasetMapper datasetMapper,
      ReportSubscriptionExecutionService executionService,
      JobService jobService,
      UserDirectoryService userDirectoryService,
      JsonMapper jsonMapper) {
    this.subscriptionMapper = subscriptionMapper;
    this.snapshotMapper = snapshotMapper;
    this.dashboardMapper = dashboardMapper;
    this.datasetMapper = datasetMapper;
    this.executionService = executionService;
    this.jobService = jobService;
    this.userDirectoryService = userDirectoryService;
    this.jsonMapper = jsonMapper;
  }

  public PageResult<SubscriptionView> list(
      long page, long size, String keyword, String targetType, Integer enabled) {
    QueryWrapper<ReportSubscriptionEntity> wrapper =
        new QueryWrapper<ReportSubscriptionEntity>().eq("tenant_id", tenantId());
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("subscription_name", kw).or().like("cron_expression", kw));
    }
    String tt = trimToNull(targetType);
    if (tt != null) {
      wrapper.eq("target_type", tt.toUpperCase(Locale.ROOT));
    }
    if (enabled != null) {
      wrapper.eq("enabled", enabled);
    }
    wrapper.orderByDesc("updated_at").orderByDesc("id");
    Page<ReportSubscriptionEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<ReportSubscriptionEntity> result = subscriptionMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::view).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  public SubscriptionView get(long id) {
    return view(requireSubscription(id));
  }

  @Transactional
  public SubscriptionView create(SubscriptionSaveRequest request) {
    ReportSubscriptionEntity entity = new ReportSubscriptionEntity();
    entity.setTenantId(tenantId());
    apply(entity, request);
    entity.setEnabled(Boolean.FALSE.equals(request.enabled()) ? 0 : 1);
    subscriptionMapper.insert(entity);
    JobView job = jobService.create(jobRequest(entity));
    entity.setJobId(job.id());
    subscriptionMapper.updateById(entity);
    return view(requireSubscription(entity.getId()));
  }

  @Transactional
  public SubscriptionView update(long id, SubscriptionSaveRequest request) {
    ReportSubscriptionEntity entity = requireSubscription(id);
    apply(entity, request);
    entity.setEnabled(Boolean.FALSE.equals(request.enabled()) ? 0 : 1);
    subscriptionMapper.updateById(entity);
    if (entity.getJobId() == null) {
      JobView job = jobService.create(jobRequest(entity));
      entity.setJobId(job.id());
      subscriptionMapper.updateById(entity);
    } else {
      try {
        jobService.update(entity.getJobId(), jobRequest(entity));
      } catch (BusinessException ex) {
        if (ex.getErrorCode() != ErrorCode.NOT_FOUND) {
          throw ex;
        }
        JobView job = jobService.create(jobRequest(entity));
        entity.setJobId(job.id());
        subscriptionMapper.updateById(entity);
      }
    }
    return view(requireSubscription(id));
  }

  @Transactional
  public void delete(long id) {
    ReportSubscriptionEntity entity = requireSubscription(id);
    if (entity.getJobId() != null) {
      try {
        jobService.delete(entity.getJobId());
      } catch (BusinessException ex) {
        if (ex.getErrorCode() != ErrorCode.NOT_FOUND) {
          throw ex;
        }
      }
    }
    subscriptionMapper.deleteById(id);
  }

  public PageResult<SnapshotView> runs(long subscriptionId, long page, long size) {
    requireSubscription(subscriptionId);
    QueryWrapper<ReportSnapshotEntity> wrapper =
        new QueryWrapper<ReportSnapshotEntity>()
            .eq("tenant_id", tenantId())
            .eq("subscription_id", subscriptionId)
            .orderByDesc("id");
    Page<ReportSnapshotEntity> query =
        new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<ReportSnapshotEntity> result = snapshotMapper.selectPage(query, wrapper);
    return PageResult.of(
        result.getRecords().stream().map(this::snapshotView).toList(),
        result.getTotal(),
        result.getCurrent(),
        result.getSize());
  }

  /** Manual run: builds the snapshot and sends notifications synchronously (trigger=MANUAL). */
  public RunResult runNow(long id) {
    requireSubscription(id);
    try {
      ReportSnapshotEntity snapshot = executionService.execute(id, "MANUAL");
      return new RunResult(
          snapshot.getId(),
          snapshot.getStatus(),
          truncate(
              snapshot.getSummary() == null ? snapshot.getErrorMessage() : snapshot.getSummary(),
              500),
          snapshot.getRecipientCount() == null ? 0 : snapshot.getRecipientCount(),
          snapshot.getNotifiedCount() == null ? 0 : snapshot.getNotifiedCount());
    } catch (BusinessException ex) {
      ReportSnapshotEntity latest = latestSnapshot(id);
      return new RunResult(
          latest == null ? null : latest.getId(),
          latest == null ? "FAILED" : latest.getStatus(),
          truncate(ex.getMessage(), 500),
          latest == null || latest.getRecipientCount() == null ? 0 : latest.getRecipientCount(),
          latest == null || latest.getNotifiedCount() == null ? 0 : latest.getNotifiedCount());
    }
  }

  private ReportSnapshotEntity latestSnapshot(long subscriptionId) {
    List<ReportSnapshotEntity> rows =
        snapshotMapper.selectList(
            new QueryWrapper<ReportSnapshotEntity>()
                .eq("tenant_id", tenantId())
                .eq("subscription_id", subscriptionId)
                .orderByDesc("id")
                .last("LIMIT 1"));
    return rows.isEmpty() ? null : rows.get(0);
  }

  // ------------------------------------------------------------------ validation

  private void apply(ReportSubscriptionEntity entity, SubscriptionSaveRequest request) {
    String name = request.subscriptionName().trim();
    String targetType = request.targetType().trim().toUpperCase(Locale.ROOT);
    if (!Set.of("DASHBOARD", "DATASET").contains(targetType)) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "目标类型只能为 DASHBOARD/DATASET");
    }
    requireTarget(targetType, request.targetId());
    String cronText = request.cronExpression().trim();
    CronExpression cron;
    try {
      cron = CronExpression.parse(cronText);
    } catch (IllegalArgumentException ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "Cron 表达式不合法（Spring 6 段格式，如 0 0 9 * * *）：" + cronText);
    }
    if (cron.next(LocalDateTime.now()) == null) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "Cron 表达式没有可执行的未来时间：" + cronText);
    }
    List<Recipient> recipients = request.recipients() == null ? List.of() : request.recipients();
    if (recipients.isEmpty()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "至少配置一个接收人");
    }
    if (recipients.size() > 50) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "接收人最多 50 个");
    }
    Map<Long, String> roles = new LinkedHashMap<>();
    for (RoleBrief role : userDirectoryService.listActiveRoles()) {
      roles.put(role.id(), role.name());
    }
    List<Recipient> normalizedRecipients = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (Recipient recipient : recipients) {
      if (recipient == null || recipient.type() == null || recipient.value() == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "接收人配置不完整");
      }
      String type = recipient.type().trim().toUpperCase(Locale.ROOT);
      String value = recipient.value().trim();
      if (value.isEmpty()) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "接收人不能为空");
      }
      if (!seen.add(type + ":" + value)) {
        continue;
      }
      if ("USER".equals(type)) {
        Long userId = parseLong(value);
        if (userId == null || !userDirectoryService.existsActiveUser(userId)) {
          throw new BusinessException(ErrorCode.PARAM_ERROR, "接收用户不存在或已停用：" + value);
        }
      } else if ("ROLE".equals(type)) {
        Long roleId = parseLong(value);
        if (roleId == null || !roles.containsKey(roleId)) {
          throw new BusinessException(ErrorCode.PARAM_ERROR, "接收角色不存在或已停用：" + value);
        }
      } else if ("EMAIL".equals(type)) {
        if (!EMAIL.matcher(value).matches()) {
          throw new BusinessException(ErrorCode.PARAM_ERROR, "邮箱格式不正确：" + value);
        }
      } else {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "接收人类型只能为 USER/ROLE/EMAIL");
      }
      normalizedRecipients.add(new Recipient(type, value));
    }
    List<String> channels = request.channels() == null ? List.of() : request.channels();
    if (channels.isEmpty()) {
      channels = List.of("SITE");
    }
    List<String> normalizedChannels = new ArrayList<>();
    for (String raw : channels) {
      String channel = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
      if (!CHANNELS.contains(channel)) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "通道只支持 SITE/EMAIL：" + raw);
      }
      if (!normalizedChannels.contains(channel)) {
        normalizedChannels.add(channel);
      }
    }
    String paramsJson = null;
    if ("DATASET".equals(targetType) && request.params() != null && !request.params().isEmpty()) {
      paramsJson = jsonMapper.writeValueAsString(request.params());
    }
    entity.setSubscriptionName(name);
    entity.setTargetType(targetType);
    entity.setTargetId(request.targetId());
    entity.setCronExpression(cronText);
    entity.setRecipientsJson(jsonMapper.writeValueAsString(normalizedRecipients));
    entity.setChannels(String.join(",", normalizedChannels));
    entity.setParamsJson(paramsJson);
  }

  private void requireTarget(String targetType, long targetId) {
    if ("DASHBOARD".equals(targetType)) {
      ReportDashboardEntity dashboard =
          dashboardMapper.selectOne(
              new QueryWrapper<ReportDashboardEntity>()
                  .eq("tenant_id", tenantId())
                  .eq("id", targetId));
      if (dashboard == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅目标看板不存在：" + targetId);
      }
    } else {
      ReportDatasetEntity dataset =
          datasetMapper.selectOne(
              new QueryWrapper<ReportDatasetEntity>()
                  .eq("tenant_id", tenantId())
                  .eq("id", targetId));
      if (dataset == null) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "订阅目标数据集不存在：" + targetId);
      }
    }
  }

  private JobSaveRequest jobRequest(ReportSubscriptionEntity entity) {
    String jobName = truncate("报表订阅：" + entity.getSubscriptionName(), 128);
    return new JobSaveRequest(
        jobName,
        "REPORT_SUBSCRIPTION",
        "report.subscription",
        entity.getCronExpression(),
        "DEFAULT",
        0,
        Integer.valueOf(1).equals(entity.getEnabled()) ? 1 : 0,
        0,
        0,
        truncate("report_subscription:" + entity.getId(), 500));
  }

  // ------------------------------------------------------------------ views / helpers

  private SubscriptionView view(ReportSubscriptionEntity e) {
    String targetName = resolveTargetName(e.getTargetType(), e.getTargetId());
    LocalDateTime nextRunAt = null;
    if (e.getJobId() != null) {
      try {
        JobView job = jobService.get(e.getJobId());
        nextRunAt = job.nextRunAt();
      } catch (BusinessException ex) {
        nextRunAt = null;
      }
    }
    return new SubscriptionView(
        e.getId(),
        e.getSubscriptionName(),
        e.getTargetType(),
        e.getTargetId(),
        targetName,
        e.getCronExpression(),
        parseRecipients(e.getRecipientsJson()),
        ReportAccessResolver.splitCsv(e.getChannels()).stream().map(c -> c.toUpperCase()).toList(),
        readMap(e.getParamsJson()),
        Integer.valueOf(1).equals(e.getEnabled()),
        e.getJobId(),
        nextRunAt,
        e.getLastRunAt(),
        e.getLastStatus(),
        e.getLastMessage(),
        e.getCreatedAt(),
        e.getUpdatedAt());
  }

  private String resolveTargetName(String targetType, Long targetId) {
    if (targetId == null) {
      return null;
    }
    if ("DASHBOARD".equals(targetType)) {
      ReportDashboardEntity dashboard = dashboardMapper.selectById(targetId);
      return dashboard == null ? null : dashboard.getDashboardName();
    }
    ReportDatasetEntity dataset = datasetMapper.selectById(targetId);
    return dataset == null ? null : dataset.getDatasetName();
  }

  private SnapshotView snapshotView(ReportSnapshotEntity e) {
    return new SnapshotView(
        e.getId(),
        e.getSubscriptionId(),
        e.getTriggerType(),
        e.getStatus(),
        e.getTitle(),
        e.getSummary(),
        e.getRecipientCount() == null ? 0 : e.getRecipientCount(),
        e.getNotifiedCount() == null ? 0 : e.getNotifiedCount(),
        e.getErrorMessage(),
        e.getCreatedAt());
  }

  private List<Recipient> parseRecipients(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      Recipient[] arr = jsonMapper.readValue(json, Recipient[].class);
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

  private Long parseLong(String value) {
    try {
      return Long.parseLong(value);
    } catch (RuntimeException ex) {
      return null;
    }
  }

  private ReportSubscriptionEntity requireSubscription(long id) {
    ReportSubscriptionEntity entity =
        subscriptionMapper.selectOne(
            new QueryWrapper<ReportSubscriptionEntity>().eq("tenant_id", tenantId()).eq("id", id));
    if (entity == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "报表订阅不存在或无权访问");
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

  private static String truncate(String value, int max) {
    if (value == null) {
      return null;
    }
    return value.length() <= max ? value : value.substring(0, max);
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }
}
