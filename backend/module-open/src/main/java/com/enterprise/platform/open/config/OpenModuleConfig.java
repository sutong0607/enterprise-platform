package com.enterprise.platform.open.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Registers open-platform mappers/properties and the webhook retry scheduler. */
@Configuration
@EnableScheduling
@MapperScan("com.enterprise.platform.open.mapper")
@EnableConfigurationProperties(OpenProperties.class)
public class OpenModuleConfig {}
