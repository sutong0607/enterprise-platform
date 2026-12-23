package com.enterprise.platform.common.exception;

import java.util.Objects;

/** Expected business failure carrying a stable error code. */
public class BusinessException extends RuntimeException {

  private final ErrorCode errorCode;

  public BusinessException(ErrorCode errorCode) {
    this(errorCode, null);
  }

  public BusinessException(ErrorCode errorCode, String message) {
    super(message == null ? Objects.requireNonNull(errorCode).getMessage() : message);
    this.errorCode = errorCode;
  }

  public ErrorCode getErrorCode() {
    return errorCode;
  }
}
