package com.enterprise.platform.iam.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.iam.admin.dto.LogDtos.LoginLogView;
import com.enterprise.platform.iam.admin.entity.SysLoginLogEntity;
import com.enterprise.platform.iam.admin.mapper.SysLoginLogMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Read-only, tenant-bound login log query: filters, paging and whitelisted sorting. */
@Service
public class LoginLogQueryService {

  private static final Map<String, String> SORTS =
      Map.of(
          "createdAt", "created_at",
          "id", "id",
          "username", "username",
          "userId", "user_id",
          "success", "success");

  /** Hard upper bound for one synchronous export; callers narrow filters for larger data sets. */
  public static final int MAX_EXPORT_ROWS = 50000;

  private final SysLoginLogMapper loginLogMapper;

  public LoginLogQueryService(SysLoginLogMapper loginLogMapper) {
    this.loginLogMapper = loginLogMapper;
  }

  public PageResult<LoginLogView> list(
      long page,
      long size,
      String username,
      Long userId,
      Integer success,
      String loginType,
      String startTime,
      String endTime,
      String sortBy,
      String sortOrder) {
    QueryWrapper<SysLoginLogEntity> wrapper =
        buildWrapper(username, userId, success, loginType, startTime, endTime, sortBy, sortOrder);
    Page<SysLoginLogEntity> query =
        new Page<>(AdminQuerySupport.pageValue(page), AdminQuerySupport.sizeValue(size));
    Page<SysLoginLogEntity> result = loginLogMapper.selectPage(query, wrapper);
    List<LoginLogView> views = result.getRecords().stream().map(this::toView).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  /** Rows for the streaming Excel export, capped at {@value #MAX_EXPORT_ROWS} ordered rows. */
  public List<LoginLogView> exportList(
      String username,
      Long userId,
      Integer success,
      String loginType,
      String startTime,
      String endTime,
      String sortBy,
      String sortOrder) {
    QueryWrapper<SysLoginLogEntity> wrapper =
        buildWrapper(username, userId, success, loginType, startTime, endTime, sortBy, sortOrder);
    wrapper.last("LIMIT " + MAX_EXPORT_ROWS);
    return loginLogMapper.selectList(wrapper).stream().map(this::toView).toList();
  }

  private QueryWrapper<SysLoginLogEntity> buildWrapper(
      String username,
      Long userId,
      Integer success,
      String loginType,
      String startTime,
      String endTime,
      String sortBy,
      String sortOrder) {
    long tenantId = AdminQuerySupport.tenantId();
    QueryWrapper<SysLoginLogEntity> wrapper =
        new QueryWrapper<SysLoginLogEntity>().eq("tenant_id", tenantId);
    String usernameFilter = AdminQuerySupport.trimToNull(username);
    if (usernameFilter != null) {
      wrapper.like("username", usernameFilter);
    }
    if (userId != null) {
      wrapper.eq("user_id", userId);
    }
    if (success != null) {
      wrapper.eq("success", success);
    }
    String loginTypeFilter = AdminQuerySupport.trimToNull(loginType);
    if (loginTypeFilter != null) {
      wrapper.eq("login_type", loginTypeFilter);
    }
    LocalDateTime start = AdminQuerySupport.parseTime(startTime, "startTime");
    LocalDateTime end = AdminQuerySupport.parseTime(endTime, "endTime");
    if (start != null) {
      wrapper.ge("created_at", start);
    }
    if (end != null) {
      wrapper.le("created_at", end);
    }
    AdminQuerySupport.applyOrder(wrapper, sortBy, sortOrder, SORTS, "created_at", false);
    wrapper.orderByDesc("id");
    return wrapper;
  }

  private LoginLogView toView(SysLoginLogEntity entity) {
    return new LoginLogView(
        entity.getId(),
        entity.getUserId(),
        entity.getUsername(),
        entity.getLoginType(),
        entity.getSuccess(),
        entity.getIp(),
        entity.getUserAgent(),
        entity.getMessage(),
        entity.getCreatedAt());
  }
}
