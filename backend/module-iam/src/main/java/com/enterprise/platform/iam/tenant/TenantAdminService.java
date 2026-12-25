package com.enterprise.platform.iam.tenant;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.service.PermissionService;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.CreateRequest;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.StatusRequest;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.TenantView;
import com.enterprise.platform.iam.tenant.TenantAdminDtos.UpdateRequest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stage 15-2 platform tenant management. Tenants live in the shared platform tenant, so these
 * queries use JdbcTemplate with an explicit host-tenant scope and never rely on the tenant line
 * interceptor. Every method additionally requires the built-in SUPER_ADMIN role in tenant 1
 * (permission codes alone are not sufficient for platform-level tenant operations).
 */
@Service
public class TenantAdminService {

  private static final long PLATFORM_TENANT_ID = 1L;
  private static final String DEFAULT_PACKAGE = "STANDARD";
  private static final String TENANT_ADMIN_ROLE = "TENANT_ADMIN";
  private static final DateTimeFormatter EXPIRE_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private static final String VIEW_SELECT =
      "SELECT t.id, t.tenant_code, t.tenant_name, t.contact_name, t.contact_phone, "
          + "t.contact_email, t.status, t.expire_at, t.max_user_count, t.package_code, "
          + "t.remark, "
          + "(SELECT COUNT(*) FROM sys_user u WHERE u.tenant_id = t.id AND u.deleted = 0) "
          + "AS user_count, "
          + "t.created_at, t.updated_at FROM sys_tenant t";

  private static final RowMapper<TenantView> TENANT_VIEW =
      new RowMapper<>() {
        @Override
        public TenantView mapRow(ResultSet rs, int rowNum) throws SQLException {
          return new TenantView(
              rs.getLong("id"),
              rs.getString("tenant_code"),
              rs.getString("tenant_name"),
              rs.getString("contact_name"),
              rs.getString("contact_phone"),
              rs.getString("contact_email"),
              rs.getInt("status"),
              time(rs.getTimestamp("expire_at")),
              rs.getInt("max_user_count"),
              rs.getString("package_code"),
              rs.getString("remark"),
              rs.getLong("user_count"),
              time(rs.getTimestamp("created_at")),
              time(rs.getTimestamp("updated_at")));
        }
      };

  private final JdbcTemplate jdbcTemplate;
  private final PasswordEncoder passwordEncoder;
  private final PermissionService permissionService;

  public TenantAdminService(
      JdbcTemplate jdbcTemplate,
      PasswordEncoder passwordEncoder,
      PermissionService permissionService) {
    this.jdbcTemplate = jdbcTemplate;
    this.passwordEncoder = passwordEncoder;
    this.permissionService = permissionService;
  }

  public PageResult<TenantView> list(
      long page, long size, String keyword, Integer status, String packageCode) {
    requirePlatformAdmin();
    long currentPage = Math.max(1L, page);
    long pageSize = Math.min(100L, Math.max(1L, size));

    StringBuilder where = new StringBuilder(" WHERE t.deleted = 0");
    List<Object> args = new ArrayList<>();
    if (keyword != null && !keyword.isBlank()) {
      String like = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
      where.append(
          " AND (LOWER(t.tenant_code) LIKE ? OR LOWER(t.tenant_name) LIKE ? "
              + "OR LOWER(COALESCE(t.contact_name, '')) LIKE ?)");
      args.add(like);
      args.add(like);
      args.add(like);
    }
    if (status != null) {
      where.append(" AND t.status = ?");
      args.add(status);
    }
    if (packageCode != null && !packageCode.isBlank()) {
      where.append(" AND t.package_code = ?");
      args.add(packageCode.trim().toUpperCase(Locale.ROOT));
    }

    Long total =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_tenant t" + where, Long.class, args.toArray());
    List<Object> pageArgs = new ArrayList<>(args);
    pageArgs.add(pageSize);
    pageArgs.add((currentPage - 1) * pageSize);
    List<TenantView> rows =
        jdbcTemplate.query(
            VIEW_SELECT + where + " ORDER BY t.id DESC LIMIT ? OFFSET ?",
            TENANT_VIEW,
            pageArgs.toArray());
    return new PageResult<>(rows, total == null ? 0L : total, currentPage, pageSize);
  }

  public TenantView detail(long id) {
    requirePlatformAdmin();
    return findView(id);
  }

