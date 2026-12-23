package com.enterprise.platform.common.audit;

/** Persists one prepared audit event. Implementations may run on an async thread. */
@FunctionalInterface
public interface AuditLogRecorder {

  void record(AuditEvent event);
}
