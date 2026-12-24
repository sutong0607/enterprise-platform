package com.enterprise.platform.report.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers report mappers and properties. */
@Configuration
@MapperScan("com.enterprise.platform.report.mapper")
@EnableConfigurationProperties(ReportProperties.class)
public class ReportModuleConfig {}
