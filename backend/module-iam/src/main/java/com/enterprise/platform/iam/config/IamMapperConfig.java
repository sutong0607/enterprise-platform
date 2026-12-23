package com.enterprise.platform.iam.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers only the IAM mapper package; business modules own their own mapper scanning. */
@Configuration
@MapperScan("com.enterprise.platform.iam.mapper")
public class IamMapperConfig {}
