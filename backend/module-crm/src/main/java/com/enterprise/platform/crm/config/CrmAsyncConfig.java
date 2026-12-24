package com.enterprise.platform.crm.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Virtual-thread executor for CRM import/export jobs (tenant context is captured explicitly). */
@Configuration
public class CrmAsyncConfig {

  @Bean(name = "crmJobExecutor", destroyMethod = "shutdown")
  public ExecutorService crmJobExecutor() {
    return Executors.newVirtualThreadPerTaskExecutor();
  }
}
