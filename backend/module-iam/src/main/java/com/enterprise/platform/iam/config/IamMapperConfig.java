package com.enterprise.platform.iam.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers only the IAM mapper package; business modules own their own mapper scanning. */
@Configuration
@MapperScan({
  "com.enterprise.platform.iam.mapper",
  "com.enterprise.platform.iam.rbac.mapper",
  "com.enterprise.platform.iam.admin.mapper",
  "com.enterprise.platform.iam.datascope"
})
public class IamMapperConfig {}
