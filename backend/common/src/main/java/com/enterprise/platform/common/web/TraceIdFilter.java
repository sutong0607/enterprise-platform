package com.enterprise.platform.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Generates or accepts a safe trace id, puts it into MDC and echoes it in the response header. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TraceIdFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(TraceIdFilter.class);
  private static final Pattern SAFE_TRACE_ID = Pattern.compile("[A-Za-z0-9_-]{8,64}");

  /** W3C trace-context: version-traceid-parentid-flags, trace id = 32 lowercase hex. */
  private static final Pattern TRACEPARENT =
      Pattern.compile("^[0-9a-f]{2}-([0-9a-f]{32})-[0-9a-f]{16}-[0-9a-f]{2}$");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String traceId =
        resolveTraceId(
            request.getHeader(TraceContext.HEADER_NAME), request.getHeader("traceparent"));
    String previous = MDC.get(TraceContext.MDC_KEY);
    TraceContext.put(traceId);
    response.setHeader(TraceContext.HEADER_NAME, traceId);
    try {
      filterChain.doFilter(request, response);
    } finally {
      log.debug(
          "request completed traceId={} method={} uri={} status={}",
          traceId,
          request.getMethod(),
          request.getRequestURI(),
          response.getStatus());
      restoreTraceId(previous);
    }
  }

  private String resolveTraceId(String requested, String traceparent) {
    if (requested != null && SAFE_TRACE_ID.matcher(requested).matches()) {
      return requested;
    }
    if (traceparent != null) {
      var matcher = TRACEPARENT.matcher(traceparent);
      if (matcher.matches() && !matcher.group(1).equals("0".repeat(32))) {
        return matcher.group(1);
      }
    }
    return UUID.randomUUID().toString().replace("-", "");
  }

  private void restoreTraceId(String previous) {
    if (previous == null) {
      TraceContext.clear();
    } else {
      TraceContext.put(previous);
    }
  }
}
