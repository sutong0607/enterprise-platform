package com.enterprise.platform.common.audit;

import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.CurrentUserProvider;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.common.web.TraceContext;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindingResult;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Records audited controller calls asynchronously.
 *
 * <p>The method's result/exception is never changed by audit handling. The request thread captures
 * a {@link TenantContext.Snapshot} before submitting, and the task restores it explicitly on the
 * executor thread; ThreadLocal inheritance is never relied upon.
 */
@Aspect
@Component
public class AuditLogAspect {

  private static final Logger log = LoggerFactory.getLogger(AuditLogAspect.class);
  private static final int MAX_PARAMS_LENGTH = 4000;
  private static final int MAX_ERROR_LENGTH = 1000;

  private final AuditLogRecorder auditLogRecorder;
  private final CurrentUserProvider currentUserProvider;
  private final JsonMapper jsonMapper;
  private final Executor auditExecutor;

  public AuditLogAspect(
      AuditLogRecorder auditLogRecorder,
      CurrentUserProvider currentUserProvider,
      JsonMapper jsonMapper,
      @Qualifier("auditExecutor") Executor auditExecutor) {
    this.auditLogRecorder = auditLogRecorder;
    this.currentUserProvider = currentUserProvider;
    this.jsonMapper = jsonMapper;
    this.auditExecutor = auditExecutor;
  }

  @Around("@annotation(auditLog)")
  public Object around(ProceedingJoinPoint joinPoint, AuditLog auditLog) throws Throwable {
    long startNanos = System.nanoTime();
    String traceId = TraceContext.currentTraceId();
    HttpServletRequest request = currentRequest();
    CurrentUser currentUser = TenantContext.get();
    if (currentUser == null) {
      currentUser = currentUserProvider.getCurrentUser();
    }
    TenantContext.Snapshot snapshot = TenantContext.capture();
    if (snapshot.currentUser() == null && currentUser != null) {
      snapshot = TenantContext.Snapshot.from(currentUser);
    }
    final CurrentUser userAtStart = currentUser;
    final HttpServletRequest requestAtStart = request;
    final TenantContext.Snapshot snapshotAtStart = snapshot;
    Throwable thrown = null;
    try {
      return joinPoint.proceed();
    } catch (Throwable ex) {
      thrown = ex;
      throw ex;
    } finally {
      try {
        AuditEvent event =
            buildEvent(
                joinPoint, auditLog, requestAtStart, userAtStart, traceId, thrown, startNanos);
        submit(event, snapshotAtStart);
      } catch (Throwable ex) {
        log.warn("Audit log capture failed and was ignored", ex);
      }
    }
  }

  private AuditEvent buildEvent(
      ProceedingJoinPoint joinPoint,
      AuditLog auditLog,
      HttpServletRequest request,
      CurrentUser currentUser,
      String traceId,
      Throwable thrown,
      long startNanos) {
    MethodSignature signature = (MethodSignature) joinPoint.getSignature();
    long tenantId = currentUser == null ? 0L : currentUser.tenantId();
    long userId = currentUser == null ? 0L : currentUser.userId();
    String username = currentUser == null ? "" : truncate(currentUser.username(), 64);
    String resource =
        auditLog.resource().isBlank()
            ? signature.getDeclaringType().getSimpleName()
            : auditLog.resource();
    String httpMethod = request == null ? null : request.getMethod();
    String requestUri = request == null ? null : truncate(request.getRequestURI(), 512);
    String requestParams = request == null ? null : serializedParams(joinPoint, request);
    String ip = request == null ? null : truncate(clientIp(request), 64);
    String userAgent = request == null ? null : truncate(request.getHeader("User-Agent"), 512);
    String errorMessage =
        thrown == null
            ? null
            : truncate(
                thrown.getMessage() == null
                    ? thrown.getClass().getSimpleName()
                    : thrown.getMessage(),
                MAX_ERROR_LENGTH);
    long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
    return new AuditEvent(
        tenantId,
        userId,
        username,
        traceId,
        auditLog.module(),
        resource,
        auditLog.action(),
        httpMethod,
        requestUri,
        requestParams,
        thrown == null,
        errorMessage,
        ip,
        userAgent,
        durationMs,
        LocalDateTime.now());
  }

  private String serializedParams(ProceedingJoinPoint joinPoint, HttpServletRequest request) {
    Map<String, Object> payload = new LinkedHashMap<>();
    Map<String, Object> query = new LinkedHashMap<>();
    for (Map.Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
      String[] values = entry.getValue();
      query.put(entry.getKey(), values.length == 1 ? values[0] : List.of(values));
    }
    if (!query.isEmpty()) {
      payload.put("query", query);
    }
    List<Object> args = new ArrayList<>();
    for (Object arg : joinPoint.getArgs()) {
      if (!isIgnoredArgument(arg)) {
        args.add(arg);
      }
    }
    if (!args.isEmpty()) {
      payload.put("args", args);
    }
    try {
      String raw = jsonMapper.writeValueAsString(payload);
      return truncate(SensitiveDataMasker.mask(raw), MAX_PARAMS_LENGTH);
    } catch (Exception ex) {
      log.warn("Could not serialize audit parameters", ex);
      return "{\"serializationError\":true}";
    }
  }

  private boolean isIgnoredArgument(Object arg) {
    return arg instanceof ServletRequest
        || arg instanceof ServletResponse
        || arg instanceof BindingResult
        || arg instanceof InputStream
        || arg instanceof OutputStream
        || arg instanceof MultipartFile;
  }

  private void submit(AuditEvent event, TenantContext.Snapshot snapshot) {
    try {
      auditExecutor.execute(() -> recordAsync(event, snapshot));
    } catch (RuntimeException ex) {
      log.warn("Audit task submission failed and was ignored", ex);
    }
  }

  private void recordAsync(AuditEvent event, TenantContext.Snapshot snapshot) {
    String previousTraceId = MDC.get(TraceContext.MDC_KEY);
    if (event.traceId() == null || event.traceId().isEmpty()) {
      TraceContext.clear();
    } else {
      TraceContext.put(event.traceId());
    }
    try {
      TenantContext.runWith(
          snapshot,
          () -> {
            try {
              auditLogRecorder.record(event);
            } catch (RuntimeException ex) {
              log.warn("Audit persistence failed and was ignored, traceId={}", event.traceId(), ex);
            }
          });
    } finally {
      if (previousTraceId == null) {
        TraceContext.clear();
      } else {
        TraceContext.put(previousTraceId);
      }
    }
  }

  private HttpServletRequest currentRequest() {
    if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
      return attrs.getRequest();
    }
    return null;
  }

  private String clientIp(HttpServletRequest request) {
    String forwarded = request.getHeader("X-Forwarded-For");
    if (forwarded != null && !forwarded.isBlank()) {
      return forwarded.split(",")[0].trim();
    }
    return request.getRemoteAddr();
  }

  private String truncate(String value, int max) {
    if (value == null) {
      return null;
    }
    return value.length() <= max ? value : value.substring(0, max);
  }
}
