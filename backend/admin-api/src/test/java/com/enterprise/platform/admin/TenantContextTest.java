package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TenantContextTest {

  @AfterEach
  void clearContext() {
    TenantContext.clear();
  }

  @Test
  void plainThreadLocalIsNotInheritedByVirtualThreadsButSnapshotIsExplicit() throws Exception {
    CurrentUser user = new CurrentUser(7L, 3L, "tester");
    TenantContext.set(user);

    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      assertThat(executor.submit(TenantContext::get).get(5, TimeUnit.SECONDS)).isNull();

      Callable<CurrentUser> wrapped = TenantContext.wrap(() -> TenantContext.get());
      assertThat(executor.submit(wrapped).get(5, TimeUnit.SECONDS)).isEqualTo(user);

      TenantContext.Snapshot snapshot = TenantContext.capture();
      Long tenantId =
          executor
              .submit(() -> TenantContext.callWith(snapshot, TenantContext::getTenantId))
              .get(5, TimeUnit.SECONDS);
      assertThat(tenantId).isEqualTo(3L);
    }

    assertThat(TenantContext.getTenantId()).isEqualTo(3L);
  }

  @Test
  void runWithRestoresPreviousContext() {
    TenantContext.set(new CurrentUser(7L, 3L, "tester"));
    TenantContext.Snapshot snapshot = TenantContext.Snapshot.from(new CurrentUser(9L, 9L, "other"));

    TenantContext.runWith(snapshot, () -> assertThat(TenantContext.getTenantId()).isEqualTo(9L));

    assertThat(TenantContext.getTenantId()).isEqualTo(3L);
  }
}
