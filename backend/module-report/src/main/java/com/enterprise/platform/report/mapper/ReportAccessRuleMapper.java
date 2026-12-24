package com.enterprise.platform.report.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.report.entity.ReportAccessRuleEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportAccessRuleMapper extends BaseMapper<ReportAccessRuleEntity> {

  /** Rule replacement is physical because the unique key (tenant,dataset,role) covers all rows. */
  @InterceptorIgnore(tenantLine = "true")
  @Delete(
      "DELETE FROM report_access_rule WHERE tenant_id = #{tenantId} AND dataset_id = #{datasetId}")
  int deleteByDataset(@Param("tenantId") long tenantId, @Param("datasetId") long datasetId);
}
