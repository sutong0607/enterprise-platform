package com.enterprise.platform.admin.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Keeps the dev/test sys_config mapper registered alongside the IAM mapper scan. */
@Configuration
@MapperScan("com.enterprise.platform.admin.test")
public class AdminMapperConfig {}
