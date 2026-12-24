package com.enterprise.platform.kb.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers knowledge-base mappers. */
@Configuration
@MapperScan("com.enterprise.platform.kb.mapper")
public class KbModuleConfig {}
