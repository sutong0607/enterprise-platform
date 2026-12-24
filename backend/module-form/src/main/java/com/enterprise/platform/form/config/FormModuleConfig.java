package com.enterprise.platform.form.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers only the form mapper package; the module owns its own tables and mappers. */
@Configuration
@MapperScan("com.enterprise.platform.form.mapper")
public class FormModuleConfig {}
