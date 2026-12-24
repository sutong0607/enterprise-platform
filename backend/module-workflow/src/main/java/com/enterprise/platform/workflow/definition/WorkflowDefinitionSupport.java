package com.enterprise.platform.workflow.definition;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.workflow.definition.WorkflowModel.ApproverRule;
import com.enterprise.platform.workflow.definition.WorkflowModel.WorkflowEdge;
import com.enterprise.platform.workflow.definition.WorkflowModel.WorkflowNode;
import com.enterprise.platform.workflow.expression.ConditionExpression;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.json.JsonMapper;

/** Parse + validate workflow JSON. Cycle policy: the graph must be a DAG (no cycles allowed). */
public final class WorkflowDefinitionSupport {

  public static final String START = "START";
  public static final String APPROVAL = "APPROVAL";
  public static final String CONDITION = "CONDITION";
  public static final String END = "END";
  public static final String ALL = "ALL";
  public static final String ANY = "ANY";
  public static final String TO_STARTER = "TO_STARTER";
  public static final String TO_PREVIOUS = "TO_PREVIOUS";
  public static final String REMIND = "REMIND";
  public static final String AUTO_APPROVE = "AUTO_APPROVE";

  private static final Set<String> NODE_TYPES = Set.of(START, APPROVAL, CONDITION, END);
  private static final Set<String> APPROVER_TYPES =
      Set.of("USER", "ROLE", "DEPT_LEADER", "STARTER_MANAGER", "FORM_FIELD");
  private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
  private static final Pattern FIELD = Pattern.compile("^[A-Za-z_][A-Za-z0-9_.-]{0,63}$");
  private static final int MAX_NODES = 100;
  private static final int MAX_EDGES = 300;

  private WorkflowDefinitionSupport() {}

