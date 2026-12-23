package com.enterprise.platform.iam.security;

import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.exception.ErrorCode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Writes the common Result envelope for authenticated-but-forbidden requests (HTTP 403). */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

  private final JsonMapper jsonMapper;

  public RestAccessDeniedHandler(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  @Override
  public void handle(
      HttpServletRequest request,
      HttpServletResponse response,
      AccessDeniedException accessDeniedException)
      throws IOException, ServletException {
    response.setStatus(ErrorCode.FORBIDDEN.getHttpStatus());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    jsonMapper.writeValue(response.getOutputStream(), Result.error(ErrorCode.FORBIDDEN, "无访问权限"));
    response.getOutputStream().flush();
  }
}
