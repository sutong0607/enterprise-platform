package com.enterprise.platform.form.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.form.entity.FormInstanceFieldEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FormInstanceFieldMapper extends BaseMapper<FormInstanceFieldEntity> {

  /**
   * Index rows are derived data: physically delete before re-indexing so the unique key is
   * reusable.
   */
  @InterceptorIgnore(tenantLine = "true")
  @Delete(
      "DELETE FROM form_instance_field WHERE tenant_id = #{tenantId} AND instance_id = #{instanceId}")
  int deleteByInstance(@Param("tenantId") long tenantId, @Param("instanceId") long instanceId);
}
