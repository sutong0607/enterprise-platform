package com.enterprise.platform.file.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.file.entity.SysFileEntity;
import java.util.Map;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysFileMapper extends BaseMapper<SysFileEntity> {

  /** Hard delete is allowed only for a row already moved to the recycle bin. */
  @InterceptorIgnore(tenantLine = "true")
  @Delete("DELETE FROM sys_file WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 1")
  int purgeHard(@Param("id") Long id, @Param("tenantId") Long tenantId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM sys_file WHERE tenant_id = #{tenantId} AND sha256 = #{sha256}"
          + " AND upload_status = 'SUCCESS' AND deleted = 0 AND id <> #{excludeId}")
  long countByShaForTenant(
      @Param("tenantId") long tenantId,
      @Param("sha256") String sha256,
      @Param("excludeId") long excludeId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, file_name, original_name, bucket, object_key, url, file_size,"
          + " content_type, extension, sha256, storage_type, is_public, upload_status,"
          + " created_by, created_at, updated_by, updated_at, deleted, version"
          + " FROM sys_file WHERE tenant_id = #{tenantId} AND sha256 = #{sha256}"
          + " AND upload_status = 'SUCCESS' AND deleted = 0 AND id <> #{excludeId}"
          + " ORDER BY id LIMIT 1")
  SysFileEntity findDuplicate(
      @Param("tenantId") long tenantId,
      @Param("sha256") String sha256,
      @Param("excludeId") long excludeId);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "<script>"
          + "SELECT id, tenant_id, file_name, original_name, bucket, object_key, url, file_size,"
          + " content_type, extension, sha256, storage_type, is_public, upload_status,"
          + " created_by, created_at, updated_by, updated_at, deleted, version"
          + " FROM sys_file WHERE tenant_id = #{tenantId} AND deleted = 1"
          + " AND upload_status = 'SUCCESS'"
          + "<if test='keyword != null and keyword != \"\"'>"
          + " AND (original_name LIKE CONCAT('%', #{keyword}, '%')"
          + " OR file_name LIKE CONCAT('%', #{keyword}, '%'))"
          + "</if>"
          + " ORDER BY updated_at DESC, id DESC"
          + "</script>")
  com.baomidou.mybatisplus.extension.plugins.pagination.Page<SysFileEntity> selectDeletedPage(
      com.baomidou.mybatisplus.extension.plugins.pagination.Page<SysFileEntity> page,
      @Param("tenantId") long tenantId,
      @Param("keyword") String keyword);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, file_name, original_name, bucket, object_key, url, file_size,"
          + " content_type, extension, sha256, storage_type, is_public, upload_status,"
          + " created_by, created_at, updated_by, updated_at, deleted, version"
          + " FROM sys_file WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted = 1")
  SysFileEntity findDeletedById(@Param("tenantId") long tenantId, @Param("id") long id);

  @InterceptorIgnore(tenantLine = "true")
  @Update(
      "UPDATE sys_file SET deleted = 0, updated_by = #{userId}, updated_at = NOW(3),"
          + " version = version + 1 WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted = 1")
  int restoreById(
      @Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

  /** Aggregated statistics used by the file page header. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) AS total, COALESCE(SUM(file_size), 0) AS totalSize FROM sys_file"
          + " WHERE tenant_id = #{tenantId} AND upload_status = 'SUCCESS' AND deleted = #{deleted}")
  Map<String, Object> stats(@Param("tenantId") long tenantId, @Param("deleted") int deleted);
}
