package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.common.audit.AuditLogAspect;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import java.util.concurrent.RejectedExecutionException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AuditLogAspectIsolationTest {

  @AfterEach
  void clearContext() {
    TenantContext.clear();
  }

  @Test
  void recorderFailureDoesNotChangeTheMethodResult() throws Throwable {
    AuditLogAspect aspect =
        new AuditLogAspect(
            event -> {
              throw new IllegalStateException("audit store is down");
            },
            () -> new CurrentUser(1L, 1L, "admin"),
            null,
            Runnable::run);

    assertThat(aspect.around(joinPointReturning("ok"), annotation())).isEqualTo("ok");
  }

  @Test
  void executorRejectionDoesNotChangeTheMethodResult() throws Throwable {
    AuditLogAspect aspect =
        new AuditLogAspect(
            event -> {},
            () -> new CurrentUser(1L, 1L, "admin"),
            null,
            task -> {
              throw new RejectedExecutionException("executor is saturated");
            });

    assertThat(aspect.around(joinPointReturning("still-ok"), annotation())).isEqualTo("still-ok");
  }

  @AuditLog(module = "test", action = "aspect-isolation")
  private void annotatedMethod() {}

  private AuditLog annotation() throws NoSuchMethodException {
    return AuditLogAspectIsolationTest.class
        .getDeclaredMethod("annotatedMethod")
        .getAnnotation(AuditLog.class);
  }

  private ProceedingJoinPoint joinPointReturning(Object result) throws Throwable {
    ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
    MethodSignature signature = mock(MethodSignature.class);
    when(joinPoint.getSignature()).thenReturn(signature);
    when(signature.getDeclaringType()).thenReturn(AuditLogAspectIsolationTest.class);
    when(joinPoint.getArgs()).thenReturn(new Object[0]);
    when(joinPoint.proceed()).thenReturn(result);
    return joinPoint;
  }
}
