package com.enterprise.platform.common.web;

import org.slf4j.MDC;

/** Trace id constants and MDC helpers shared by HTTP filters and audit logging. */
public final class TraceContext {

  public static final String MDC_KEY = "traceId";
  public static final String HEADER_NAME = "X-Trace-Id";

  private TraceContext() {}

  public static String currentTraceId() {
    String traceId = MDC.get(MDC_KEY);
    return traceId == null ? "" : traceId;
  }

  public static void put(String traceId) {
    MDC.put(MDC_KEY, traceId);
  }

  public static void clear() {
    MDC.remove(MDC_KEY);
  }
}
