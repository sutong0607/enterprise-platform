package com.enterprise.platform.workflow.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.workflow.entity.WfDefEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WfDefMapper extends BaseMapper<WfDefEntity> {

  /** Version numbers are never reused, even when an old draft was soft-deleted. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COALESCE(MAX(def_version), 0) FROM wf_def WHERE tenant_id = #{tenantId}"
          + " AND def_key = #{defKey}")
  Integer maxVersionIncludingDeleted(
      @Param("tenantId") long tenantId, @Param("defKey") String defKey);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, def_key, def_name, def_version, status, active_key, definition_json,"
          + " remark, created_by, created_at, updated_by, updated_at, deleted, version"
          + " FROM wf_def WHERE tenant_id = #{tenantId} AND def_key = #{defKey}"
          + " AND status = 'ACTIVE' AND deleted = 0 ORDER BY id DESC LIMIT 1")
  WfDefEntity findActiveByKey(@Param("tenantId") long tenantId, @Param("defKey") String defKey);

  /** Locks every version row of one defKey so concurrent publish calls stay serialized. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id FROM wf_def WHERE tenant_id = #{tenantId} AND def_key = #{defKey}"
          + " AND deleted = 0 ORDER BY id FOR UPDATE")
  List<Long> lockVersionsByKey(@Param("tenantId") long tenantId, @Param("defKey") String defKey);
}
