package com.enterprise.platform.iam.datascope;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Resolves the effective scope for an annotated service method and restores the prior context. */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class DataScopeAspect {

  private final DataScopeResolver resolver;

  public DataScopeAspect(DataScopeResolver resolver) {
    this.resolver = resolver;
  }

  @Around("@annotation(dataScope)")
  public Object around(ProceedingJoinPoint joinPoint, DataScope dataScope) throws Throwable {
    ResolvedDataScope previous = DataScopeContext.get();
    DataScopeContext.set(resolver.current());
    try {
      return joinPoint.proceed();
    } finally {
      if (previous == null) {
        DataScopeContext.clear();
      } else {
        DataScopeContext.set(previous);
      }
    }
  }
}
