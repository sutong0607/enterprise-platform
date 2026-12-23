package com.enterprise.platform.common.api;

import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.web.TraceContext;

/** Unified API response envelope. */
public record Result<T>(int code, String message, T data, String traceId) {

  public static <T> Result<T> success(T data) {
    return new Result<>(
        ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getMessage(), data, currentTraceId());
  }

  public static <T> Result<T> success() {
    return success(null);
  }

  public static <T> Result<T> error(ErrorCode errorCode) {
    return error(errorCode, errorCode.getMessage(), null);
  }

  public static <T> Result<T> error(ErrorCode errorCode, String message) {
    return error(errorCode, message, null);
  }

  public static <T> Result<T> error(ErrorCode errorCode, String message, T data) {
    return new Result<>(
        errorCode.getCode(),
        message == null ? errorCode.getMessage() : message,
        data,
        currentTraceId());
  }

  private static String currentTraceId() {
    return TraceContext.currentTraceId();
  }
}
