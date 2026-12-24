package com.enterprise.platform.billing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.billing.entity.BillingPaymentCallbackLogEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BillingPaymentCallbackLogMapper
    extends BaseMapper<BillingPaymentCallbackLogEntity> {}
