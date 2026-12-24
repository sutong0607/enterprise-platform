package com.enterprise.platform.crm.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CrmOpportunityMapper extends BaseMapper<CrmOpportunityEntity> {

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM crm_opportunity WHERE tenant_id = #{tenantId}"
          + " AND opportunity_no = #{opportunityNo}")
  long countByOpportunityNo(
      @Param("tenantId") long tenantId, @Param("opportunityNo") String opportunityNo);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM crm_opportunity WHERE tenant_id = #{tenantId}"
          + " AND opportunity_no = #{opportunityNo} AND id <> #{excludeId}")
  long countByOpportunityNoExcluding(
      @Param("tenantId") long tenantId,
      @Param("opportunityNo") String opportunityNo,
      @Param("excludeId") long excludeId);
}
