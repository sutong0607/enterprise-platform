package com.enterprise.platform.message.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.message.entity.SysJobEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysJobMapper extends BaseMapper<SysJobEntity> {

  /** Cross-tenant scheduler scan; callers switch TenantContext per job before executing. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, job_name, job_group, invoke_target, cron_expression, misfire_policy,"
          + " concurrent_flag, status, next_run_at, last_run_at, retry_count,"
          + " retry_interval_seconds, remark, created_by, created_at, updated_by, updated_at,"
          + " deleted, version FROM sys_job WHERE status = 1 AND deleted = 0"
          + " AND next_run_at IS NOT NULL AND next_run_at <= #{now}"
          + " ORDER BY next_run_at LIMIT 20")
  List<SysJobEntity> selectDueJobs(@Param("now") LocalDateTime now);

  /** Enabled jobs without a next run time (seed rows / rows created before the scheduler). */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT id, tenant_id, job_name, job_group, invoke_target, cron_expression, misfire_policy,"
          + " concurrent_flag, status, next_run_at, last_run_at, retry_count,"
          + " retry_interval_seconds, remark, created_by, created_at, updated_by, updated_at,"
          + " deleted, version FROM sys_job WHERE status = 1 AND deleted = 0"
          + " AND next_run_at IS NULL")
  List<SysJobEntity> selectEnabledJobsMissingNextRun();
}
