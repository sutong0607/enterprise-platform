package com.enterprise.platform.form.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.form.entity.FormInstanceEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FormInstanceMapper extends BaseMapper<FormInstanceEntity> {

  /**
   * Locks the form instance row before editing its data from a pending approval task (serializes
   * concurrent edits and keeps the reindexed field rows consistent with data_json).
   */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, form_key, form_name, form_version, business_key, data_json, status,"
          + " wf_instance_id, created_by, created_at, updated_by, updated_at, deleted, version"
          + " FROM form_instance WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted = 0"
          + " FOR UPDATE")
  FormInstanceEntity selectForUpdate(@Param("tenantId") long tenantId, @Param("id") long id);
}
