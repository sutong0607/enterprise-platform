package com.enterprise.platform.message.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.message.entity.SysNotificationPreferenceEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysNotificationPreferenceMapper
    extends BaseMapper<SysNotificationPreferenceEntity> {

  /** Looks up the preference row including soft-deleted ones (the unique key has no deleted). */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, user_id, notification_type, channel, enabled, created_by,"
          + " created_at, updated_by, updated_at, deleted, version"
          + " FROM sys_notification_preference WHERE tenant_id = #{tenantId}"
          + " AND user_id = #{userId} AND notification_type = #{notificationType}"
          + " AND channel = #{channel} LIMIT 1")
  SysNotificationPreferenceEntity findAny(
      @Param("tenantId") long tenantId,
      @Param("userId") long userId,
      @Param("notificationType") String notificationType,
      @Param("channel") String channel);

  @InterceptorIgnore(tenantLine = "true")
  @Update(
      "UPDATE sys_notification_preference SET enabled = #{enabled}, deleted = 0,"
          + " updated_by = #{userId}, updated_at = NOW(3), version = version + 1"
          + " WHERE id = #{id}")
  int revive(@Param("id") long id, @Param("enabled") int enabled, @Param("userId") long userId);
}
