package com.enterprise.platform.workflow.service;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.workflow.definition.WorkflowDefinitionSupport;
import com.enterprise.platform.workflow.definition.WorkflowModel.ApproverRule;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Resolves an approver rule into a concrete candidate user set.
 *
 * <ul>
 *   <li>USER — userIds list;
 *   <li>ROLE — active users holding roleCode;
 *   <li>DEPT_LEADER — leader of rule.deptId (or the starter's department when omitted);
 *   <li>STARTER_MANAGER — leader of the starter's department; if that leader is the starter, walks
 *       up parent departments until another active user is found;
 *   <li>FORM_FIELD — a form/variable field value (single id, comma separated or list of ids).
 * </ul>
 */
@Service
public class ApproverResolver {

  private final UserDirectoryService userDirectoryService;

  public ApproverResolver(UserDirectoryService userDirectoryService) {
    this.userDirectoryService = userDirectoryService;
  }

  public List<Long> resolve(ApproverRule rule, Map<String, Object> variables, long starterId) {
    if (rule == null || rule.type() == null) {
      throw invalid("审批人规则为空");
    }
    String type = WorkflowDefinitionSupport.approverTypeOf(rule);
    List<Long> candidates =
        switch (type) {
          case "USER" -> resolveUsers(rule);
          case "ROLE" -> resolveRole(rule);
          case "DEPT_LEADER" -> resolveDeptLeader(rule, starterId);
          case "STARTER_MANAGER" -> resolveStarterManager(starterId);
          case "FORM_FIELD" -> resolveFormField(rule, variables);
          default -> throw invalid("不支持的审批人规则类型：" + type);
        };
    if (candidates.isEmpty()) {
      throw invalid("审批人规则没有解析出任何候选用户（规则类型 " + type + "）");
    }
    List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(candidates));
    distinct.sort(Long::compareTo);
    return distinct;
  }

  private List<Long> resolveUsers(ApproverRule rule) {
    List<Long> ids = new ArrayList<>();
    if (rule.userIds() == null) {
      return ids;
    }
    for (String raw : rule.userIds()) {
      Long id = WorkflowDefinitionSupport.parseId(raw);
      if (id == null || id <= 0) {
        throw invalid("USER 审批人规则包含非法用户 ID：" + raw);
      }
      requireActive(id, "USER 审批人");
      ids.add(id);
    }
    return ids;
  }

  private List<Long> resolveRole(ApproverRule rule) {
    String roleCode = WorkflowDefinitionSupport.trimToNull(rule.roleCode());
    if (roleCode == null) {
      throw invalid("ROLE 审批人规则缺少 roleCode");
    }
    List<Long> ids = userDirectoryService.findActiveUserIdsByRoleCode(roleCode);
    if (ids.isEmpty()) {
      throw invalid("角色 " + roleCode + " 下没有启用用户可作为审批人");
    }
    return ids;
  }

  private List<Long> resolveDeptLeader(ApproverRule rule, long starterId) {
    Long deptId = WorkflowDefinitionSupport.parseId(rule.deptId());
    if (deptId == null || deptId <= 0) {
      deptId = userDirectoryService.findUserDeptId(starterId);
    }
    if (deptId == null || deptId <= 0) {
      throw invalid("DEPT_LEADER 无法确定部门（规则未给 deptId 且发起人没有部门）");
    }
    Long leader = userDirectoryService.findDeptLeaderId(deptId);
    if (leader == null) {
      throw invalid("部门 " + deptId + " 未设置负责人（leader_id），无法解析审批人");
    }
    requireActive(leader, "DEPT_LEADER 部门负责人");
    return List.of(leader);
  }

  private List<Long> resolveStarterManager(long starterId) {
    Long deptId = userDirectoryService.findUserDeptId(starterId);
    int guard = 0;
    while (deptId != null && deptId > 0 && guard++ < 20) {
      Long leader = userDirectoryService.findDeptLeaderId(deptId);
      if (leader != null && leader != starterId && userDirectoryService.existsActiveUser(leader)) {
        return List.of(leader);
      }
      deptId = userDirectoryService.findParentDeptId(deptId);
    }
    throw invalid("STARTER_MANAGER 无法解析发起人上级（部门负责人链为空或仅发起人本人）");
  }

  private List<Long> resolveFormField(ApproverRule rule, Map<String, Object> variables) {
    String field = WorkflowDefinitionSupport.trimToNull(rule.field());
    if (field == null) {
      throw invalid("FORM_FIELD 审批人规则缺少 field");
    }
    Object value = fieldValue(variables, field);
    if (value == null) {
      throw invalid("表单字段 " + field + " 未提供审批人用户 ID");
    }
    List<Long> ids = parseIds(value, field);
    if (ids.isEmpty()) {
      throw invalid("表单字段 " + field + " 未提供可用审批人用户 ID");
    }
    for (Long id : ids) {
      requireActive(id, "FORM_FIELD 审批人");
    }
    return ids;
  }

  private Object fieldValue(Map<String, Object> variables, String field) {
    if (variables == null) return null;
    if (variables.containsKey(field)) return variables.get(field);
    Object current = variables;
    for (String part : field.split("\\.")) {
      if (current instanceof Map<?, ?> map) {
        current = map.get(part);
      } else {
        return null;
      }
    }
    return current;
  }

  private List<Long> parseIds(Object value, String field) {
    List<Long> ids = new ArrayList<>();
    if (value instanceof Collection<?> collection) {
      for (Object item : collection) addId(ids, item, field);
      return ids;
    }
    if (value instanceof Object[] array) {
      for (Object item : array) addId(ids, item, field);
      return ids;
    }
    if (value instanceof String text) {
      for (String part : text.split("[,，\\s]+")) {
        if (!part.isBlank()) addId(ids, part, field);
      }
      return ids;
    }
    addId(ids, value, field);
    return ids;
  }

  private void addId(List<Long> ids, Object item, String field) {
    if (item instanceof Number number) {
      long id = number.longValue();
      if (id > 0) ids.add(id);
      return;
    }
    if (item == null) return;
    Long id = WorkflowDefinitionSupport.parseId(String.valueOf(item));
    if (id == null || id <= 0) {
      throw invalid("表单字段 " + field + " 的审批人用户 ID 非法：" + item);
    }
    ids.add(id);
  }

  private void requireActive(long userId, String label) {
    if (!userDirectoryService.existsActiveUser(userId)) {
      throw invalid(label + "用户不存在或已停用：" + userId);
    }
  }

  private BusinessException invalid(String message) {
    return new BusinessException(ErrorCode.PARAM_ERROR, message);
  }
}
