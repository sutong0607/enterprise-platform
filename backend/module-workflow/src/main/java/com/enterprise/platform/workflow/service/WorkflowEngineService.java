package com.enterprise.platform.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.ForbiddenException;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.message.dto.MessageDtos.SendNotificationRequest;
import com.enterprise.platform.message.service.NotificationService;
import com.enterprise.platform.workflow.definition.WorkflowDefinitionSupport;
import com.enterprise.platform.workflow.definition.WorkflowModel;
import com.enterprise.platform.workflow.definition.WorkflowModel.WorkflowEdge;
import com.enterprise.platform.workflow.definition.WorkflowModel.WorkflowNode;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceDetailView;
import com.enterprise.platform.workflow.dto.WorkflowDtos.InstanceStartRequest;
import com.enterprise.platform.workflow.entity.WfDefEntity;
import com.enterprise.platform.workflow.entity.WfInstanceEntity;
import com.enterprise.platform.workflow.entity.WfNodeExecEntity;
import com.enterprise.platform.workflow.entity.WfTaskEntity;
import com.enterprise.platform.workflow.entity.WfTaskRecordEntity;
import com.enterprise.platform.workflow.event.WorkflowEvent;
import com.enterprise.platform.workflow.event.WorkflowEventPublisher;
import com.enterprise.platform.workflow.expression.ConditionExpression;
import com.enterprise.platform.workflow.mapper.WfDefMapper;
import com.enterprise.platform.workflow.mapper.WfInstanceMapper;
import com.enterprise.platform.workflow.mapper.WfNodeExecMapper;
import com.enterprise.platform.workflow.mapper.WfTaskMapper;
import com.enterprise.platform.workflow.mapper.WfTaskRecordMapper;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Core workflow execution engine.
 *
 * <p>Concurrency: every mutating action first locks the wf_instance row with SELECT ... FOR UPDATE
 * and then re-reads the task/node state. State transitions additionally use conditional UPDATE
 * statements (WHERE status = 'PENDING' / 'RUNNING') and version increments, so two concurrent
 * approvals (or approval vs timeout/withdraw) can never advance the same node twice.
 */
@Service
public class WorkflowEngineService {

  private static final Logger log = LoggerFactory.getLogger(WorkflowEngineService.class);

  private static final String RUNNING = "RUNNING";
  private static final String APPROVED = "APPROVED";
  private static final String REJECTED = "REJECTED";
  private static final String CANCELED = "CANCELED";
  private static final String PENDING = "PENDING";
  private static final String TRANSFERRED = "TRANSFERRED";
  private static final String ADD_SIGN = "ADD_SIGN";
  private static final String TRANSFER = "TRANSFER";

  private final WfDefMapper defMapper;
  private final WfInstanceMapper instanceMapper;
  private final WfNodeExecMapper nodeExecMapper;
  private final WfTaskMapper taskMapper;
  private final WfTaskRecordMapper recordMapper;
  private final WorkflowDefinitionService definitionService;
  private final ApproverResolver approverResolver;
  private final UserDirectoryService userDirectory;
  private final WorkflowEventPublisher eventPublisher;
  private final WorkflowQueryService queryService;
  private final NotificationService notificationService;
  private final JsonMapper jsonMapper;
  private final ObjectProvider<FormBindingGateway> formGatewayProvider;

  public WorkflowEngineService(
      WfDefMapper defMapper,
      WfInstanceMapper instanceMapper,
      WfNodeExecMapper nodeExecMapper,
      WfTaskMapper taskMapper,
      WfTaskRecordMapper recordMapper,
      WorkflowDefinitionService definitionService,
      ApproverResolver approverResolver,
      UserDirectoryService userDirectory,
      WorkflowEventPublisher eventPublisher,
      WorkflowQueryService queryService,
      NotificationService notificationService,
      JsonMapper jsonMapper,
      ObjectProvider<FormBindingGateway> formGatewayProvider) {
    this.defMapper = defMapper;
    this.instanceMapper = instanceMapper;
    this.nodeExecMapper = nodeExecMapper;
    this.taskMapper = taskMapper;
    this.recordMapper = recordMapper;
    this.definitionService = definitionService;
    this.approverResolver = approverResolver;
    this.userDirectory = userDirectory;
    this.eventPublisher = eventPublisher;
    this.queryService = queryService;
    this.notificationService = notificationService;
    this.jsonMapper = jsonMapper;
    this.formGatewayProvider = formGatewayProvider;
  }

  // ------------------------------------------------------------------ start

