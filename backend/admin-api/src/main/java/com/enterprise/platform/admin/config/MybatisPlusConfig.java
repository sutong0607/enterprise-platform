package com.enterprise.platform.admin.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.enterprise.platform.common.mybatis.PlatformTenantLineHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** MyBatis-Plus infrastructure plugins: tenant isolation, pagination and optimistic locking. */
@Configuration
public class MybatisPlusConfig {

  private final PlatformTenantLineHandler tenantLineHandler;

  public MybatisPlusConfig(PlatformTenantLineHandler tenantLineHandler) {
    this.tenantLineHandler = tenantLineHandler;
  }

  @Bean
  public MybatisPlusInterceptor mybatisPlusInterceptor() {
    MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
    // Order matters: tenant rewriting first, then pagination and optimistic locking.
    interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(tenantLineHandler));
    PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.MYSQL);
    pagination.setMaxLimit(500L);
    interceptor.addInnerInterceptor(pagination);
    interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
    return interceptor;
  }
}
