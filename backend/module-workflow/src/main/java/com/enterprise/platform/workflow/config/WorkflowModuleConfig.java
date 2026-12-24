package com.enterprise.platform.workflow.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers only the workflow mapper package; the module owns its own tables and mappers. */
@Configuration
@MapperScan("com.enterprise.platform.workflow.mapper")
public class WorkflowModuleConfig {}
