package com.enterprise.platform.common.tenant;

import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * Request-scoped tenant/user context.
 *
 * <p>The value is stored in a plain ThreadLocal and is never inherited by child threads. For async
 * tasks capture a {@link Snapshot} on the submitting thread and call {@link #runWith}, {@link
 * #callWith} or {@link #wrap} explicitly.
 */
public final class TenantContext {

  private static final ThreadLocal<CurrentUser> CURRENT_USER = new ThreadLocal<>();

  private TenantContext() {}

  public static CurrentUser get() {
    return CURRENT_USER.get();
  }

  public static Long getTenantId() {
    CurrentUser user = CURRENT_USER.get();
    return user == null ? null : user.tenantId();
  }

  public static Long getUserId() {
    CurrentUser user = CURRENT_USER.get();
    return user == null ? null : user.userId();
  }

  public static void set(CurrentUser user) {
    if (user == null) {
      clear();
    } else {
      CURRENT_USER.set(user);
    }
  }

  public static void clear() {
    CURRENT_USER.remove();
  }

  public static Snapshot capture() {
    return new Snapshot(CURRENT_USER.get());
  }

  public static void runWith(Snapshot snapshot, Runnable task) {
    Objects.requireNonNull(snapshot, "snapshot");
    Objects.requireNonNull(task, "task");
    CurrentUser previous = CURRENT_USER.get();
    install(snapshot.currentUser());
    try {
      task.run();
    } finally {
      restore(previous);
    }
  }

  public static <T> T callWith(Snapshot snapshot, Callable<T> task) throws Exception {
    Objects.requireNonNull(snapshot, "snapshot");
    Objects.requireNonNull(task, "task");
    CurrentUser previous = CURRENT_USER.get();
    install(snapshot.currentUser());
    try {
      return task.call();
    } finally {
      restore(previous);
    }
  }

  public static Runnable wrap(Runnable task) {
    return wrap(capture(), task);
  }

  public static Runnable wrap(Snapshot snapshot, Runnable task) {
    Objects.requireNonNull(snapshot, "snapshot");
    Objects.requireNonNull(task, "task");
    return () -> runWith(snapshot, task);
  }

  public static <T> Callable<T> wrap(Callable<T> task) {
    return wrap(capture(), task);
  }

  public static <T> Callable<T> wrap(Snapshot snapshot, Callable<T> task) {
    Objects.requireNonNull(snapshot, "snapshot");
    Objects.requireNonNull(task, "task");
    return () -> callWith(snapshot, task);
  }

  private static void install(CurrentUser user) {
    if (user == null) {
      CURRENT_USER.remove();
    } else {
      CURRENT_USER.set(user);
    }
  }

  private static void restore(CurrentUser previous) {
    install(previous);
  }

  /** Immutable context snapshot captured before handing work to another thread. */
  public record Snapshot(CurrentUser currentUser) {

    public static Snapshot from(CurrentUser currentUser) {
      return new Snapshot(currentUser);
    }
  }
}
