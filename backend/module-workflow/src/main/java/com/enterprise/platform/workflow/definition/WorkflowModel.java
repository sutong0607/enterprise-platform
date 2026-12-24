package com.enterprise.platform.workflow.definition;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** Parsed JSON tree of a workflow definition (stored as wf_def.definition_json). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkflowModel(
    List<WorkflowNode> nodes, List<WorkflowEdge> edges, WorkflowSettings settings) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record WorkflowNode(
      String key,
      String name,
      String type,
      String approvalMode,
      ApproverRule approver,
      Integer timeoutSeconds,
      String timeoutAction,
      String rejectPolicy) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record WorkflowEdge(String from, String to, String condition) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record WorkflowSettings(String rejectPolicy) {}

  /** Approver rule. type: USER | ROLE | DEPT_LEADER | STARTER_MANAGER | FORM_FIELD. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record ApproverRule(
      String type, List<String> userIds, String roleCode, String deptId, String field) {}
}
