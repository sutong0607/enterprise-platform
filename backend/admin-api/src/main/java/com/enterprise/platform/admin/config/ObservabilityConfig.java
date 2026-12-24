package com.enterprise.platform.admin.config;

import com.enterprise.platform.admin.observability.SlowSqlMetricsInterceptor;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Stage 13 observability wiring: MyBatis slow-query meter plugin. */
@Configuration
public class ObservabilityConfig {

  @Bean
  public SlowSqlMetricsInterceptor slowSqlMetricsInterceptor(
      MeterRegistry registry,
      @Value("${platform.observability.slow-sql-threshold-ms:500}") long slowSqlThresholdMs) {
    return new SlowSqlMetricsInterceptor(registry, slowSqlThresholdMs);
  }
}
