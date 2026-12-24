package com.enterprise.platform.message.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.message.entity.SysNotificationTemplateEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysNotificationTemplateMapper extends BaseMapper<SysNotificationTemplateEntity> {

  /** Counts rows including soft-deleted ones because the unique key does not include deleted. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM sys_notification_template WHERE tenant_id = #{tenantId}"
          + " AND template_code = #{code} AND id <> #{excludeId}")
  long countAnyByCode(
      @Param("tenantId") long tenantId,
      @Param("code") String code,
      @Param("excludeId") long excludeId);
}
