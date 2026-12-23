package com.enterprise.platform.iam.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Writes sys_login_log rows without letting a logging failure block login handling. */
@Service
public class LoginLogService {

  private static final Logger log = LoggerFactory.getLogger(LoginLogService.class);
  private static final String INSERT_SQL =
      "INSERT INTO sys_login_log "
          + "(id, tenant_id, user_id, username, login_type, success, ip, user_agent, message) "
          + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

  private final JdbcTemplate jdbcTemplate;

  public LoginLogService(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public void record(
      Long tenantId,
      Long userId,
      String username,
      boolean success,
      String message,
      String ip,
      String userAgent) {
    try {
      jdbcTemplate.update(
          INSERT_SQL,
          IdWorker.getId(),
          tenantId == null ? 0L : tenantId,
          userId == null ? 0L : userId,
          truncate(username, 64),
          "PASSWORD",
          success ? 1 : 0,
          truncate(ip, 64),
          truncate(userAgent, 512),
          truncate(message, 500));
    } catch (RuntimeException ex) {
      log.warn("Failed to write login log: {}", ex.toString());
    }
  }

  private String truncate(String value, int max) {
    if (value == null) {
      return null;
    }
    return value.length() <= max ? value : value.substring(0, max);
  }
}
