package com.enterprise.platform.workflow.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.workflow.entity.WfTaskEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WfTaskMapper extends BaseMapper<WfTaskEntity> {

  String TASK_COLUMNS =
      "t.id, t.tenant_id, t.instance_id, t.node_exec_id, t.def_id, t.node_key, t.node_name,"
          + " t.task_name, t.assignee_id, t.assignee_type, t.candidate_json, t.approve_mode,"
          + " t.approve_count, t.required_count, t.status, t.due_at, t.finished_at, t.created_by,"
          + " t.created_at, t.updated_by, t.updated_at, t.deleted, t.version";

  /**
   * My todo: PENDING tasks of my user on RUNNING instances (keyword matches
   * title/businessKey/node).
   */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "<script>SELECT "
          + TASK_COLUMNS
          + " FROM wf_task t JOIN wf_instance i ON i.id = t.instance_id AND i.tenant_id = t.tenant_id"
          + " AND i.deleted = 0 WHERE t.tenant_id = #{tenantId} AND t.deleted = 0"
          + " AND t.assignee_id = #{userId} AND t.status = 'PENDING' AND i.status = 'RUNNING'"
          + "<if test='keyword != null and keyword != \"\"'>"
          + " AND (i.title LIKE CONCAT('%', #{keyword}, '%') OR i.business_key LIKE CONCAT('%', #{keyword}, '%')"
          + " OR t.node_name LIKE CONCAT('%', #{keyword}, '%'))</if>"
          + " ORDER BY t.created_at DESC, t.id DESC</script>")
  Page<WfTaskEntity> selectTodoPage(
      Page<WfTaskEntity> page,
      @Param("tenantId") long tenantId,
      @Param("userId") long userId,
      @Param("keyword") String keyword);

  /** My done: tasks assigned to me that I approved/rejected/transferred. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "<script>SELECT "
          + TASK_COLUMNS
          + " FROM wf_task t JOIN wf_instance i ON i.id = t.instance_id AND i.tenant_id = t.tenant_id"
          + " AND i.deleted = 0 WHERE t.tenant_id = #{tenantId} AND t.deleted = 0"
          + " AND t.assignee_id = #{userId} AND t.status IN ('APPROVED','REJECTED','TRANSFERRED')"
          + "<if test='keyword != null and keyword != \"\"'>"
          + " AND (i.title LIKE CONCAT('%', #{keyword}, '%') OR i.business_key LIKE CONCAT('%', #{keyword}, '%')"
          + " OR t.node_name LIKE CONCAT('%', #{keyword}, '%'))</if>"
          + " ORDER BY t.finished_at DESC, t.id DESC</script>")
  Page<WfTaskEntity> selectDonePage(
      Page<WfTaskEntity> page,
      @Param("tenantId") long tenantId,
      @Param("userId") long userId,
      @Param("keyword") String keyword);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM wf_task t JOIN wf_instance i ON i.id = t.instance_id"
          + " AND i.tenant_id = t.tenant_id AND i.deleted = 0 WHERE t.tenant_id = #{tenantId}"
          + " AND t.deleted = 0 AND t.assignee_id = #{userId} AND t.status = 'PENDING'"
          + " AND i.status = 'RUNNING'")
  long countTodo(@Param("tenantId") long tenantId, @Param("userId") long userId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM wf_task t JOIN wf_instance i ON i.id = t.instance_id"
          + " AND i.tenant_id = t.tenant_id AND i.deleted = 0 WHERE t.tenant_id = #{tenantId}"
          + " AND t.deleted = 0 AND t.assignee_id = #{userId}"
          + " AND t.status IN ('APPROVED','REJECTED','TRANSFERRED')")
  long countDone(@Param("tenantId") long tenantId, @Param("userId") long userId);
}
