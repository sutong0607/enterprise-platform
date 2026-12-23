package com.enterprise.platform.common.exception;

/** A caller is not authenticated. The authentication filter is added in Stage 3. */
public class UnauthenticatedException extends BusinessException {

  public UnauthenticatedException() {
    super(ErrorCode.UNAUTHORIZED);
  }

  public UnauthenticatedException(String message) {
    super(ErrorCode.UNAUTHORIZED, message);
  }
}
