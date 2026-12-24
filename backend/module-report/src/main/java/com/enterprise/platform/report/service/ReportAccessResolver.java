package com.enterprise.platform.report.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService;
import com.enterprise.platform.iam.rbac.service.UserDirectoryService.DeptBrief;
import com.enterprise.platform.report.entity.ReportAccessRuleEntity;
import com.enterprise.platform.report.mapper.ReportAccessRuleMapper;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Resolves the report-specific row filter and hidden columns for the current user's roles.
 *
 * <p>This is deliberately independent from CRM's {@code @DataScope}: dataset policies are
 * configured per dataset x role in report_access_rule. Semantics: datasets without rules are
 * readable by anyone holding the dataset execute permission; matched rules combine as OR (more
 * permissive unless an ALL rule is present); matched hidden columns are unioned; a dataset with
 * rules but no role match is denied (403).
 */
@Service
public class ReportAccessResolver {

  private final ReportAccessRuleMapper ruleMapper;
  private final UserDirectoryService userDirectoryService;

  public ReportAccessResolver(
      ReportAccessRuleMapper ruleMapper, UserDirectoryService userDirectoryService) {
    this.ruleMapper = ruleMapper;
    this.userDirectoryService = userDirectoryService;
  }

  /** Resolved policy: row filter SQL fragment (already parameterised) plus hidden columns. */
  public record AccessPolicy(
      boolean allowed, String rowFilter, Set<String> hiddenColumns, boolean needsDeptScope) {}

  public AccessPolicy resolve(long datasetId, List<Long> roleIds) {
    List<ReportAccessRuleEntity> rules =
        ruleMapper.selectList(
            new QueryWrapper<ReportAccessRuleEntity>()
                .eq("tenant_id", tenantId())
                .eq("dataset_id", datasetId)
                .orderByAsc("id"));
    if (rules.isEmpty()) {
      return new AccessPolicy(true, null, Set.of(), false);
    }
    Set<Long> roleSet = new LinkedHashSet<>(roleIds == null ? List.of() : roleIds);
    List<ReportAccessRuleEntity> matched =
        rules.stream().filter(r -> roleSet.contains(r.getRoleId())).toList();
    if (matched.isEmpty()) {
      return new AccessPolicy(false, null, Set.of(), false);
    }
    Set<String> hidden = new LinkedHashSet<>();
    for (ReportAccessRuleEntity rule : matched) {
      hidden.addAll(splitCsv(rule.getHiddenColumns()));
    }
    boolean unrestricted = matched.stream().anyMatch(r -> "ALL".equals(ruleType(r)));
    if (unrestricted) {
      return new AccessPolicy(true, null, hidden, false);
    }
    List<String> fragments = new ArrayList<>();
    boolean needsDept = false;
    for (ReportAccessRuleEntity rule : matched) {
      String type = ruleType(rule);
      switch (type) {
        case "SELF" -> fragments.add(requireColumn(rule) + " = :currentUserId");
        case "DEPT" -> {
          needsDept = true;
          fragments.add(requireColumn(rule) + " IN (:userDeptIds)");
        }
        case "CUSTOM" -> {
          if (rule.getFilterExpr() == null || rule.getFilterExpr().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "数据集行权限配置缺少自定义过滤条件");
          }
          if (rule.getFilterExpr().contains(":userDeptIds")) {
            needsDept = true;
          }
          fragments.add("(" + rule.getFilterExpr().trim() + ")");
        }
        default ->
            throw new BusinessException(ErrorCode.PARAM_ERROR, "未知的行权限类型：" + rule.getRuleType());
      }
    }
    String rowFilter = "(" + String.join(" OR ", fragments) + ")";
    return new AccessPolicy(true, rowFilter, hidden, needsDept);
  }

  /** Department subtree (own department plus all enabled descendants) for DEPT row filters. */
  public List<Long> userDeptScope(long userId) {
    Long deptId = userDirectoryService.findUserDeptId(userId);
    if (deptId == null) {
      return List.of();
    }
    List<DeptBrief> depts = userDirectoryService.listActiveDepts();
    Map<Long, List<Long>> children = new LinkedHashMap<>();
    for (DeptBrief dept : depts) {
      if (dept.parentId() != null) {
        children.computeIfAbsent(dept.parentId(), k -> new ArrayList<>()).add(dept.id());
      }
    }
    Set<Long> seen = new LinkedHashSet<>();
    Deque<Long> queue = new ArrayDeque<>();
    queue.add(deptId);
    while (!queue.isEmpty()) {
      Long current = queue.poll();
      if (!seen.add(current)) {
        continue;
      }
      for (Long child : children.getOrDefault(current, List.of())) {
        queue.add(child);
      }
    }
    return List.copyOf(seen);
  }

  private String requireColumn(ReportAccessRuleEntity rule) {
    if (rule.getRowColumn() == null || rule.getRowColumn().isBlank()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "数据集行权限配置缺少过滤列");
    }
    return rule.getRowColumn().trim();
  }

  private String ruleType(ReportAccessRuleEntity rule) {
    return rule.getRuleType() == null ? "ALL" : rule.getRuleType().trim().toUpperCase();
  }

  public static List<String> splitCsv(String value) {
    if (value == null || value.isBlank()) {
      return List.of();
    }
    List<String> out = new ArrayList<>();
    for (String part : value.split(",")) {
      String trimmed = part.trim();
      if (!trimmed.isEmpty()) {
        out.add(trimmed);
      }
    }
    return out;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }
}
