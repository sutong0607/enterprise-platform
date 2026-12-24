package com.enterprise.platform.common.exception;

/** Business error codes shared by all modules. */
public enum ErrorCode {
  SUCCESS(0, 200, "成功"),
  PARAM_ERROR(400, 400, "参数错误"),
  UNAUTHORIZED(401, 401, "未认证或登录已过期"),
  FORBIDDEN(403, 403, "无访问权限"),
  NOT_FOUND(404, 404, "资源不存在"),
  METHOD_NOT_ALLOWED(405, 405, "请求方法不支持"),
  BUSINESS_ERROR(1000, 400, "业务处理失败"),
  TOO_MANY_REQUESTS(429, 429, "请求过于频繁"),
  SYSTEM_ERROR(500, 500, "系统内部错误");

  private final int code;
  private final int httpStatus;
  private final String message;

  ErrorCode(int code, int httpStatus, String message) {
    this.code = code;
    this.httpStatus = httpStatus;
    this.message = message;
  }

  public int getCode() {
    return code;
  }

  public int getHttpStatus() {
    return httpStatus;
  }

  public String getMessage() {
    return message;
  }
}
