package com.enterprise.platform.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceDetailView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.NodeExecView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskCountsView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskRecordView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.TaskView;
import com.enterprise.platform.workflow.entity.WfDefEntity;
import com.enterprise.platform.workflow.entity.WfInstanceEntity;
import com.enterprise.platform.workflow.entity.WfNodeExecEntity;
import com.enterprise.platform.workflow.entity.WfTaskEntity;
import com.enterprise.platform.workflow.entity.WfTaskRecordEntity;
import com.enterprise.platform.workflow.mapper.WfDefMapper;
import com.enterprise.platform.workflow.mapper.WfInstanceMapper;
import com.enterprise.platform.workflow.mapper.WfNodeExecMapper;
import com.enterprise.platform.workflow.mapper.WfTaskMapper;
import com.enterprise.platform.workflow.mapper.WfTaskRecordMapper;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Read-side queries for instances, details, tasks (todo/done/counts) and records. */
@Service
public class WorkflowQueryService {

  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private final WfDefMapper defMapper;
  private final WfInstanceMapper instanceMapper;
  private final WfNodeExecMapper nodeExecMapper;
  private final WfTaskMapper taskMapper;
  private final WfTaskRecordMapper recordMapper;
  private final UserDirectoryService userDirectory;
  private final JsonMapper jsonMapper;
  private final ObjectProvider<FormBindingGateway> formGatewayProvider;

  public WorkflowQueryService(
      WfDefMapper defMapper,
      WfInstanceMapper instanceMapper,
      WfNodeExecMapper nodeExecMapper,
      WfTaskMapper taskMapper,
      WfTaskRecordMapper recordMapper,
      UserDirectoryService userDirectory,
      JsonMapper jsonMapper,
      ObjectProvider<FormBindingGateway> formGatewayProvider) {
    this.defMapper = defMapper;
    this.instanceMapper = instanceMapper;
    this.nodeExecMapper = nodeExecMapper;
    this.taskMapper = taskMapper;
    this.recordMapper = recordMapper;
    this.userDirectory = userDirectory;
    this.jsonMapper = jsonMapper;
    this.formGatewayProvider = formGatewayProvider;
  }

  // ------------------------------------------------------------------ instance list/detail

