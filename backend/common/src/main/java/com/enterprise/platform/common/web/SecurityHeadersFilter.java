package com.enterprise.platform.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Stage 14 defense-in-depth response headers for every backend response (the Nginx edge sends its
 * own richer headers for HTML/static content). HSTS is only emitted for HTTPS requests (direct TLS
 * or when the TLS-terminating proxy sets X-Forwarded-Proto: https).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class SecurityHeadersFilter extends OncePerRequestFilter {

  private static final String CSP =
      "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    response.setHeader("X-Content-Type-Options", "nosniff");
    response.setHeader("X-Frame-Options", "DENY");
    response.setHeader("Referrer-Policy", "no-referrer");
    response.setHeader("Permissions-Policy", "geolocation=(), microphone=(), camera=()");
    response.setHeader("Content-Security-Policy", CSP);
    String forwardedProto = request.getHeader("X-Forwarded-Proto");
    if (request.isSecure() || "https".equalsIgnoreCase(forwardedProto)) {
      response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
    }
    filterChain.doFilter(request, response);
  }
}
