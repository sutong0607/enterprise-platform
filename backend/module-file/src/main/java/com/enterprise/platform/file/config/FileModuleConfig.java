package com.enterprise.platform.file.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers the file module's mapper package and its configuration properties. */
@Configuration
@MapperScan("com.enterprise.platform.file.mapper")
@EnableConfigurationProperties(FileProperties.class)
public class FileModuleConfig {}