  public PageResult<InstanceView> listInstances(
      long page,
      long size,
      String status,
      Long startedBy,
      String defKey,
      String keyword,
      String startTime,
      String endTime) {
    QueryWrapper<WfInstanceEntity> wrapper =
        new QueryWrapper<WfInstanceEntity>().eq("tenant_id", tenantId());
    String st = trimToNull(status);
    if (st != null) wrapper.eq("status", st.toUpperCase());
    if (startedBy != null) wrapper.eq("started_by", startedBy);
    String key = trimToNull(defKey);
    if (key != null) wrapper.eq("def_key", key);
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("title", kw).or().like("business_key", kw));
    }
    LocalDateTime start = parseTime(startTime, "startTime");
    LocalDateTime end = parseTime(endTime, "endTime");
    if (start != null) wrapper.ge("started_at", start);
    if (end != null) wrapper.le("started_at", end);
    wrapper.orderByDesc("started_at").orderByDesc("id");
    Page<WfInstanceEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<WfInstanceEntity> result = instanceMapper.selectPage(query, wrapper);
    List<InstanceView> views = result.getRecords().stream().map(this::toInstanceView).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public InstanceDetailView detail(long instanceId) {
    WfInstanceEntity instance = instanceMapper.selectById(instanceId);
    if (instance == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "流程实例不存在或无权访问");
    }
    WfDefEntity def = defMapper.selectById(instance.getDefId());
    Object definition = null;
    if (def != null) {
      try {
        definition = jsonMapper.readValue(def.getDefinitionJson(), Object.class);
      } catch (Exception ex) {
        definition = def.getDefinitionJson();
      }
    }
    List<NodeExecView> nodes =
        nodeExecMapper
            .selectList(
                new QueryWrapper<WfNodeExecEntity>()
                    .eq("tenant_id", instance.getTenantId())
                    .eq("instance_id", instanceId)
                    .orderByAsc("id"))
            .stream()
            .map(this::toNodeExecView)
            .toList();
    List<TaskView> tasks =
        taskMapper
            .selectList(
                new QueryWrapper<WfTaskEntity>()
                    .eq("tenant_id", instance.getTenantId())
                    .eq("instance_id", instanceId)
                    .orderByAsc("id"))
            .stream()
            .map(t -> toTaskView(t, instance))
            .toList();
    List<TaskRecordView> records =
        recordMapper
            .selectList(
                new QueryWrapper<WfTaskRecordEntity>()
                    .eq("tenant_id", instance.getTenantId())
                    .eq("instance_id", instanceId)
                    .orderByAsc("created_at")
                    .orderByAsc("id"))
            .stream()
            .map(this::toRecordView)
            .toList();
    Object formSchema = null;
    Object formLayout = null;
    if (instance.getFormKey() != null && instance.getFormVersion() != null) {
      FormBindingGateway gateway = formGatewayProvider.getIfAvailable();
      if (gateway != null) {
        FormBindingGateway.FormSnapshot snapshot =
            gateway.snapshot(instance.getFormKey(), instance.getFormVersion());
        if (snapshot != null) {
          formSchema = snapshot.schema();
          formLayout = snapshot.layout();
        }
      }
    }
    return new InstanceDetailView(
        toInstanceView(instance), definition, nodes, tasks, records, formSchema, formLayout);
  }

  // ------------------------------------------------------------------ tasks

  public PageResult<TaskView> todo(long page, long size, String keyword) {
    long userId = userId();
    Page<WfTaskEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<WfTaskEntity> result =
        taskMapper.selectTodoPage(query, tenantId(), userId, trimToNull(keyword));
    return PageResult.of(
        enrich(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  public PageResult<TaskView> done(long page, long size, String keyword) {
    long userId = userId();
    Page<WfTaskEntity> query = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
    Page<WfTaskEntity> result =
        taskMapper.selectDonePage(query, tenantId(), userId, trimToNull(keyword));
    return PageResult.of(
        enrich(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
  }

  public TaskCountsView counts() {
    long userId = userId();
    return new TaskCountsView(
        taskMapper.countTodo(tenantId(), userId), taskMapper.countDone(tenantId(), userId));
  }

  private List<TaskView> enrich(List<WfTaskEntity> tasks) {
    if (tasks.isEmpty()) return List.of();
    Map<Long, WfInstanceEntity> instances = new HashMap<>();
    List<Long> ids = tasks.stream().map(WfTaskEntity::getInstanceId).distinct().toList();
    for (WfInstanceEntity instance : instanceMapper.selectBatchIds(ids)) {
      instances.put(instance.getId(), instance);
    }
    return tasks.stream().map(t -> toTaskView(t, instances.get(t.getInstanceId()))).toList();
  }

  // ------------------------------------------------------------------ mapping

  private InstanceView toInstanceView(WfInstanceEntity e) {
    return new InstanceView(
        e.getId(),
        e.getDefId(),
        e.getDefKey(),
        e.getDefVersion(),
        e.getBusinessKey(),
        e.getBusinessType(),
        e.getTitle(),
        e.getStatus(),
        e.getCurrentNodeKey(),
        e.getCurrentNodeName(),
        parseObject(e.getFormData()),
        parseObject(e.getVariablesJson()),
        e.getFormKey(),
        e.getFormVersion(),
        e.getFormInstanceId(),
        e.getStartedBy(),
        e.getStartedBy() == null ? null : userDirectory.displayName(e.getStartedBy()),
        e.getStartedAt(),
        e.getEndedAt(),
        e.getCreatedAt());
  }

  private NodeExecView toNodeExecView(WfNodeExecEntity e) {
    return new NodeExecView(
        e.getId(),
        e.getNodeKey(),
        e.getNodeName(),
        e.getNodeType(),
        e.getVisitNo(),
        e.getStatus(),
        e.getApproveMode(),
        e.getRequiredCount(),
        e.getApproveCount(),
        e.getEnteredAt(),
        e.getFinishedAt(),
        e.getDueAt(),
        e.getTimeoutAction(),
        e.getRemindedAt(),
        e.getTimeoutAt(),
        e.getBranchTarget());
  }

  private TaskView toTaskView(WfTaskEntity t, WfInstanceEntity instance) {
    return new TaskView(
        t.getId(),
        t.getInstanceId(),
        t.getNodeExecId(),
        t.getNodeKey(),
        t.getNodeName(),
        t.getTaskName(),
        t.getAssigneeId(),
        t.getAssigneeId() == null || t.getAssigneeId() == 0
            ? null
            : userDirectory.displayName(t.getAssigneeId()),
        t.getAssigneeType(),
        t.getApproveMode(),
        t.getApproveCount(),
        t.getRequiredCount(),
        t.getStatus(),
        t.getDueAt(),
        t.getFinishedAt(),
        t.getCreatedAt(),
        instance == null ? null : instance.getTitle(),
        instance == null ? null : instance.getStatus(),
        instance == null ? null : instance.getBusinessKey(),
        instance == null ? null : instance.getDefKey());
  }

  private TaskRecordView toRecordView(WfTaskRecordEntity e) {
    return new TaskRecordView(
        e.getId(),
        e.getInstanceId(),
        e.getTaskId(),
        e.getNodeKey(),
        e.getNodeName(),
        e.getAction(),
        e.getOperatorId(),
        e.getOperatorName(),
        e.getComment(),
        e.getTargetUserId(),
        e.getCreatedAt());
  }

  private Object parseObject(String json) {
    if (json == null || json.isBlank()) return Map.of();
    try {
      return jsonMapper.readValue(json, Object.class);
    } catch (Exception ex) {
      return json;
    }
  }

  private LocalDateTime parseTime(String raw, String field) {
    String value = trimToNull(raw);
    if (value == null) return null;
    try {
      return LocalDateTime.parse(value.replace('T', ' '), TIME_FORMAT);
    } catch (DateTimeParseException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, field + " 时间格式必须为 yyyy-MM-dd HH:mm:ss");
    }
  }

  private String trimToNull(String value) {
    if (value == null) return null;
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) throw new UnauthenticatedException();
    return tenantId;
  }

  private long userId() {
    CurrentUser user = TenantContext.get();
    if (user == null) throw new UnauthenticatedException();
    return user.userId();
  }
}
