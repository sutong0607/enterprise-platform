package com.enterprise.platform.message.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers message-module mappers and properties. */
@Configuration
@MapperScan("com.enterprise.platform.message.mapper")
@EnableConfigurationProperties(MessageProperties.class)
public class MessageModuleConfig {}