  public static WorkflowModel parseAndValidate(JsonMapper mapper, String json) {
    if (json == null || json.isBlank()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "流程定义 JSON 不能为空");
    }
    WorkflowModel model;
    try {
      model = mapper.readValue(json, WorkflowModel.class);
    } catch (Exception ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "流程定义 JSON 不合法：" + shortMessage(ex.getMessage()));
    }
    validate(model);
    return model;
  }

  public static void validate(WorkflowModel model) {
    if (model == null || model.nodes() == null || model.nodes().isEmpty()) {
      throw invalid("流程定义至少需要一个节点（nodes）");
    }
    if (model.nodes().size() > MAX_NODES) {
      throw invalid("节点数量不能超过 " + MAX_NODES);
    }
    List<WorkflowEdge> edges = model.edges() == null ? List.of() : model.edges();
    if (edges.size() > MAX_EDGES) {
      throw invalid("连线数量不能超过 " + MAX_EDGES);
    }
    String topReject =
        model.settings() == null ? null : trimToNull(model.settings().rejectPolicy());
    if (topReject != null && !TO_STARTER.equals(topReject) && !TO_PREVIOUS.equals(topReject)) {
      throw invalid("settings.rejectPolicy 仅支持 TO_STARTER / TO_PREVIOUS");
    }

    Map<String, WorkflowNode> nodes = new LinkedHashMap<>();
    int starts = 0;
    int ends = 0;
    for (WorkflowNode node : model.nodes()) {
      if (node == null || node.key() == null || !KEY.matcher(node.key().trim()).matches()) {
        throw invalid("节点 key 必须为 1~64 位字母/数字/下划线/中划线");
      }
      String key = node.key().trim();
      if (nodes.put(key, node) != null) {
        throw invalid("节点 key 重复：" + key);
      }
      String type = node.type() == null ? "" : node.type().trim().toUpperCase(Locale.ROOT);
      if (!NODE_TYPES.contains(type)) {
        throw invalid("节点 " + key + " 的 type 仅支持 START/APPROVAL/CONDITION/END");
      }
      String name = trimToNull(node.name());
      if (name != null && name.length() > 128) {
        throw invalid("节点 " + key + " 的名称不能超过 128 个字符");
      }
      if (START.equals(type)) starts++;
      if (END.equals(type)) ends++;
      if (APPROVAL.equals(type)) {
        validateApproval(node, key);
      }
      String reject = trimToNull(node.rejectPolicy());
      if (reject != null && !TO_STARTER.equals(reject) && !TO_PREVIOUS.equals(reject)) {
        throw invalid("节点 " + key + " 的 rejectPolicy 仅支持 TO_STARTER / TO_PREVIOUS");
      }
    }
    if (starts != 1) throw invalid("流程定义必须且只能有一个 START 节点（当前 " + starts + " 个）");
    if (ends < 1) throw invalid("流程定义至少需要一个 END 节点");

    List<String> startKeys =
        nodes.values().stream()
            .filter(n -> START.equals(typeOf(n)))
            .map(WorkflowNode::key)
            .toList();
    String startKey = startKeys.get(0);

    Map<String, List<WorkflowEdge>> outgoing = new HashMap<>();
    Map<String, Integer> indegree = new HashMap<>();
    for (String key : nodes.keySet()) {
      outgoing.put(key, new ArrayList<>());
      indegree.put(key, 0);
    }
    Set<String> seenEdges = new HashSet<>();
    for (WorkflowEdge edge : edges) {
      if (edge == null || edge.from() == null || edge.to() == null) {
        throw invalid("连线必须同时包含 from 与 to");
      }
      String from = edge.from().trim();
      String to = edge.to().trim();
      if (!nodes.containsKey(from) || !nodes.containsKey(to)) {
        throw invalid("连线引用了不存在的节点：" + from + " -> " + to);
      }
      if (from.equals(to)) throw invalid("不允许自环：" + from);
      String condition = trimToNull(edge.condition());
      if (condition != null) {
        NodeKind kind = NodeKind.of(nodes.get(from));
        if (kind != NodeKind.CONDITION) {
          throw invalid("只有 CONDITION 节点的出边可以配置 condition（" + from + " -> " + to + "）");
        }
        try {
          ConditionExpression.validate(condition);
        } catch (ConditionExpression.ExpressionException ex) {
          throw invalid("节点 " + from + " 的连线条件不合法：" + ex.getMessage());
        }
      }
      if (!seenEdges.add(from + "->" + to + "|" + (condition == null ? "" : condition))) {
        throw invalid("存在重复连线：" + from + " -> " + to);
      }
      outgoing.get(from).add(edge);
      indegree.merge(to, 1, Integer::sum);
    }

    for (WorkflowNode node : nodes.values()) {
      String key = node.key().trim();
      NodeKind kind = NodeKind.of(node);
      List<WorkflowEdge> out = outgoing.get(key);
      switch (kind) {
        case START -> {
          if (out.size() != 1) throw invalid("START 节点必须恰好有 1 条出边（" + key + "）");
          if (trimToNull(out.get(0).condition()) != null) {
            throw invalid("START 节点的出边不能配置 condition");
          }
        }
        case END -> {
          if (!out.isEmpty()) throw invalid("END 节点不能有出边（" + key + "）");
        }
        case APPROVAL -> {
          if (out.size() != 1) throw invalid("APPROVAL 节点必须恰好有 1 条出边（" + key + "）");
          if (trimToNull(out.get(0).condition()) != null) {
            throw invalid("APPROVAL 节点的出边不能配置 condition（" + key + "）");
          }
        }
        case CONDITION -> {
          if (out.isEmpty()) throw invalid("CONDITION 节点至少需要 1 条出边（" + key + "）");
          long defaults = out.stream().filter(e -> trimToNull(e.condition()) == null).count();
          if (defaults != 1) {
            throw invalid("CONDITION 节点必须恰好有 1 条不带 condition 的默认边（" + key + "）");
          }
        }
      }
      if (kind != NodeKind.END && !out.isEmpty()) {
        for (WorkflowEdge edge : out) {
          if (kind != NodeKind.CONDITION && trimToNull(edge.condition()) != null) {
            throw invalid("非条件节点不允许带 condition 的出边：" + key);
          }
        }
      }
    }

    // Cycle detection (Kahn): any cycle is rejected; no runtime loops are allowed.
    Deque<String> queue = new ArrayDeque<>();
    for (Map.Entry<String, Integer> e : indegree.entrySet()) {
      if (e.getValue() == 0) queue.add(e.getKey());
    }
    int processed = 0;
    Map<String, Integer> mutableIndegree = new HashMap<>(indegree);
    while (!queue.isEmpty()) {
      String key = queue.removeFirst();
      processed++;
      for (WorkflowEdge edge : outgoing.get(key)) {
        String to = edge.to().trim();
        int next = mutableIndegree.merge(to, -1, Integer::sum);
        if (next == 0) queue.add(to);
      }
    }
    if (processed != nodes.size()) {
      throw invalid("流程定义含环（cycle），只允许无环 DAG；被环涉及的节点不在拓扑序内");
    }

    // Every node must be reachable from START (ignoring conditions).
    Set<String> reachable = new HashSet<>();
    Deque<String> dfs = new ArrayDeque<>();
    dfs.add(startKey);
    while (!dfs.isEmpty()) {
      String key = dfs.removeFirst();
      if (!reachable.add(key)) continue;
      for (WorkflowEdge edge : outgoing.get(key)) dfs.add(edge.to().trim());
    }
    if (reachable.size() != nodes.size()) {
      List<String> unreachable =
          nodes.keySet().stream().filter(k -> !reachable.contains(k)).toList();
      throw invalid("存在从 START 不可达的节点：" + unreachable);
    }
  }

  private static void validateApproval(WorkflowNode node, String key) {
    ApproverRule rule = node.approver();
    if (rule == null || rule.type() == null || rule.type().isBlank()) {
      throw invalid("APPROVAL 节点必须配置 approver（审批人规则）：" + key);
    }
    String type = rule.type().trim().toUpperCase(Locale.ROOT);
    if (!APPROVER_TYPES.contains(type)) {
      throw invalid(
          "APPROVAL 节点 "
              + key
              + " 的审批人规则 type 仅支持 USER/ROLE/DEPT_LEADER/STARTER_MANAGER/FORM_FIELD");
    }
    switch (type) {
      case "USER" -> {
        if (rule.userIds() == null || rule.userIds().isEmpty()) {
          throw invalid("APPLY USER 规则必须提供 userIds：" + key);
        }
        for (String raw : rule.userIds()) {
          Long id = parseId(raw);
          if (id == null || id <= 0) {
            throw invalid("USER 规则的 userIds 必须为正整数：" + key);
          }
        }
      }
      case "ROLE" -> {
        if (trimToNull(rule.roleCode()) == null) {
          throw invalid("ROLE 规则必须提供 roleCode：" + key);
        }
      }
      case "DEPT_LEADER" -> {
        if (trimToNull(rule.deptId()) != null && parseId(rule.deptId()) == null) {
          throw invalid("DEPT_LEADER 规则的 deptId 必须为数字：" + key);
        }
      }
      case "FORM_FIELD" -> {
        if (trimToNull(rule.field()) == null || !FIELD.matcher(rule.field().trim()).matches()) {
          throw invalid("FORM_FIELD 规则必须提供合法 field 名称：" + key);
        }
      }
      default -> {
        // STARTER_MANAGER has no extra fields.
      }
    }
    String mode = trimToNull(node.approvalMode());
    if (mode != null) {
      String upper = mode.toUpperCase(Locale.ROOT);
      if (!ALL.equals(upper) && !ANY.equals(upper)) {
        throw invalid("APPROVAL 节点 approvalMode 仅支持 ALL（会签）或 ANY（或签）：" + key);
      }
    }
    if (node.timeoutSeconds() != null) {
      if (node.timeoutSeconds() <= 0 || node.timeoutSeconds() > 2_592_000) {
        throw invalid("timeoutSeconds 取值范围为 1~2592000 秒：" + key);
      }
      String action = trimToNull(node.timeoutAction());
      if (action != null
          && !REMIND.equals(action.toUpperCase(Locale.ROOT))
          && !AUTO_APPROVE.equals(action.toUpperCase(Locale.ROOT))) {
        throw invalid("timeoutAction 仅支持 REMIND / AUTO_APPROVE：" + key);
      }
    }
  }

  // ------------------------------------------------------------------ helpers used by the engine

  public static String typeOf(WorkflowNode node) {
    return node.type() == null ? "" : node.type().trim().toUpperCase(Locale.ROOT);
  }

  public static String nameOf(WorkflowNode node) {
    String name = trimToNull(node.name());
    return name == null ? node.key() : name;
  }

  public static String approvalModeOf(WorkflowNode node) {
    String mode = trimToNull(node.approvalMode());
    return mode == null ? ALL : mode.toUpperCase(Locale.ROOT);
  }

  public static String timeoutActionOf(WorkflowNode node) {
    String action = trimToNull(node.timeoutAction());
    return action == null ? REMIND : action.toUpperCase(Locale.ROOT);
  }

  public static String rejectPolicyOf(WorkflowModel model, WorkflowNode node) {
    String nodePolicy = node.rejectPolicy() == null ? null : trimToNull(node.rejectPolicy());
    if (nodePolicy != null) return nodePolicy.toUpperCase(Locale.ROOT);
    String top = model.settings() == null ? null : trimToNull(model.settings().rejectPolicy());
    return top == null ? TO_STARTER : top.toUpperCase(Locale.ROOT);
  }

  public static String approverTypeOf(ApproverRule rule) {
    return rule == null || rule.type() == null ? "" : rule.type().trim().toUpperCase(Locale.ROOT);
  }

  public static Map<String, WorkflowNode> nodeMap(WorkflowModel model) {
    Map<String, WorkflowNode> map = new LinkedHashMap<>();
    for (WorkflowNode node : model.nodes()) map.put(node.key().trim(), node);
    return map;
  }

  public static Map<String, List<WorkflowEdge>> outgoingMap(WorkflowModel model) {
    Map<String, List<WorkflowEdge>> map = new HashMap<>();
    for (WorkflowNode node : model.nodes()) map.put(node.key().trim(), new ArrayList<>());
    if (model.edges() != null) {
      for (WorkflowEdge edge : model.edges()) {
        map.computeIfAbsent(edge.from().trim(), k -> new ArrayList<>()).add(edge);
      }
    }
    return map;
  }

  public static Long parseId(String raw) {
    if (raw == null) return null;
    String text = raw.trim();
    if (text.isEmpty()) return null;
    try {
      return Long.parseLong(text);
    } catch (NumberFormatException ex) {
      return null;
    }
  }

  public static String trimToNull(String value) {
    if (value == null) return null;
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  public static BusinessException invalid(String message) {
    return new BusinessException(ErrorCode.PARAM_ERROR, message);
  }

  private static String shortMessage(String message) {
    if (message == null) return "格式错误";
    return message.length() > 300 ? message.substring(0, 300) : message;
  }

  private enum NodeKind {
    START,
    APPROVAL,
    CONDITION,
    END;

    static NodeKind of(WorkflowNode node) {
      return valueOf(typeOf(node));
    }
  }
}
