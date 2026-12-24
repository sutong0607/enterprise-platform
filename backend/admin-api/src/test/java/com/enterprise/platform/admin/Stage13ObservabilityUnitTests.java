package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.enterprise.platform.admin.observability.PlatformMetrics;
import com.enterprise.platform.admin.observability.SlowSqlMetricsInterceptor;
import com.enterprise.platform.common.web.TraceContext;
import com.enterprise.platform.common.web.TraceIdFilter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Stage 13 observability unit tests: trace propagation, slow SQL meter, operational gauges. */
class Stage13ObservabilityUnitTests {

  @AfterEach
  void clearMdc() {
    TraceContext.clear();
  }

  @Test
  void traceIdAcceptsSafeHeaderAndW3cTraceparentOtherwiseGenerates() throws Exception {
    TraceIdFilter filter = new TraceIdFilter();

    MockHttpServletRequest safe = new MockHttpServletRequest("GET", "/test");
    safe.addHeader("X-Trace-Id", "stage13-trace-01");
    MockHttpServletResponse safeResponse = new MockHttpServletResponse();
    AtomicReference<String> captured = new AtomicReference<>();
    FilterChain capture = (request, response) -> captured.set(TraceContext.currentTraceId());
    filter.doFilter(safe, safeResponse, capture);
    assertThat(safeResponse.getHeader("X-Trace-Id")).isEqualTo("stage13-trace-01");
    assertThat(captured.get()).isEqualTo("stage13-trace-01");
    assertThat(TraceContext.currentTraceId()).isEmpty();

    MockHttpServletRequest parent = new MockHttpServletRequest("GET", "/test");
    parent.addHeader("traceparent", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01");
    MockHttpServletResponse parentResponse = new MockHttpServletResponse();
    filter.doFilter(
        parent, parentResponse, (request, response) -> captured.set(TraceContext.currentTraceId()));
    assertThat(parentResponse.getHeader("X-Trace-Id"))
        .isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
    assertThat(captured.get()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");

    MockHttpServletRequest bad = new MockHttpServletRequest("GET", "/test");
    bad.addHeader("X-Trace-Id", "bad id!");
    bad.addHeader("traceparent", "00-00000000000000000000000000000000-00f067aa0ba902b7-01");
    MockHttpServletResponse badResponse = new MockHttpServletResponse();
    filter.doFilter(bad, badResponse, capture);
    String generated = badResponse.getHeader("X-Trace-Id");
    assertThat(generated)
        .hasSize(32)
        .matches("[0-9a-f]{32}")
        .isNotEqualTo("00000000000000000000000000000000");
    assertThat(captured.get()).isEqualTo(generated);
  }

  @Test
  void platformMetricsExposeSchedulerAndCallbackGaugesFromDatabase() {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForObject(anyString(), eq(Number.class))).thenReturn(2);
    new PlatformMetrics(jdbc, registry);

    for (String name :
        new String[] {
          "platform.jobs.enabled",
          "platform.jobs.backlog",
          "platform.jobs.failures.recent",
          "platform.billing.callback.failures"
        }) {
      Gauge gauge = registry.find(name).gauge();
      assertThat(gauge).as("gauge " + name).isNotNull();
      assertThat(gauge.value()).as("gauge value " + name).isEqualTo(2.0);
    }

    JdbcTemplate broken = mock(JdbcTemplate.class);
    when(broken.queryForObject(anyString(), eq(Number.class)))
        .thenThrow(new RuntimeException("db down"));
    SimpleMeterRegistry fallbackRegistry = new SimpleMeterRegistry();
    new PlatformMetrics(broken, fallbackRegistry);
    assertThat(fallbackRegistry.find("platform.jobs.enabled").gauge().value()).isEqualTo(0.0);
  }

  @Test
  void slowSqlInterceptorIncrementsCounterForSlowInvocation() throws Throwable {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    SlowSqlMetricsInterceptor interceptor = new SlowSqlMetricsInterceptor(registry, 1);
    Executor executor = mock(Executor.class);
    when(executor.query(any(), any(), any(), any()))
        .thenAnswer(
            invocation -> {
              Thread.sleep(5);
              return null;
            });
    Method slow =
        Executor.class.getMethod(
            "query", MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class);
    Object result =
        interceptor.intercept(
            new Invocation(executor, slow, new Object[] {null, null, null, null}));
    assertThat(result).isNull();
    assertThat(registry.find("platform.db.slow_queries").counter().count()).isEqualTo(1.0);

    // A fast statement under a high threshold must not increment the counter.
    SimpleMeterRegistry fastRegistry = new SimpleMeterRegistry();
    SlowSqlMetricsInterceptor highThreshold = new SlowSqlMetricsInterceptor(fastRegistry, 5000);
    highThreshold.intercept(new Invocation(executor, slow, new Object[] {null, null, null, null}));
    assertThat(fastRegistry.find("platform.db.slow_queries").counter().count()).isEqualTo(0.0);
  }
}
