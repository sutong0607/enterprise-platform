package com.enterprise.platform.workflow.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.workflow.entity.WfNodeExecEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WfNodeExecMapper extends BaseMapper<WfNodeExecEntity> {

  /** Cross-tenant timeout scan: due RUNNING nodes only; the caller sets tenant context per node. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, instance_id, node_key, node_name, node_type, visit_no, status,"
          + " approve_mode, required_count, approve_count, entered_at, finished_at, due_at,"
          + " timeout_action, reminded_at, timeout_at, branch_target, created_by, created_at,"
          + " updated_by, updated_at, deleted, version FROM wf_node_exec WHERE deleted = 0"
          + " AND status = 'RUNNING' AND due_at IS NOT NULL AND due_at <= #{now}"
          + " ORDER BY due_at, id LIMIT 100")
  List<WfNodeExecEntity> selectDue(@Param("now") LocalDateTime now);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COALESCE(MAX(visit_no), 0) FROM wf_node_exec WHERE tenant_id = #{tenantId}"
          + " AND instance_id = #{instanceId} AND node_key = #{nodeKey}")
  int maxVisitNo(
      @Param("tenantId") long tenantId,
      @Param("instanceId") long instanceId,
      @Param("nodeKey") String nodeKey);
}
