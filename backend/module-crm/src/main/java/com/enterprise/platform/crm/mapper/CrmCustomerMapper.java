package com.enterprise.platform.crm.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CrmCustomerMapper extends BaseMapper<CrmCustomerEntity> {

  /** Uniqueness includes logically deleted rows because uk_customer_no covers the whole table. */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM crm_customer WHERE tenant_id = #{tenantId}"
          + " AND customer_no = #{customerNo}")
  long countByCustomerNo(@Param("tenantId") long tenantId, @Param("customerNo") String customerNo);

  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT COUNT(*) FROM crm_customer WHERE tenant_id = #{tenantId}"
          + " AND customer_no = #{customerNo} AND id <> #{excludeId}")
  long countByCustomerNoExcluding(
      @Param("tenantId") long tenantId,
      @Param("customerNo") String customerNo,
      @Param("excludeId") long excludeId);
}
