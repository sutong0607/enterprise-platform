package com.enterprise.platform.admin.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Async infrastructure for audit persistence. Audit tasks use virtual threads. */
@Configuration
public class AuditAsyncConfig {

  @Bean(name = "auditExecutor", destroyMethod = "close")
  public ExecutorService auditExecutor() {
    return Executors.newVirtualThreadPerTaskExecutor();
  }
}
