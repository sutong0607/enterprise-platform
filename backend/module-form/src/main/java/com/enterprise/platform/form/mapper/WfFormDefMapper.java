package com.enterprise.platform.form.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.form.entity.WfFormDefEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WfFormDefMapper extends BaseMapper<WfFormDefEntity> {

  String COLUMNS =
      "id, tenant_id, form_key, form_name, form_version, status, active_key, schema_json,"
          + " layout_json, remark, created_by, created_at, updated_by, updated_at, deleted, version";

  /** Version numbers are never reused, even when an old draft was soft-deleted. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COALESCE(MAX(form_version), 0) FROM wf_form_def WHERE tenant_id = #{tenantId}"
          + " AND form_key = #{formKey}")
  Integer maxVersionIncludingDeleted(
      @Param("tenantId") long tenantId, @Param("formKey") String formKey);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT "
          + COLUMNS
          + " FROM wf_form_def WHERE tenant_id = #{tenantId} AND form_key = #{formKey}"
          + " AND status = 'ACTIVE' AND deleted = 0 ORDER BY id DESC LIMIT 1")
  WfFormDefEntity findActiveByKey(
      @Param("tenantId") long tenantId, @Param("formKey") String formKey);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT "
          + COLUMNS
          + " FROM wf_form_def WHERE tenant_id = #{tenantId} AND form_key = #{formKey}"
          + " AND form_version = #{formVersion} AND deleted = 0 LIMIT 1")
  WfFormDefEntity findByKeyAndVersion(
      @Param("tenantId") long tenantId,
      @Param("formKey") String formKey,
      @Param("formVersion") int formVersion);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT "
          + COLUMNS
          + " FROM wf_form_def WHERE tenant_id = #{tenantId} AND form_key = #{formKey}"
          + " AND deleted = 0 ORDER BY form_version DESC, id DESC LIMIT 1")
  WfFormDefEntity findLatestByKey(
      @Param("tenantId") long tenantId, @Param("formKey") String formKey);

  /** Locks every version row of one formKey so concurrent publish calls stay serialized. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id FROM wf_form_def WHERE tenant_id = #{tenantId} AND form_key = #{formKey}"
          + " AND deleted = 0 ORDER BY id FOR UPDATE")
  List<Long> lockVersionsByKey(@Param("tenantId") long tenantId, @Param("formKey") String formKey);
}
