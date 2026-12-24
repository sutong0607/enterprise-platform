package com.enterprise.platform.billing.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers billing mappers and billing configuration properties. */
@Configuration
@MapperScan("com.enterprise.platform.billing.mapper")
@EnableConfigurationProperties(BillingProperties.class)
public class BillingModuleConfig {}
