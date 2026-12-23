package com.enterprise.platform.common.exception;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.web.TraceContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Converts expected and unexpected failures to the common {@link Result} envelope. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<Result<Void>> handleBusiness(BusinessException ex) {
    return error(ex.getErrorCode(), ex.getMessage(), null);
  }

  @ExceptionHandler(UnauthenticatedException.class)
  public ResponseEntity<Result<Void>> handleUnauthenticated(UnauthenticatedException ex) {
    return error(ErrorCode.UNAUTHORIZED, ex.getMessage(), null);
  }

  @ExceptionHandler(ForbiddenException.class)
  public ResponseEntity<Result<Void>> handleForbidden(ForbiddenException ex) {
    return error(ErrorCode.FORBIDDEN, ex.getMessage(), null);
  }

  @ExceptionHandler(AuthenticationException.class)
  public ResponseEntity<Result<Void>> handleAuthentication(AuthenticationException ex) {
    return error(ErrorCode.UNAUTHORIZED, "未认证或登录已过期", null);
  }

  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<Result<Void>> handleAccessDenied(AccessDeniedException ex) {
    return error(ErrorCode.FORBIDDEN, "无访问权限", null);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<Result<Map<String, String>>> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex) {
    return validationError(
        ex.getBindingResult().getFieldErrors(), ex.getBindingResult().getGlobalErrors());
  }

  @ExceptionHandler(BindException.class)
  public ResponseEntity<Result<Map<String, String>>> handleBind(BindException ex) {
    return validationError(
        ex.getBindingResult().getFieldErrors(), ex.getBindingResult().getGlobalErrors());
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<Result<Map<String, String>>> handleConstraintViolation(
      ConstraintViolationException ex) {
    Map<String, String> errors = new LinkedHashMap<>();
    for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
      errors.putIfAbsent(violation.getPropertyPath().toString(), violation.getMessage());
    }
    return invalidParameters(errors);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<Result<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
    return error(ErrorCode.PARAM_ERROR, "请求体格式错误", null);
  }

  @ExceptionHandler({
    MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class
  })
  public ResponseEntity<Result<Void>> handleParameterError(Exception ex) {
    return error(ErrorCode.PARAM_ERROR, "请求参数错误", null);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<Result<Void>> handleMethodNotAllowed(
      HttpRequestMethodNotSupportedException ex) {
    return error(ErrorCode.METHOD_NOT_ALLOWED, ErrorCode.METHOD_NOT_ALLOWED.getMessage(), null);
  }

  @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
  public ResponseEntity<Result<Void>> handleNotFound(Exception ex) {
    return error(ErrorCode.NOT_FOUND, "接口不存在", null);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<Result<Void>> handleUnknown(Exception ex) {
    log.error("Unhandled server exception, traceId={}", TraceContext.currentTraceId(), ex);
    return error(ErrorCode.SYSTEM_ERROR, ErrorCode.SYSTEM_ERROR.getMessage(), null);
  }

  private ResponseEntity<Result<Map<String, String>>> validationError(
      java.util.List<FieldError> fieldErrors, java.util.List<ObjectError> globalErrors) {
    Map<String, String> errors = new LinkedHashMap<>();
    for (FieldError fieldError : fieldErrors) {
      errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
    }
    for (ObjectError globalError : globalErrors) {
      errors.putIfAbsent("_global", globalError.getDefaultMessage());
    }
    return invalidParameters(errors);
  }

  private ResponseEntity<Result<Map<String, String>>> invalidParameters(
      Map<String, String> errors) {
    StringJoiner message = new StringJoiner("; ");
    errors.forEach((field, reason) -> message.add(field + ": " + reason));
    return ResponseEntity.badRequest()
        .body(Result.error(ErrorCode.PARAM_ERROR, message.toString(), errors));
  }

  private ResponseEntity<Result<Void>> error(ErrorCode errorCode, String message, Void data) {
    return ResponseEntity.status(errorCode.getHttpStatus())
        .body(Result.error(errorCode, message, data));
  }
}
