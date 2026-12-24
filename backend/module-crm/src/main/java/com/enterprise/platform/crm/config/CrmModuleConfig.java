package com.enterprise.platform.crm.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers CRM module mappers with MyBatis-Plus. */
@Configuration
@MapperScan("com.enterprise.platform.crm.mapper")
public class CrmModuleConfig {}