  @Transactional
  public TenantView create(CreateRequest request) {
    requirePlatformAdmin();
    long operator = TenantContext.getUserId();
    LocalDateTime now = LocalDateTime.now();
    String tenantCode = request.tenantCode().trim().toLowerCase(Locale.ROOT);
    ensureTenantCodeFree(tenantCode, null);
    LocalDateTime expireAt = parseExpireAt(request.expireAt());
    int status = request.status() == null ? 1 : request.status();
    int maxUserCount = request.maxUserCount() == null ? 0 : request.maxUserCount();
    String packageCode = normalizePackageCode(request.packageCode());
    long tenantId = IdWorker.getId();

    try {
      jdbcTemplate.update(
          "INSERT INTO sys_tenant (id, tenant_id, tenant_code, tenant_name, contact_name, "
              + "contact_phone, contact_email, status, expire_at, max_user_count, package_code, "
              + "remark, created_by, created_at, updated_by, updated_at, deleted, version) "
              + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
          tenantId,
          tenantId,
          tenantCode,
          request.tenantName().trim(),
          trimToNull(request.contactName()),
          trimToNull(request.contactPhone()),
          trimToNull(request.contactEmail()),
          status,
          expireAt,
          maxUserCount,
          packageCode,
          trimToNull(request.remark()),
          operator,
          now,
          operator,
          now);
    } catch (DuplicateKeyException ex) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "租户编码已存在");
    }

    bootstrapTenantAdmin(tenantId, request, operator, now);
    return findView(tenantId);
  }

  @Transactional
  public TenantView update(long id, UpdateRequest request) {
    requirePlatformAdmin();
    TenantView current = findView(id);
    long operator = TenantContext.getUserId();
    LocalDateTime now = LocalDateTime.now();

    String tenantCode = current.tenantCode();
    if (request.tenantCode() != null) {
      String nextCode = request.tenantCode().trim().toLowerCase(Locale.ROOT);
      if (id == PLATFORM_TENANT_ID && !nextCode.equals(current.tenantCode())) {
        throw new BusinessException(ErrorCode.PARAM_ERROR, "默认租户编码不可修改");
      }
      ensureTenantCodeFree(nextCode, id);
      tenantCode = nextCode;
    }

    String tenantName =
        request.tenantName() == null ? current.tenantName() : request.tenantName().trim();
    if (tenantName.isEmpty()) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "tenantName 不能为空");
    }
    LocalDateTime expireAt =
        request.expireAt() == null ? current.expireAt() : parseExpireAt(request.expireAt());
    int status = request.status() == null ? current.status() : request.status();
    if (id == PLATFORM_TENANT_ID && status == 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "默认租户不可停用");
    }
    int maxUserCount =
        request.maxUserCount() == null ? current.maxUserCount() : request.maxUserCount();
    String packageCode =
        request.packageCode() == null
            ? current.packageCode()
            : normalizePackageCode(request.packageCode());

    jdbcTemplate.update(
        "UPDATE sys_tenant SET tenant_code = ?, tenant_name = ?, contact_name = ?, "
            + "contact_phone = ?, contact_email = ?, status = ?, expire_at = ?, "
            + "max_user_count = ?, package_code = ?, remark = ?, updated_by = ?, updated_at = ? "
            + "WHERE id = ? AND deleted = 0",
        tenantCode,
        tenantName,
        request.contactName() == null ? current.contactName() : trimToNull(request.contactName()),
        request.contactPhone() == null
            ? current.contactPhone()
            : trimToNull(request.contactPhone()),
        request.contactEmail() == null
            ? current.contactEmail()
            : trimToNull(request.contactEmail()),
        status,
        expireAt,
        maxUserCount,
        packageCode,
        request.remark() == null ? current.remark() : trimToNull(request.remark()),
        operator,
        now,
        id);
    return findView(id);
  }

  @Transactional
  public TenantView updateStatus(long id, StatusRequest request) {
    requirePlatformAdmin();
    findView(id);
    if (id == PLATFORM_TENANT_ID && request.status() == 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "默认租户不可停用");
    }
    jdbcTemplate.update(
        "UPDATE sys_tenant SET status = ?, updated_by = ?, updated_at = ? "
            + "WHERE id = ? AND deleted = 0",
        request.status(),
        TenantContext.getUserId(),
        LocalDateTime.now(),
        id);
    return findView(id);
  }

  private TenantView findView(long id) {
    List<TenantView> rows =
        jdbcTemplate.query(VIEW_SELECT + " WHERE t.id = ? AND t.deleted = 0", TENANT_VIEW, id);
    if (rows.isEmpty()) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "租户不存在");
    }
    return rows.get(0);
  }

  private void ensureTenantCodeFree(String tenantCode, Long excludeId) {
    String sql = "SELECT COUNT(*) FROM sys_tenant WHERE tenant_code = ?";
    List<Object> args = new ArrayList<>();
    args.add(tenantCode);
    if (excludeId != null) {
      sql += " AND id <> ?";
      args.add(excludeId);
    }
    Long count = jdbcTemplate.queryForObject(sql, Long.class, args.toArray());
    if (count != null && count > 0) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "租户编码已存在");
    }
  }

  private void requirePlatformAdmin() {
    Long tenantId = TenantContext.getTenantId();
    Long userId = TenantContext.getUserId();
    if (tenantId == null || userId == null) {
      throw new UnauthenticatedException();
    }
    boolean superAdmin = permissionService.roles(tenantId, userId).contains("SUPER_ADMIN");
    if (tenantId != PLATFORM_TENANT_ID || !superAdmin) {
      throw new AccessDeniedException("仅平台管理员可操作");
    }
  }

  /**
   * A new tenant starts with one working page: its tenant admin can log in and lands on 工作台. The
   * full platform menu/permission catalog is not cloned (tenant-scoped rows are independent).
   */
  private void bootstrapTenantAdmin(
      long tenantId, CreateRequest request, long operator, LocalDateTime now) {
    String username = trimToDefault(request.adminUsername(), "admin");
    String nickname = trimToDefault(request.adminNickname(), "租户管理员");
    long userId = IdWorker.getId();
    jdbcTemplate.update(
        "INSERT INTO sys_user (id, tenant_id, username, password, nickname, dept_id, status, "
            + "created_by, created_at, updated_by, updated_at, deleted, version) "
            + "VALUES (?, ?, ?, ?, ?, 0, 1, ?, ?, ?, ?, 0, 0)",
        userId,
        tenantId,
        username,
        passwordEncoder.encode(request.adminPassword()),
        nickname,
        operator,
        now,
        operator,
        now);

    long roleId = IdWorker.getId();
    jdbcTemplate.update(
        "INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, sort_no, status, "
            + "remark, created_by, created_at, updated_by, updated_at, deleted, version) "
            + "VALUES (?, ?, ?, ?, '1', 1, 1, ?, ?, ?, ?, ?, 0, 0)",
        roleId,
        tenantId,
        TENANT_ADMIN_ROLE,
        "租户管理员",
        "新建租户的默认管理员角色（仅工作台）",
        operator,
        now,
        operator,
        now);

    long permissionId = IdWorker.getId();
    jdbcTemplate.update(
        "INSERT INTO sys_permission (id, tenant_id, permission_code, permission_name, module, "
            + "resource, action, description, status, created_by, created_at, updated_by, "
            + "updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, 0, 0)",
        permissionId,
        tenantId,
        "dashboard:overview:view",
        "工作台查看",
        "dashboard",
        "overview",
        "view",
        "新建租户的默认工作台权限",
        operator,
        now,
        operator,
        now);

    long menuId = IdWorker.getId();
    jdbcTemplate.update(
        "INSERT INTO sys_menu (id, tenant_id, parent_id, menu_name, menu_type, route_path, "
            + "component_path, icon, permission_code, sort_no, visible, status, created_by, "
            + "created_at, updated_by, updated_at, deleted, version) "
            + "VALUES (?, ?, 0, ?, 'C', '/dashboard', 'dashboard/index', 'Odometer', ?, 10, 1, 1, "
            + "?, ?, ?, ?, 0, 0)",
        menuId,
        tenantId,
        "工作台",
        "dashboard:overview:view",
        operator,
        now,
        operator,
        now);

    jdbcTemplate.update(
        "INSERT INTO sys_role_menu (id, tenant_id, role_id, menu_id, created_by, created_at, "
            + "updated_by, updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
        IdWorker.getId(),
        tenantId,
        roleId,
        menuId,
        operator,
        now,
        operator,
        now);
    jdbcTemplate.update(
        "INSERT INTO sys_role_permission (id, tenant_id, role_id, permission_id, created_by, "
            + "created_at, updated_by, updated_at, deleted, version) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
        IdWorker.getId(),
        tenantId,
        roleId,
        permissionId,
        operator,
        now,
        operator,
        now);
    jdbcTemplate.update(
        "INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, created_by, created_at, "
            + "updated_by, updated_at, deleted, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0)",
        IdWorker.getId(),
        tenantId,
        userId,
        roleId,
        operator,
        now,
        operator,
        now);
  }

  private static LocalDateTime parseExpireAt(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String normalized = raw.trim().replace('T', ' ');
    int dot = normalized.indexOf('.');
    if (dot > 0) {
      normalized = normalized.substring(0, dot);
    }
    try {
      return LocalDateTime.parse(normalized, EXPIRE_FORMAT);
    } catch (DateTimeParseException ex) {
      throw new BusinessException(
          ErrorCode.PARAM_ERROR, "expireAt 格式应为 yyyy-MM-dd HH:mm:ss 或 ISO 时间");
    }
  }

  private static String normalizePackageCode(String raw) {
    if (raw == null || raw.isBlank()) {
      return DEFAULT_PACKAGE;
    }
    return raw.trim().toUpperCase(Locale.ROOT);
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private static String trimToDefault(String value, String fallback) {
    String trimmed = trimToNull(value);
    return trimmed == null ? fallback : trimmed;
  }

  private static LocalDateTime time(Timestamp timestamp) {
    return timestamp == null ? null : timestamp.toLocalDateTime();
  }
}
