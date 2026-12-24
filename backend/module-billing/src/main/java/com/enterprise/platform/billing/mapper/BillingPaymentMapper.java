package com.enterprise.platform.billing.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.billing.entity.BillingPaymentEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface BillingPaymentMapper extends BaseMapper<BillingPaymentEntity> {

  /**
   * Public payment callbacks carry only payment_no; this lookup resolves the owning tenant before
   * any tenant-scoped operation. It never returns business data other than the tenant id.
   */
  @InterceptorIgnore(tenantLine = "true")
  @Select(
      "SELECT tenant_id FROM billing_payment WHERE payment_no = #{paymentNo} AND deleted = 0 "
          + "LIMIT 1")
  Long findTenantIdByPaymentNo(@Param("paymentNo") String paymentNo);
}