  @Transactional
  public InstanceDetailView start(InstanceStartRequest request) {
    long tenant = tenantId();
    long user = userId();
    String defKey = request.defKey().trim();
    String businessKey = request.businessKey().trim();
    String formKey = trimToNull(request.formKey());
    if (formKey == null && request.formVersion() != null) {
      throw invalid("指定 formVersion 时必须同时提供 formKey");
    }
    WfDefEntity def = definitionService.requireActive(defKey);
    if (instanceMapper.countByBusinessKey(tenant, defKey, businessKey) > 0) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "该业务流程键已发起过（defKey + businessKey 幂等拒绝）：" + businessKey);
    }
    WorkflowModel model = definitionService.parseModel(def);
    String title = trimToNull(request.title());
    if (title == null) title = def.getDefName();
    LocalDateTime now = LocalDateTime.now();
    FormBindingGateway formGateway = null;
    FormBindingGateway.FormBinding binding = null;
    if (formKey != null) {
      formGateway = requireFormGateway();
      binding =
          formGateway.createForStart(
              formKey,
              request.formVersion(),
              businessKey,
              request.formData() == null ? Map.of() : request.formData());
    }
    WfInstanceEntity instance = new WfInstanceEntity();
    instance.setTenantId(tenant);
    instance.setDefId(def.getId());
    instance.setDefKey(defKey);
    instance.setDefVersion(def.getDefVersion());
    instance.setBusinessKey(businessKey);
    instance.setBusinessType(trimToNull(request.businessType()));
    instance.setTitle(title);
    instance.setStatus(RUNNING);
    instance.setFormData(
        toJson(
            binding != null
                ? binding.data()
                : (request.formData() == null ? Map.of() : request.formData())));
    instance.setVariablesJson(toJson(request.variables() == null ? Map.of() : request.variables()));
    instance.setFormKey(binding == null ? null : binding.formKey());
    instance.setFormVersion(binding == null ? null : binding.formVersion());
    instance.setFormInstanceId(binding == null ? null : binding.formInstanceId());
    instance.setStartedBy(user);
    instance.setStartedAt(now);
    try {
      instanceMapper.insert(instance);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "该业务流程键已发起过（defKey + businessKey 幂等拒绝）：" + businessKey);
    }
    if (binding != null) {
      formGateway.linkInstance(binding.formInstanceId(), instance.getId());
    }
    publish("INSTANCE_STARTED", instance, null, null, "START", RUNNING, user, title);

    String startKey =
        model.nodes().stream()
            .filter(
                n -> WorkflowDefinitionSupport.START.equals(WorkflowDefinitionSupport.typeOf(n)))
            .map(n -> n.key().trim())
            .findFirst()
            .orElseThrow(() -> invalid("流程定义缺少 START 节点"));
    advance(instance, model, startKey);
    return queryService.detail(instance.getId());
  }

  // ------------------------------------------------------------------ pending-task form edit

  /**
   * Edit the bound form data from a PENDING task. Only the current assignee may call this; the form
   * schema of the instance's recorded version must opt in via {@code settings.taskEditable=true}.
   * The form module re-validates the data and rewrites the indexed field rows in the same
   * transaction, then wf_instance.form_data is updated to the normalized data.
   */
  @Transactional
  public InstanceDetailView updateTaskFormData(long taskId, Map<String, Object> formData) {
    long user = userId();
    WfTaskEntity original = requireTask(taskId);
    WfInstanceEntity instance = lockInstance(original.getInstanceId());
    WfTaskEntity task = reloadTask(taskId);
    requireAssignee(task, user);
    requirePendingTask(task);
    requireRunningInstance(instance);
    if (instance.getFormInstanceId() == null) {
      throw invalid("该流程实例未绑定表单，无法修改表单数据");
    }
    FormBindingGateway gateway = requireFormGateway();
    Map<String, Object> normalized =
        gateway.updateDataForTask(
            instance.getFormInstanceId(), formData == null ? Map.of() : formData);
    String json = toJson(normalized);
    UpdateWrapper<WfInstanceEntity> update =
        new UpdateWrapper<WfInstanceEntity>()
            .eq("tenant_id", instance.getTenantId())
            .eq("id", instance.getId())
            .set("form_data", json)
            .set("updated_by", user)
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1");
    if (instanceMapper.update(null, update) != 1) {
      throw conflict("流程实例状态已变化（并发冲突），请刷新后重试");
    }
    instance.setFormData(json);
    addNodeRecord(
        instance,
        task.getId(),
        task.getNodeKey(),
        task.getNodeName(),
        "FORM_UPDATE",
        user,
        "审批中修改表单",
        0L);
    publish(
        "TASK_FORM_UPDATED",
        instance,
        task.getId(),
        task.getNodeKey(),
        "FORM_UPDATE",
        RUNNING,
        user,
        "审批中修改表单");
    return queryService.detail(instance.getId());
  }

  // ------------------------------------------------------------------ approve

  @Transactional
  public InstanceDetailView approve(long taskId, String comment) {
    long user = userId();
    WfTaskEntity original = requireTask(taskId);
    WfInstanceEntity instance = lockInstance(original.getInstanceId());
    WfTaskEntity task = reloadTask(taskId);
    requireAssignee(task, user);
    requirePendingTask(task);
    requireRunningInstance(instance);
    WorkflowModel model = modelFor(instance);
    WfNodeExecEntity exec = requireRunningNode(task.getNodeExecId());
    WorkflowNode node = requireNode(model, exec.getNodeKey());
    long tenant = instance.getTenantId();
    LocalDateTime now = LocalDateTime.now();

    // Conditional task transition: only a still-PENDING task can be approved exactly once.
    if (!transitionTask(task.getId(), PENDING, APPROVED, now, user)) {
      throw conflict("任务已被处理（并发冲突），请刷新后重试");
    }
    if (!incrementApproveCount(exec, user, now)) {
      throw conflict("节点状态已变化（并发冲突），请刷新后重试");
    }
    exec.setApproveCount(nz(exec.getApproveCount()) + 1);
    addRecord(instance, task, "APPROVE", user, comment, 0L);
    syncTaskCounts(exec);
    publish(
        "TASK_APPROVED",
        instance,
        task.getId(),
        exec.getNodeKey(),
        "APPROVE",
        RUNNING,
        user,
        comment);

    maybeCompleteNode(instance, model, exec, node, user, now);
    return queryService.detail(instance.getId());
  }

  // ------------------------------------------------------------------ reject

  @Transactional
  public InstanceDetailView reject(long taskId, String comment) {
    long user = userId();
    WfTaskEntity original = requireTask(taskId);
    WfInstanceEntity instance = lockInstance(original.getInstanceId());
    WfTaskEntity task = reloadTask(taskId);
    requireAssignee(task, user);
    requirePendingTask(task);
    requireRunningInstance(instance);
    WorkflowModel model = modelFor(instance);
    WfNodeExecEntity exec = requireRunningNode(task.getNodeExecId());
    WorkflowNode node = requireNode(model, exec.getNodeKey());
    LocalDateTime now = LocalDateTime.now();

    if (!transitionTask(task.getId(), PENDING, REJECTED, now, user)) {
      throw conflict("任务已被处理（并发冲突），请刷新后重试");
    }
    addRecord(instance, task, "REJECT", user, comment, 0L);
    publish(
        "TASK_REJECTED",
        instance,
        task.getId(),
        exec.getNodeKey(),
        "REJECT",
        RUNNING,
        user,
        comment);

    UpdateWrapper<WfNodeExecEntity> rejectNode =
        new UpdateWrapper<WfNodeExecEntity>()
            .eq("tenant_id", instance.getTenantId())
            .eq("id", exec.getId())
            .eq("status", RUNNING)
            .set("status", REJECTED)
            .set("finished_at", now)
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1");
    if (nodeExecMapper.update(null, rejectNode) != 1) {
      throw conflict("节点状态已变化（并发冲突），请刷新后重试");
    }
    exec.setStatus(REJECTED);
    exec.setFinishedAt(now);
    cancelPendingTasks(instance, exec, now, user);
    publish("NODE_REJECTED", instance, null, exec.getNodeKey(), "REJECT", REJECTED, user, comment);

    String policy = WorkflowDefinitionSupport.rejectPolicyOf(model, node);
    if (WorkflowDefinitionSupport.TO_PREVIOUS.equals(policy)) {
      WfNodeExecEntity previous = findPreviousApprovalExec(instance.getId(), exec.getId());
      if (previous != null) {
        WorkflowNode prevNode = requireNode(model, previous.getNodeKey());
        enterApproval(instance, model, prevNode);
        return queryService.detail(instance.getId());
      }
      // No previous approval node: falling back to reject-the-instance.
    }
    updateInstance(instance, REJECTED, now, null, null, user);
    publish(
        "INSTANCE_REJECTED",
        instance,
        task.getId(),
        exec.getNodeKey(),
        "REJECT",
        REJECTED,
        user,
        comment);
    return queryService.detail(instance.getId());
  }

  // ------------------------------------------------------------------ transfer

  @Transactional
  public InstanceDetailView transfer(long taskId, long targetUserId, String comment) {
    long user = userId();
    WfTaskEntity original = requireTask(taskId);
    WfInstanceEntity instance = lockInstance(original.getInstanceId());
    WfTaskEntity task = reloadTask(taskId);
    requireAssignee(task, user);
    requirePendingTask(task);
    requireRunningInstance(instance);
    WfNodeExecEntity exec = requireRunningNode(task.getNodeExecId());
    if (targetUserId == task.getAssigneeId()) {
      throw invalid("不能转交给自己");
    }
    if (!userDirectory.existsActiveUser(targetUserId)) {
      throw invalid("目标用户不存在或已停用：" + targetUserId);
    }
    if (hasPendingTaskFor(exec.getId(), targetUserId)) {
      throw invalid("目标用户已有当前节点待办：" + targetUserId);
    }
    LocalDateTime now = LocalDateTime.now();
    if (!transitionTask(task.getId(), PENDING, TRANSFERRED, now, user)) {
      throw conflict("任务已被处理（并发冲突），请刷新后重试");
    }
    addRecord(instance, task, "TRANSFER", user, comment, targetUserId);
    WfTaskEntity replacement =
        newTask(
            instance,
            exec,
            task.getNodeKey(),
            task.getNodeName(),
            task.getTaskName(),
            targetUserId,
            TRANSFER,
            task.getCandidateJson(),
            task.getApproveMode(),
            task.getDueAt(),
            exec);
    publish(
        "TASK_TRANSFERRED",
        instance,
        task.getId(),
        exec.getNodeKey(),
        "TRANSFER",
        RUNNING,
        user,
        comment);
    publish(
        "TASK_CREATED",
        instance,
        replacement.getId(),
        exec.getNodeKey(),
        "TRANSFER",
        RUNNING,
        targetUserId,
        null);
    return queryService.detail(instance.getId());
  }

  // ------------------------------------------------------------------ add-sign (后加签)

  /**
   * 后加签: the acting assignee's task is treated as approved and a new mandatory ADD_SIGN task is
   * appended to the same node. ALL nodes require every task; ANY nodes only complete once a normal
   * approval exists AND all ADD_SIGN tasks are approved.
   */
  @Transactional
  public InstanceDetailView addSign(long taskId, long targetUserId, String comment) {
    long user = userId();
    WfTaskEntity original = requireTask(taskId);
    WfInstanceEntity instance = lockInstance(original.getInstanceId());
    WfTaskEntity task = reloadTask(taskId);
    requireAssignee(task, user);
    requirePendingTask(task);
    requireRunningInstance(instance);
    WfNodeExecEntity exec = requireRunningNode(task.getNodeExecId());
    if (targetUserId == task.getAssigneeId()) {
      throw invalid("不能给自己加签");
    }
    if (!userDirectory.existsActiveUser(targetUserId)) {
      throw invalid("目标用户不存在或已停用：" + targetUserId);
    }
    if (hasPendingTaskFor(exec.getId(), targetUserId)) {
      throw invalid("目标用户已有当前节点待办：" + targetUserId);
    }
    LocalDateTime now = LocalDateTime.now();
    if (!transitionTask(task.getId(), PENDING, APPROVED, now, user)) {
      throw conflict("任务已被处理（并发冲突），请刷新后重试");
    }
    addRecord(instance, task, "ADD_SIGN", user, comment, targetUserId);
    publish(
        "TASK_ADD_SIGNED",
        instance,
        task.getId(),
        exec.getNodeKey(),
        "ADD_SIGN",
        RUNNING,
        user,
        comment);

    UpdateWrapper<WfNodeExecEntity> addSignUpdate =
        new UpdateWrapper<WfNodeExecEntity>()
            .eq("tenant_id", instance.getTenantId())
            .eq("id", exec.getId())
            .eq("status", RUNNING)
            .setSql("approve_count = approve_count + 1")
            .setSql("required_count = required_count + 1")
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1");
    if (nodeExecMapper.update(null, addSignUpdate) != 1) {
      throw conflict("节点状态已变化（并发冲突），请刷新后重试");
    }
    WfNodeExecEntity fresh = nodeExecMapper.selectById(exec.getId());
    WfTaskEntity added =
        newTask(
            instance,
            fresh,
            task.getNodeKey(),
            task.getNodeName(),
            task.getTaskName(),
            targetUserId,
            ADD_SIGN,
            task.getCandidateJson(),
            task.getApproveMode(),
            task.getDueAt(),
            fresh);
    syncTaskCounts(fresh);
    publish(
        "TASK_CREATED",
        instance,
        added.getId(),
        fresh.getNodeKey(),
        "ADD_SIGN",
        RUNNING,
        targetUserId,
        null);
    return queryService.detail(instance.getId());
  }

  // ------------------------------------------------------------------ withdraw

  @Transactional
  public InstanceDetailView withdrawInstance(long instanceId, String comment) {
    long user = userId();
    WfInstanceEntity instance = lockInstance(instanceId);
    if (instance.getStartedBy() == null || instance.getStartedBy() != user) {
      throw new ForbiddenException("只有发起人本人可以撤回流程");
    }
    return doWithdraw(instance, null, comment);
  }

  @Transactional
  public InstanceDetailView withdrawTask(long taskId, String comment) {
    long user = userId();
    WfTaskEntity task = requireTask(taskId);
    WfInstanceEntity instance = lockInstance(task.getInstanceId());
    if (instance.getStartedBy() == null || instance.getStartedBy() != user) {
      throw new ForbiddenException("只有发起人本人可以撤回流程");
    }
    WfTaskEntity fresh = reloadTask(taskId);
    return doWithdraw(instance, fresh, comment);
  }

  private InstanceDetailView doWithdraw(
      WfInstanceEntity instance, WfTaskEntity task, String comment) {
    long user = userId();
    if (!RUNNING.equals(instance.getStatus())) {
      throw conflict("流程实例已结束，无法撤回");
    }
    LocalDateTime now = LocalDateTime.now();
    long tenant = instance.getTenantId();
    // Cancel every RUNNING node execution and PENDING task of this instance.
    nodeExecMapper.update(
        null,
        new UpdateWrapper<WfNodeExecEntity>()
            .eq("tenant_id", tenant)
            .eq("instance_id", instance.getId())
            .eq("status", RUNNING)
            .set("status", CANCELED)
            .set("finished_at", now)
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1"));
    taskMapper.update(
        null,
        new UpdateWrapper<WfTaskEntity>()
            .eq("tenant_id", tenant)
            .eq("instance_id", instance.getId())
            .eq("status", PENDING)
            .set("status", CANCELED)
            .set("finished_at", now)
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1"));
    updateInstance(instance, CANCELED, now, null, null, user);
    String nodeKey = task == null ? instance.getCurrentNodeKey() : task.getNodeKey();
    String nodeName = task == null ? instance.getCurrentNodeName() : task.getNodeName();
    addNodeRecord(
        instance,
        task == null ? 0L : task.getId(),
        nodeKey,
        nodeName,
        "WITHDRAW",
        user,
        comment,
        0L);
    publish(
        "INSTANCE_CANCELED",
        instance,
        task == null ? null : task.getId(),
        nodeKey,
        "WITHDRAW",
        CANCELED,
        user,
        comment);
    return queryService.detail(instance.getId());
  }

  // ------------------------------------------------------------------ timeout (invoked by
  // workflow.timeout.scan)

  @Transactional
  public void handleTimeout(long nodeExecId) {
    WfNodeExecEntity probe = nodeExecMapper.selectById(nodeExecId);
    if (probe == null) return;
    WfInstanceEntity instance = lockInstance(probe.getInstanceId());
    WfNodeExecEntity exec = nodeExecMapper.selectById(nodeExecId);
    if (exec == null || !RUNNING.equals(exec.getStatus())) return;
    if (!RUNNING.equals(instance.getStatus())) return;
    LocalDateTime now = LocalDateTime.now();
    if (exec.getDueAt() == null || exec.getDueAt().isAfter(now)) return;
    String action = exec.getTimeoutAction() == null ? "REMIND" : exec.getTimeoutAction();

    if ("REMIND".equals(action)) {
      if (exec.getRemindedAt() != null) return;
      List<WfTaskEntity> pending = pendingTasks(exec.getId());
      if (pending.isEmpty()) return;
      int sent = 0;
      for (WfTaskEntity task : pending) {
        try {
          notificationService.send(
              new SendNotificationRequest(
                  task.getAssigneeId(),
                  "TODO",
                  "审批超时提醒：" + instance.getTitle(),
                  "节点「" + exec.getNodeName() + "」已超过处理时限，请尽快审批。",
                  List.of("SITE"),
                  null,
                  null,
                  "/workflow/task"));
          sent++;
        } catch (RuntimeException ex) {
          log.warn(
              "Could not send timeout reminder to user {}: {}",
              task.getAssigneeId(),
              ex.getMessage());
        }
      }
      UpdateWrapper<WfNodeExecEntity> update =
          new UpdateWrapper<WfNodeExecEntity>()
              .eq("tenant_id", instance.getTenantId())
              .eq("id", exec.getId())
              .eq("status", RUNNING)
              .set("reminded_at", now)
              .set("updated_at", now)
              .set("updated_by", 0L)
              .setSql("version = version + 1");
      if (nodeExecMapper.update(null, update) != 1) return;
      addNodeRecord(
          instance,
          0L,
          exec.getNodeKey(),
          exec.getNodeName(),
          "TIMEOUT_REMIND",
          0L,
          "节点超时，已向 " + sent + " 位审批人发送提醒",
          0L);
      publish(
          "NODE_TIMEOUT_REMIND",
          instance,
          null,
          exec.getNodeKey(),
          "TIMEOUT_REMIND",
          RUNNING,
          0L,
          "sent=" + sent);
      return;
    }

    if ("AUTO_APPROVE".equals(action)) {
      if (exec.getTimeoutAt() != null) return;
      UpdateWrapper<WfNodeExecEntity> auto =
          new UpdateWrapper<WfNodeExecEntity>()
              .eq("tenant_id", instance.getTenantId())
              .eq("id", exec.getId())
              .eq("status", RUNNING)
              .set("status", APPROVED)
              .set("finished_at", now)
              .set("timeout_at", now)
              .setSql("approve_count = required_count")
              .set("updated_at", now)
              .set("updated_by", 0L)
              .setSql("version = version + 1");
      if (nodeExecMapper.update(null, auto) != 1) return;
      cancelPendingTasks(instance, exec, now, 0L);
      addNodeRecord(
          instance,
          0L,
          exec.getNodeKey(),
          exec.getNodeName(),
          "TIMEOUT_APPROVE",
          0L,
          "节点超时，系统自动通过",
          0L);
      publish(
          "NODE_TIMEOUT_AUTO_APPROVE",
          instance,
          null,
          exec.getNodeKey(),
          "TIMEOUT_APPROVE",
          APPROVED,
          0L,
          null);
      exec.setStatus(APPROVED);
      exec.setFinishedAt(now);
      exec.setTimeoutAt(now);
      WorkflowModel model = modelFor(instance);
      WorkflowNode node = requireNode(model, exec.getNodeKey());
      advanceAfterNode(instance, model, node, exec, 0L);
    }
  }

  // ------------------------------------------------------------------ node completion / advance

  private void maybeCompleteNode(
      WfInstanceEntity instance,
      WorkflowModel model,
      WfNodeExecEntity exec,
      WorkflowNode node,
      long user,
      LocalDateTime now) {
    WfNodeExecEntity fresh = nodeExecMapper.selectById(exec.getId());
    if (fresh == null || !RUNNING.equals(fresh.getStatus())) return;
    String mode =
        fresh.getApproveMode() == null ? WorkflowDefinitionSupport.ALL : fresh.getApproveMode();
    boolean completed;
    if (WorkflowDefinitionSupport.ALL.equals(mode)) {
      completed = nz(fresh.getApproveCount()) >= nz(fresh.getRequiredCount());
    } else {
      List<WfTaskEntity> tasks = nodeTasks(fresh.getId());
      boolean normalApproved =
          tasks.stream()
              .anyMatch(
                  t -> APPROVED.equals(t.getStatus()) && !ADD_SIGN.equals(t.getAssigneeType()));
      boolean pendingAddSign =
          tasks.stream()
              .anyMatch(t -> ADD_SIGN.equals(t.getAssigneeType()) && PENDING.equals(t.getStatus()));
      completed = normalApproved && !pendingAddSign;
    }
    if (!completed) return;
    UpdateWrapper<WfNodeExecEntity> finish =
        new UpdateWrapper<WfNodeExecEntity>()
            .eq("tenant_id", instance.getTenantId())
            .eq("id", fresh.getId())
            .eq("status", RUNNING)
            .set("status", APPROVED)
            .set("finished_at", now)
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1");
    if (nodeExecMapper.update(null, finish) != 1) {
      throw conflict("节点已完成（并发冲突），请刷新后重试");
    }
    fresh.setStatus(APPROVED);
    fresh.setFinishedAt(now);
    cancelPendingTasks(instance, fresh, now, user);
    publish("NODE_APPROVED", instance, null, fresh.getNodeKey(), "APPROVE", APPROVED, user, null);
    advanceAfterNode(instance, model, node, fresh, user);
  }

  private void advanceAfterNode(
      WfInstanceEntity instance,
      WorkflowModel model,
      WorkflowNode node,
      WfNodeExecEntity exec,
      long user) {
    Map<String, List<WorkflowEdge>> outgoing = WorkflowDefinitionSupport.outgoingMap(model);
    List<WorkflowEdge> out = outgoing.getOrDefault(node.key().trim(), List.of());
    if (WorkflowDefinitionSupport.END.equals(WorkflowDefinitionSupport.typeOf(node))) return;
    if (out.isEmpty()) throw invalid("节点没有出边：" + node.key());
    advance(instance, model, out.get(0).to().trim());
  }

  /**
   * Walk automatic nodes (START / CONDITION / END) until an APPROVAL node is entered or END ends.
   */
  private void advance(WfInstanceEntity instance, WorkflowModel model, String startNodeKey) {
    Map<String, WorkflowNode> nodes = WorkflowDefinitionSupport.nodeMap(model);
    Map<String, List<WorkflowEdge>> outgoing = WorkflowDefinitionSupport.outgoingMap(model);
    String nodeKey = startNodeKey == null ? null : startNodeKey.trim();
    int guard = 0;
    while (nodeKey != null && guard++ < 500) {
      WorkflowNode node = nodes.get(nodeKey);
      if (node == null) throw invalid("流程定义缺少节点：" + nodeKey);
      String type = WorkflowDefinitionSupport.typeOf(node);
      if (WorkflowDefinitionSupport.APPROVAL.equals(type)) {
        enterApproval(instance, model, node);
        return;
      }
      LocalDateTime now = LocalDateTime.now();
      WfNodeExecEntity exec = newNodeExec(instance, node);
      nodeExecMapper.insert(exec);
      publish(
          "NODE_ENTERED",
          instance,
          null,
          exec.getNodeKey(),
          "ENTER",
          RUNNING,
          userIdOrZero(),
          null);

      if (WorkflowDefinitionSupport.START.equals(type)) {
        markAutoNodeApproved(exec, null);
        List<WorkflowEdge> out = outgoing.getOrDefault(nodeKey, List.of());
        if (out.size() != 1) throw invalid("START 节点必须有且仅有一条出边：" + nodeKey);
        nodeKey = out.get(0).to().trim();
        continue;
      }
      if (WorkflowDefinitionSupport.CONDITION.equals(type)) {
        Map<String, Object> context = buildVariables(instance);
        WorkflowEdge chosen =
            chooseConditionEdge(node, outgoing.getOrDefault(nodeKey, List.of()), context);
        markAutoNodeApproved(exec, chosen.to().trim());
        publish(
            "NODE_APPROVED",
            instance,
            null,
            nodeKey,
            "CONDITION",
            APPROVED,
            userIdOrZero(),
            chosen.to());
        nodeKey = chosen.to().trim();
        continue;
      }
      if (WorkflowDefinitionSupport.END.equals(type)) {
        markAutoNodeApproved(exec, null);
        updateInstance(
            instance,
            APPROVED,
            now,
            nodeKey,
            WorkflowDefinitionSupport.nameOf(node),
            userIdOrZero());
        publish("NODE_APPROVED", instance, null, nodeKey, "END", APPROVED, userIdOrZero(), null);
        publish(
            "INSTANCE_APPROVED", instance, null, nodeKey, "END", APPROVED, userIdOrZero(), null);
        return;
      }
      throw invalid("不支持的节点类型：" + type);
    }
    throw new BusinessException(ErrorCode.BUSINESS_ERROR, "流程流转超过最大步数（疑似定义异常）");
  }

  private void enterApproval(WfInstanceEntity instance, WorkflowModel model, WorkflowNode node) {
    Map<String, Object> context = buildVariables(instance);
    List<Long> candidates =
        approverResolver.resolve(node.approver(), context, instance.getStartedBy());
    String mode = WorkflowDefinitionSupport.approvalModeOf(node);
    int required = WorkflowDefinitionSupport.ALL.equals(mode) ? candidates.size() : 1;
    LocalDateTime now = LocalDateTime.now();
    WfNodeExecEntity exec = newNodeExec(instance, node);
    exec.setApproveMode(mode);
    exec.setRequiredCount(required);
    exec.setApproveCount(0);
    if (node.timeoutSeconds() != null) {
      exec.setDueAt(now.plusSeconds(node.timeoutSeconds()));
      exec.setTimeoutAction(WorkflowDefinitionSupport.timeoutActionOf(node));
    }
    nodeExecMapper.insert(exec);
    updateInstance(
        instance,
        null,
        null,
        node.key().trim(),
        WorkflowDefinitionSupport.nameOf(node),
        userIdOrZero());
    publish(
        "NODE_ENTERED", instance, null, exec.getNodeKey(), "ENTER", RUNNING, userIdOrZero(), null);

    String ruleJson = toJson(node.approver());
    String assigneeType = WorkflowDefinitionSupport.approverTypeOf(node.approver());
    for (Long candidate : candidates) {
      WfTaskEntity task =
          newTask(
              instance,
              exec,
              node.key().trim(),
              WorkflowDefinitionSupport.nameOf(node),
              WorkflowDefinitionSupport.nameOf(node),
              candidate,
              assigneeType,
              ruleJson,
              mode,
              exec.getDueAt(),
              exec);
      publish(
          "TASK_CREATED",
          instance,
          task.getId(),
          exec.getNodeKey(),
          "TASK_CREATED",
          RUNNING,
          candidate,
          null);
    }
  }

  // ------------------------------------------------------------------ state helpers

  private WfNodeExecEntity newNodeExec(WfInstanceEntity instance, WorkflowNode node) {
    WfNodeExecEntity exec = new WfNodeExecEntity();
    String key = node.key().trim();
    exec.setTenantId(instance.getTenantId());
    exec.setInstanceId(instance.getId());
    exec.setNodeKey(key);
    exec.setNodeName(WorkflowDefinitionSupport.nameOf(node));
    exec.setNodeType(WorkflowDefinitionSupport.typeOf(node));
    exec.setVisitNo(nodeExecMapper.maxVisitNo(instance.getTenantId(), instance.getId(), key) + 1);
    exec.setStatus(RUNNING);
    exec.setApproveCount(0);
    exec.setRequiredCount(0);
    exec.setEnteredAt(LocalDateTime.now());
    return exec;
  }

  private WfTaskEntity newTask(
      WfInstanceEntity instance,
      WfNodeExecEntity exec,
      String nodeKey,
      String nodeName,
      String taskName,
      Long assigneeId,
      String assigneeType,
      String candidateJson,
      String approveMode,
      LocalDateTime dueAt,
      WfNodeExecEntity countSource) {
    WfTaskEntity task = new WfTaskEntity();
    task.setTenantId(instance.getTenantId());
    task.setInstanceId(instance.getId());
    task.setNodeExecId(exec.getId());
    task.setDefId(instance.getDefId());
    task.setNodeKey(nodeKey);
    task.setNodeName(nodeName);
    task.setTaskName(taskName);
    task.setAssigneeId(assigneeId);
    task.setAssigneeType(assigneeType);
    task.setCandidateJson(candidateJson);
    task.setApproveMode(approveMode);
    task.setApproveCount(Math.max(0, nz(countSource.getApproveCount())));
    task.setRequiredCount(nz(countSource.getRequiredCount()));
    task.setStatus(PENDING);
    task.setDueAt(dueAt);
    taskMapper.insert(task);
    return task;
  }

  private void markAutoNodeApproved(WfNodeExecEntity exec, String branchTarget) {
    LocalDateTime now = LocalDateTime.now();
    UpdateWrapper<WfNodeExecEntity> update =
        new UpdateWrapper<WfNodeExecEntity>()
            .eq("tenant_id", exec.getTenantId())
            .eq("id", exec.getId())
            .eq("status", RUNNING)
            .set("status", APPROVED)
            .set("finished_at", now)
            .set("updated_at", now)
            .set("updated_by", userIdOrZero())
            .setSql("version = version + 1");
    if (branchTarget != null) update.set("branch_target", branchTarget);
    if (nodeExecMapper.update(null, update) != 1) {
      throw conflict("自动节点状态已变化（并发冲突）");
    }
    exec.setStatus(APPROVED);
    exec.setFinishedAt(now);
    if (branchTarget != null) exec.setBranchTarget(branchTarget);
  }

  private WorkflowEdge chooseConditionEdge(
      WorkflowNode node, List<WorkflowEdge> edges, Map<String, Object> context) {
    WorkflowEdge fallback = null;
    for (WorkflowEdge edge : edges) {
      String condition = WorkflowDefinitionSupport.trimToNull(edge.condition());
      if (condition == null) {
        fallback = edge;
        continue;
      }
      boolean matched;
      try {
        matched = ConditionExpression.evaluate(condition, context);
      } catch (ConditionExpression.ExpressionException ex) {
        throw invalid("条件表达式求值失败（节点 " + node.key().trim() + "）：" + ex.getMessage());
      }
      if (matched) return edge;
    }
    if (fallback != null) return fallback;
    throw new BusinessException(
        ErrorCode.BUSINESS_ERROR, "条件网关没有匹配的分支（节点 " + node.key().trim() + "）");
  }

  private boolean transitionTask(
      long taskId, String from, String to, LocalDateTime now, long user) {
    UpdateWrapper<WfTaskEntity> update =
        new UpdateWrapper<WfTaskEntity>()
            .eq("tenant_id", tenantId())
            .eq("id", taskId)
            .eq("status", from)
            .set("status", to)
            .set("finished_at", now)
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1");
    return taskMapper.update(null, update) == 1;
  }

  private boolean incrementApproveCount(WfNodeExecEntity exec, long user, LocalDateTime now) {
    UpdateWrapper<WfNodeExecEntity> update =
        new UpdateWrapper<WfNodeExecEntity>()
            .eq("tenant_id", exec.getTenantId())
            .eq("id", exec.getId())
            .eq("status", RUNNING)
            .setSql("approve_count = approve_count + 1")
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1");
    return nodeExecMapper.update(null, update) == 1;
  }

  private void syncTaskCounts(WfNodeExecEntity exec) {
    taskMapper.update(
        null,
        new UpdateWrapper<WfTaskEntity>()
            .eq("tenant_id", exec.getTenantId())
            .eq("node_exec_id", exec.getId())
            .set("approve_count", exec.getApproveCount())
            .set("required_count", exec.getRequiredCount())
            .set("updated_at", LocalDateTime.now())
            .setSql("version = version + 1"));
  }

  private void cancelPendingTasks(
      WfInstanceEntity instance, WfNodeExecEntity exec, LocalDateTime now, long user) {
    taskMapper.update(
        null,
        new UpdateWrapper<WfTaskEntity>()
            .eq("tenant_id", instance.getTenantId())
            .eq("node_exec_id", exec.getId())
            .eq("status", PENDING)
            .set("status", CANCELED)
            .set("finished_at", now)
            .set("updated_at", now)
            .set("updated_by", user)
            .setSql("version = version + 1"));
  }

  private void updateInstance(
      WfInstanceEntity instance,
      String status,
      LocalDateTime endedAt,
      String currentNodeKey,
      String currentNodeName,
      long user) {
    UpdateWrapper<WfInstanceEntity> update =
        new UpdateWrapper<WfInstanceEntity>()
            .eq("tenant_id", instance.getTenantId())
            .eq("id", instance.getId())
            .set("updated_at", LocalDateTime.now())
            .set("updated_by", user)
            .setSql("version = version + 1");
    if (status != null) {
      update.set("status", status);
      instance.setStatus(status);
    }
    if (endedAt != null) {
      update.set("ended_at", endedAt);
      instance.setEndedAt(endedAt);
    }
    if (currentNodeKey != null) {
      update.set("current_node_key", currentNodeKey);
      instance.setCurrentNodeKey(currentNodeKey);
    }
    if (currentNodeName != null) {
      update.set("current_node_name", currentNodeName);
      instance.setCurrentNodeName(currentNodeName);
    }
    int changed = instanceMapper.update(null, update);
    if (changed != 1) {
      throw conflict("流程实例状态已变化（并发冲突），请刷新后重试");
    }
  }

  // ------------------------------------------------------------------ lookups / checks

  private WfInstanceEntity lockInstance(long instanceId) {
    WfInstanceEntity instance = instanceMapper.selectForUpdate(tenantId(), instanceId);
    if (instance == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "流程实例不存在或无权访问");
    }
    return instance;
  }

  private WfTaskEntity requireTask(long taskId) {
    WfTaskEntity task = taskMapper.selectById(taskId);
    if (task == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "任务不存在或无权访问");
    }
    return task;
  }

  private WfTaskEntity reloadTask(long taskId) {
    WfTaskEntity task = taskMapper.selectById(taskId);
    if (task == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "任务不存在或无权访问");
    }
    return task;
  }

  private void requireAssignee(WfTaskEntity task, long user) {
    if (!Objects.equals(task.getAssigneeId(), user)) {
      throw new ForbiddenException("不是该任务的审批人，无权操作");
    }
  }

  private void requirePendingTask(WfTaskEntity task) {
    if (!PENDING.equals(task.getStatus())) {
      throw conflict("任务已处理或不可操作（并发冲突），请刷新后重试");
    }
  }

  private void requireRunningInstance(WfInstanceEntity instance) {
    if (!RUNNING.equals(instance.getStatus())) {
      throw conflict("流程实例已结束，无法操作");
    }
  }

  private WfNodeExecEntity requireRunningNode(long nodeExecId) {
    WfNodeExecEntity exec = nodeExecMapper.selectById(nodeExecId);
    if (exec == null || !RUNNING.equals(exec.getStatus())) {
      throw conflict("节点已完成或已取消（并发冲突），请刷新后重试");
    }
    return exec;
  }

  private WorkflowModel modelFor(WfInstanceEntity instance) {
    return definitionService.parseModel(definitionService.requireDef(instance.getDefId()));
  }

  private WorkflowNode requireNode(WorkflowModel model, String nodeKey) {
    WorkflowNode node = WorkflowDefinitionSupport.nodeMap(model).get(nodeKey);
    if (node == null) throw invalid("流程定义缺少节点：" + nodeKey);
    return node;
  }

  private List<WfTaskEntity> nodeTasks(long nodeExecId) {
    return taskMapper.selectList(
        new QueryWrapper<WfTaskEntity>()
            .eq("tenant_id", tenantId())
            .eq("node_exec_id", nodeExecId));
  }

  private List<WfTaskEntity> pendingTasks(long nodeExecId) {
    return taskMapper.selectList(
        new QueryWrapper<WfTaskEntity>()
            .eq("tenant_id", tenantId())
            .eq("node_exec_id", nodeExecId)
            .eq("status", PENDING));
  }

  private boolean hasPendingTaskFor(long nodeExecId, long userId) {
    return taskMapper.selectCount(
            new QueryWrapper<WfTaskEntity>()
                .eq("tenant_id", tenantId())
                .eq("node_exec_id", nodeExecId)
                .eq("assignee_id", userId)
                .eq("status", PENDING))
        > 0;
  }

  private WfNodeExecEntity findPreviousApprovalExec(long instanceId, long currentExecId) {
    return nodeExecMapper.selectOne(
        new QueryWrapper<WfNodeExecEntity>()
            .eq("tenant_id", tenantId())
            .eq("instance_id", instanceId)
            .eq("node_type", WorkflowDefinitionSupport.APPROVAL)
            .lt("id", currentExecId)
            .orderByDesc("id")
            .last("LIMIT 1"));
  }

  // ------------------------------------------------------------------ variables / records / events

  @SuppressWarnings("unchecked")
  private Map<String, Object> parseMap(String json) {
    if (json == null || json.isBlank()) return new LinkedHashMap<>();
    try {
      Object value = jsonMapper.readValue(json, Object.class);
      if (value instanceof Map<?, ?> map) {
        return new LinkedHashMap<>((Map<String, Object>) map);
      }
    } catch (Exception ignored) {
      // fall through to empty map
    }
    return new LinkedHashMap<>();
  }

  private Map<String, Object> buildVariables(WfInstanceEntity instance) {
    Map<String, Object> form = parseMap(instance.getFormData());
    Map<String, Object> vars = parseMap(instance.getVariablesJson());
    Map<String, Object> context = new HashMap<>();
    context.putAll(form);
    context.putAll(vars);
    context.put("form", form);
    context.put("vars", vars);
    context.put("starterId", instance.getStartedBy());
    Long starterDept = userDirectory.findUserDeptId(instance.getStartedBy());
    context.put("starterDeptId", starterDept);
    context.put("defKey", instance.getDefKey());
    context.put("businessKey", instance.getBusinessKey());
    context.put("instanceId", instance.getId());
    return context;
  }

  private void addRecord(
      WfInstanceEntity instance,
      WfTaskEntity task,
      String action,
      long operatorId,
      String comment,
      long targetUserId) {
    addNodeRecord(
        instance,
        task == null ? 0L : task.getId(),
        task == null ? null : task.getNodeKey(),
        task == null ? null : task.getNodeName(),
        action,
        operatorId,
        comment,
        targetUserId);
  }

  private void addNodeRecord(
      WfInstanceEntity instance,
      long taskId,
      String nodeKey,
      String nodeName,
      String action,
      long operatorId,
      String comment,
      long targetUserId) {
    WfTaskRecordEntity record = new WfTaskRecordEntity();
    record.setTenantId(instance.getTenantId());
    record.setInstanceId(instance.getId());
    record.setTaskId(taskId);
    record.setNodeKey(nodeKey);
    record.setNodeName(nodeName);
    record.setAction(action);
    record.setOperatorId(operatorId);
    record.setOperatorName(operatorId == 0 ? "系统" : userDirectory.displayName(operatorId));
    record.setComment(truncate(comment, 1000));
    record.setTargetUserId(targetUserId);
    recordMapper.insert(record);
  }

  private void publish(
      String type,
      WfInstanceEntity instance,
      Long taskId,
      String nodeKey,
      String action,
      String status,
      Long actorId,
      String detail) {
    eventPublisher.publish(
        new WorkflowEvent(
            type,
            instance.getTenantId(),
            instance.getId(),
            instance.getDefKey(),
            instance.getBusinessKey(),
            taskId,
            nodeKey,
            action,
            status,
            actorId,
            detail,
            LocalDateTime.now()));
  }

  // ------------------------------------------------------------------ utilities

  private String toJson(Object value) {
    try {
      return jsonMapper.writeValueAsString(value == null ? Map.of() : value);
    } catch (Exception ex) {
      throw invalid("JSON 序列化失败：" + ex.getMessage());
    }
  }

  private int nz(Integer value) {
    return value == null ? 0 : value;
  }

  private String truncate(String value, int max) {
    if (value == null) return null;
    return value.length() <= max ? value : value.substring(0, max);
  }

  private String trimToNull(String value) {
    if (value == null) return null;
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private BusinessException invalid(String message) {
    return new BusinessException(ErrorCode.PARAM_ERROR, message);
  }

  private BusinessException conflict(String message) {
    return new BusinessException(ErrorCode.BUSINESS_ERROR, message);
  }

  private FormBindingGateway requireFormGateway() {
    FormBindingGateway gateway = formGatewayProvider.getIfAvailable();
    if (gateway == null) {
      throw invalid("表单模块未启用：无法使用 formKey 绑定表单");
    }
    return gateway;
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

  private long userIdOrZero() {
    CurrentUser user = TenantContext.get();
    return user == null ? 0L : user.userId();
  }
}
