package com.enterprise.platform.common.exception;

/** A caller is authenticated but not allowed to perform the operation. */
public class ForbiddenException extends BusinessException {

  public ForbiddenException() {
    super(ErrorCode.FORBIDDEN);
  }

  public ForbiddenException(String message) {
    super(ErrorCode.FORBIDDEN, message);
  }
}
