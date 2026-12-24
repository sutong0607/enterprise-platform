package com.enterprise.platform.admin.observability;

import com.enterprise.platform.common.web.TraceContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Properties;
import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stage 13 slow SQL detector: times MyBatis statement execution, increments {@code
 * platform.db.slow_queries} and logs a warning (with the request traceId) when a statement runs at
 * or above the configured threshold. Registered as a MyBatis plugin by the starter.
 */
@Intercepts({
  @Signature(
      type = Executor.class,
      method = "query",
      args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
  @Signature(
      type = Executor.class,
      method = "query",
      args = {
        MappedStatement.class,
        Object.class,
        RowBounds.class,
        ResultHandler.class,
        CacheKey.class,
        BoundSql.class
      }),
  @Signature(
      type = Executor.class,
      method = "update",
      args = {MappedStatement.class, Object.class})
})
public class SlowSqlMetricsInterceptor implements Interceptor {

  private static final Logger log = LoggerFactory.getLogger(SlowSqlMetricsInterceptor.class);

  private final Counter slowQueries;
  private final long thresholdMs;

  public SlowSqlMetricsInterceptor(MeterRegistry registry, long thresholdMs) {
    this.thresholdMs = Math.max(1L, thresholdMs);
    this.slowQueries =
        Counter.builder("platform.db.slow_queries")
            .description("MyBatis statements whose execution time reached the slow SQL threshold")
            .register(registry);
  }

  @Override
  public Object intercept(Invocation invocation) throws Throwable {
    long start = System.nanoTime();
    try {
      return invocation.proceed();
    } finally {
      long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
      if (elapsedMs >= thresholdMs) {
        slowQueries.increment();
        String statement = "unknown";
        Object target = invocation.getArgs().length > 0 ? invocation.getArgs()[0] : null;
        if (target instanceof MappedStatement mapped) {
          statement = mapped.getId();
        }
        log.warn(
            "slow sql detected elapsedMs={} thresholdMs={} statement={} traceId={}",
            elapsedMs,
            thresholdMs,
            statement,
            TraceContext.currentTraceId());
      }
    }
  }

  @Override
  public Object plugin(Object target) {
    return target instanceof Executor ? Plugin.wrap(target, this) : target;
  }

  @Override
  public void setProperties(Properties properties) {
    // configuration comes from Spring properties, not mybatis config XML
  }
}
