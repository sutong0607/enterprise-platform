package com.enterprise.platform.workflow.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.workflow.entity.WfInstanceEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WfInstanceMapper extends BaseMapper<WfInstanceEntity> {

  /**
   * Locks the instance row. Every mutating workflow action starts with this SELECT ... FOR UPDATE,
   * which serializes approvals/withdraw/timeouts on the same instance; combined with conditional
   * status updates this prevents duplicate advancement.
   */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, def_id, def_key, def_version, business_key, business_type, title,"
          + " status, current_node_key, current_node_name, form_data, variables_json, form_key,"
          + " form_version, form_instance_id, started_by,"
          + " started_at, ended_at, created_by, created_at, updated_by, updated_at, deleted, version"
          + " FROM wf_instance WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted = 0"
          + " FOR UPDATE")
  WfInstanceEntity selectForUpdate(@Param("tenantId") long tenantId, @Param("id") long id);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM wf_instance WHERE tenant_id = #{tenantId} AND def_key = #{defKey}"
          + " AND business_key = #{businessKey} AND deleted = 0")
  long countByBusinessKey(
      @Param("tenantId") long tenantId,
      @Param("defKey") String defKey,
      @Param("businessKey") String businessKey);
}
