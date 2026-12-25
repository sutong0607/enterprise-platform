package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage15bTenantPermissionIntegrationTests {

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;

  @BeforeEach
  void cleanBefore() {
    clearState();
    cleanupFixtures();
  }

  @AfterEach
  void cleanAfter() {
    clearState();
    cleanupFixtures();
  }

  private void clearState() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
  }

  @Test
  void tenantCrudListDetailUpdateStatusExpiryAndPurge() throws Exception {
    String admin = adminToken();

    // Default tenant is protected (existing V14 purge contract + Stage 15-2 status guard).
    assertThat(
            perform(post("/system/tenants/1/purge"), admin, Map.of("reason", "must reject"))
                .getResponse()
                .getStatus())
        .isEqualTo(400);
    assertThat(
            perform(put("/system/tenants/1/status"), admin, Map.of("status", 0))
                .getResponse()
                .getStatus())
        .isEqualTo(400);

    MvcResult created =
        perform(
            post("/system/tenants"),
            admin,
            tenantPayload("s15b_alpha", "S15B Alpha 租户", "tenantboss", "Tenant@12345", "boss"));
    assertThat(created.getResponse().getStatus())
        .as(created.getResponse().getContentAsString())
        .isEqualTo(200);
    String createdBody = okBody(created);
    String tenantId = JsonPath.read(createdBody, "$.data.id");
    assertThat(JsonPath.<String>read(createdBody, "$.data.tenantCode")).isEqualTo("s15b_alpha");
    assertThat(JsonPath.<String>read(createdBody, "$.data.packageCode")).isEqualTo("STANDARD");
    assertThat(JsonPath.<Integer>read(createdBody, "$.data.maxUserCount")).isEqualTo(5);
    assertThat(JsonPath.<String>read(createdBody, "$.data.expireAt"))
        .startsWith("2099-12-31 23:59:59");
    assertThat(JsonPath.<String>read(createdBody, "$.data.userCount")).isEqualTo("1");

    long id = Long.parseLong(tenantId);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE tenant_id = ? AND username = ?",
                Integer.class,
                id,
                "tenantboss"))
        .isEqualTo(1);
    String hash =
        jdbcTemplate.queryForObject(
            "SELECT password FROM sys_user WHERE tenant_id = ? AND username = 'tenantboss'",
            String.class,
            id);
    assertThat(hash).startsWith("$2").doesNotContain("Tenant@12345");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE tenant_id = ? AND role_code = 'TENANT_ADMIN'",
                Integer.class,
                id))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user_role WHERE tenant_id = ?", Integer.class, id))
        .isEqualTo(1);

    MvcResult detail = perform(get("/system/tenants/" + tenantId), admin, null);
    assertThat(detail.getResponse().getStatus()).isEqualTo(200);
    assertThat(JsonPath.<String>read(okBody(detail), "$.data.tenantName"))
        .isEqualTo("S15B Alpha 租户");

    MvcResult listed =
        perform(
            get("/system/tenants")
                .param("keyword", "s15b_alpha")
                .param("status", "1")
                .param("packageCode", "STANDARD"),
            admin,
            null);
    String listedBody = okBody(listed);
    assertThat(JsonPath.<Integer>read(listedBody, "$.data.total")).isEqualTo(1);
    assertThat(JsonPath.<String>read(listedBody, "$.data.list[0].id")).isEqualTo(tenantId);

    // Duplicate tenant code is rejected.
    MvcResult duplicate =
        perform(
            post("/system/tenants"),
            admin,
            tenantPayload("s15b_alpha", "重复租户", "tenantboss2", "Tenant@12345", null));
    assertThat(duplicate.getResponse().getStatus()).isEqualTo(400);

    // Edit profile, quota, package and expiry.
    Map<String, Object> update = new LinkedHashMap<>();
    update.put("tenantName", "S15B Alpha 新名称");
    update.put("contactName", "李四");
    update.put("maxUserCount", 9);
    update.put("packageCode", "ENTERPRISE");
    update.put("expireAt", "2030-01-01 00:00:00");
    MvcResult updated = perform(put("/system/tenants/" + tenantId), admin, update);
    String updatedBody = okBody(updated);
    assertThat(JsonPath.<String>read(updatedBody, "$.data.tenantName")).isEqualTo("S15B Alpha 新名称");
    assertThat(JsonPath.<Integer>read(updatedBody, "$.data.maxUserCount")).isEqualTo(9);
    assertThat(JsonPath.<String>read(updatedBody, "$.data.packageCode")).isEqualTo("ENTERPRISE");
    assertThat(JsonPath.<String>read(updatedBody, "$.data.expireAt")).startsWith("2030-01-01");

    // Disable blocks login; enabling restores it.
    MvcResult disabled =
        perform(put("/system/tenants/" + tenantId + "/status"), admin, Map.of("status", 0));
    assertThat(disabled.getResponse().getStatus()).isEqualTo(200);
    assertThat(JsonPath.<Integer>read(okBody(disabled), "$.data.status")).isZero();
    MvcResult loginWhileDisabled = loginAttempt("tenantboss", "Tenant@12345", "s15b_alpha");
    assertThat(loginWhileDisabled.getResponse().getStatus()).isEqualTo(400);

    MvcResult enabled =
        perform(put("/system/tenants/" + tenantId + "/status"), admin, Map.of("status", 1));
    assertThat(enabled.getResponse().getStatus()).isEqualTo(200);
    assertThat(loginAccess("tenantboss", "Tenant@12345", "s15b_alpha")).isNotBlank();

    // Expired tenants cannot log in either (AuthMapper expire_at guard, unchanged).
    MvcResult expire =
        perform(
            put("/system/tenants/" + tenantId), admin, Map.of("expireAt", "2020-01-01 00:00:00"));
    assertThat(expire.getResponse().getStatus()).isEqualTo(200);
    assertThat(loginAttempt("tenantboss", "Tenant@12345", "s15b_alpha").getResponse().getStatus())
        .isEqualTo(400);
    okBody(
        perform(
            put("/system/tenants/" + tenantId), admin, Map.of("expireAt", "2099-12-31 23:59:59")));

    // Existing V14 purge contract archives first, then removes the tenant and all its rows.
    MvcResult purged =
        perform(
            post("/system/tenants/" + tenantId + "/purge"),
            admin,
            Map.of("reason", "Stage 15-2 tenant lifecycle test"));
    assertThat(purged.getResponse().getStatus())
        .as(purged.getResponse().getContentAsString())
        .isEqualTo(200);
    String purgedBody = okBody(purged);
    assertThat(JsonPath.<String>read(purgedBody, "$.data.tenantCode")).isEqualTo("s15b_alpha");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_tenant WHERE id = ?", Integer.class, id))
        .isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_tenant_archive WHERE tenant_id = ?", Integer.class, id))
        .isEqualTo(1);
    assertThat(loginAttempt("tenantboss", "Tenant@12345", "s15b_alpha").getResponse().getStatus())
        .isEqualTo(400);
  }

  @Test
  void newTenantAdminCanLoginAndSeesTheDefaultWorkbench() throws Exception {
    String admin = adminToken();
    okBody(
        perform(
            post("/system/tenants"),
            admin,
            tenantPayload("s15b_login", "S15B 可登录租户", "tenantadmin", "Login@12345", "租户管理员")));

    String token = loginAccess("tenantadmin", "Login@12345", "s15b_login");
    MvcResult me = perform(get("/auth/me"), token, null);
    String body = okBody(me);
    assertThat(JsonPath.<List<String>>read(body, "$.data.roles")).contains("TENANT_ADMIN");
    assertThat(JsonPath.<List<String>>read(body, "$.data.permissions"))
        .contains("dashboard:overview:view");
    assertThat(JsonPath.<List<String>>read(body, "$.data.menus[*].menuName")).contains("工作台");
    assertThat(JsonPath.<String>read(body, "$.data.user.tenantId")).isNotEqualTo("1").isNotBlank();
  }

  @Test
  void tenantAndPermissionMutationsRequirePlatformSuperAdmin() throws Exception {
    String admin = adminToken();
    List<Long> permissionIds =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE tenant_id = 1 AND deleted = 0 "
                + "AND permission_code IN ('system:tenant:list', 'system:tenant:create', "
                + "'system:tenant:update', 'system:tenant:delete', 'system:permission:create') "
                + "ORDER BY id",
            Long.class);
    assertThat(permissionIds).hasSize(5);

    Map<String, Object> rolePayload = new LinkedHashMap<>();
    rolePayload.put("roleCode", "S15B_TENANT_OPERATOR");
    rolePayload.put("roleName", "S15B 租户操作员");
    rolePayload.put("dataScope", "1");
    String roleBody = okBody(perform(post("/system/roles"), admin, rolePayload));
    String roleId = JsonPath.read(roleBody, "$.data.id");
    okBody(
        perform(
            put("/system/roles/" + roleId + "/permissions"),
            admin,
            Map.of("permissionIds", permissionIds)));

    Map<String, Object> userPayload = new LinkedHashMap<>();
    userPayload.put("username", "s15b_delegated");
    userPayload.put("password", "Delegate@12345");
    userPayload.put("nickname", "S15B 被委托管理员");
    userPayload.put("roleIds", List.of(Long.parseLong(roleId)));
    okBody(perform(post("/system/users"), admin, userPayload));

    String delegated = loginAccess("s15b_delegated", "Delegate@12345", null);
    String meBody = okBody(perform(get("/auth/me"), delegated, null));
    assertThat(JsonPath.<List<String>>read(meBody, "$.data.permissions"))
        .contains("system:tenant:list", "system:tenant:create", "system:permission:create");
    assertThat(JsonPath.<List<String>>read(meBody, "$.data.roles")).doesNotContain("SUPER_ADMIN");

    // The permission codes are present, so @PreAuthorize passes; the platform SUPER_ADMIN role
    // check in the service is what rejects these requests with 403.
    MvcResult list = perform(get("/system/tenants"), delegated, null);
    assertThat(list.getResponse().getStatus()).isEqualTo(403);
    assertStandardError(list, 403);
    MvcResult create =
        perform(
            post("/system/tenants"),
            delegated,
            tenantPayload("s15b_forbidden", "不应创建", "nobody", "Nobody@12345", null));
    assertThat(create.getResponse().getStatus()).isEqualTo(403);
    MvcResult permissionCreate =
        perform(
            post("/system/permissions"),
            delegated,
            Map.of(
                "permissionCode", "s15b:demodelegated:view",
                "permissionName", "不应创建",
                "status", 1));
    assertThat(permissionCreate.getResponse().getStatus()).isEqualTo(403);

    // Unauthenticated access is 401; a user with no permissions is rejected by @PreAuthorize.
    assertThat(perform(get("/system/tenants"), null, null).getResponse().getStatus())
        .isEqualTo(401);
  }

  @Test
  void permissionCrudRoleAssignmentAndCacheInvalidation() throws Exception {
    String admin = adminToken();

    Map<String, Object> createPermission = new LinkedHashMap<>();
    createPermission.put("permissionCode", "s15b:demo:view");
    createPermission.put("permissionName", "S15B 演示查看");
    createPermission.put("description", "Stage 15-2 权限点");
    createPermission.put("status", 1);
    MvcResult created = perform(post("/system/permissions"), admin, createPermission);
    String createdBody = okBody(created);
    String permissionId = JsonPath.read(createdBody, "$.data.id");
    assertThat(JsonPath.<String>read(createdBody, "$.data.module")).isEqualTo("s15b");
    assertThat(JsonPath.<String>read(createdBody, "$.data.resource")).isEqualTo("demo");
    assertThat(JsonPath.<String>read(createdBody, "$.data.action")).isEqualTo("view");

    MvcResult byModule = perform(get("/system/permissions").param("module", "s15b"), admin, null);
    String listBody = okBody(byModule);
    assertThat(JsonPath.<List<String>>read(listBody, "$.data[*].permissionCode"))
        .contains("s15b:demo:view");

    MvcResult duplicate = perform(post("/system/permissions"), admin, createPermission);
    assertThat(duplicate.getResponse().getStatus()).isEqualTo(400);

    // A newly created point is immediately available for role assignment.
    Map<String, Object> rolePayload = new LinkedHashMap<>();
    rolePayload.put("roleCode", "S15B_PERM_ROLE");
    rolePayload.put("roleName", "S15B 权限分配角色");
    rolePayload.put("dataScope", "1");
    String roleBody = okBody(perform(post("/system/roles"), admin, rolePayload));
    String roleId = JsonPath.read(roleBody, "$.data.id");
    okBody(
        perform(
            put("/system/roles/" + roleId + "/permissions"),
            admin,
            Map.of("permissionIds", List.of(Long.parseLong(permissionId)))));

    Map<String, Object> userPayload = new LinkedHashMap<>();
    userPayload.put("username", "s15b_perm_user");
    userPayload.put("password", "PermUser@12345");
    userPayload.put("nickname", "S15B 权限用户");
    userPayload.put("roleIds", List.of(Long.parseLong(roleId)));
    okBody(perform(post("/system/users"), admin, userPayload));

    String userToken = loginAccess("s15b_perm_user", "PermUser@12345", null);
    assertThat(mePermissions(userToken)).contains("s15b:demo:view");

    // Status update evicts the affected user's permission cache immediately (after commit).
    MvcResult disabled =
        perform(put("/system/permissions/" + permissionId), admin, Map.of("status", 0));
    assertThat(disabled.getResponse().getStatus()).isEqualTo(200);
    assertThat(mePermissions(userToken)).doesNotContain("s15b:demo:view");

    // Re-enable + rename; the same login token loads the fresh permission list again.
    okBody(
        perform(
            put("/system/permissions/" + permissionId),
            admin,
            Map.of("permissionName", "S15B 演示查看-改", "status", 1)));
    assertThat(mePermissions(userToken)).contains("s15b:demo:view");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT permission_name FROM sys_permission WHERE id = ?",
                String.class,
                Long.parseLong(permissionId)))
        .isEqualTo("S15B 演示查看-改");

    // Deleting an unused point removes role grants, evicts users, and logically deletes the row.
    MvcResult deleted = perform(delete("/system/permissions/" + permissionId), admin, null);
    assertThat(deleted.getResponse().getStatus())
        .as(deleted.getResponse().getContentAsString())
        .isEqualTo(200);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role_permission WHERE permission_id = ?",
                Integer.class,
                Long.parseLong(permissionId)))
        .isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT deleted FROM sys_permission WHERE id = ?",
                Integer.class,
                Long.parseLong(permissionId)))
        .isEqualTo(1);
    assertThat(mePermissions(userToken)).doesNotContain("s15b:demo:view");

    // A code still referenced by a menu (system:user:list) cannot be deleted.
    Long referencedId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM sys_permission WHERE tenant_id = 1 AND permission_code = 'system:user:list'",
            Long.class);
    MvcResult blocked = perform(delete("/system/permissions/" + referencedId), admin, null);
    assertThat(blocked.getResponse().getStatus()).isEqualTo(400);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT deleted FROM sys_permission WHERE id = ?", Integer.class, referencedId))
        .isZero();
  }

  private List<String> mePermissions(String token) throws Exception {
    String body = okBody(perform(get("/auth/me"), token, null));
    return JsonPath.read(body, "$.data.permissions");
  }

  private Map<String, Object> tenantPayload(
      String code, String name, String adminUsername, String adminPassword, String adminNickname) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("tenantCode", code);
    payload.put("tenantName", name);
    payload.put("contactName", "王五");
    payload.put("contactPhone", "13800000000");
    payload.put("contactEmail", code + "@example.com");
    payload.put("status", 1);
    payload.put("expireAt", "2099-12-31 23:59:59");
    payload.put("maxUserCount", 5);
    payload.put("packageCode", "STANDARD");
    payload.put("remark", "Stage 15-2 集成测试");
    payload.put("adminUsername", adminUsername);
    payload.put("adminPassword", adminPassword);
    if (adminNickname != null) payload.put("adminNickname", adminNickname);
    return payload;
  }

  private MvcResult perform(
      MockHttpServletRequestBuilder builder, String accessToken, Object payload) throws Exception {
    if (accessToken != null) {
      builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
    if (payload != null) {
      builder.contentType(MediaType.APPLICATION_JSON).content(json(payload));
    }
    return mockMvc.perform(builder).andReturn();
  }

  private String json(Object value) {
    return jsonMapper.writeValueAsString(value);
  }

  private String okBody(MvcResult result) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(200);
    String raw = result.getResponse().getContentAsString();
    @SuppressWarnings("unchecked")
    Map<String, Object> body = jsonMapper.readValue(raw, Map.class);
    assertThat(body.get("code")).isEqualTo(0);
    return raw;
  }

  private void assertStandardError(MvcResult result, int expectedStatus) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(expectedStatus);
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    assertThat(body).containsKeys("code", "message", "data", "traceId");
    assertThat(body.get("code")).isEqualTo(expectedStatus);
    assertThat(body.get("data")).isNull();
  }

  private String adminToken() throws Exception {
    return loginAccess("admin", "Admin@123456", null);
  }

  private MvcResult loginAttempt(String username, String password, String tenantCode)
      throws Exception {
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("uuid", uuid);
    payload.put("code", "ab12");
    if (tenantCode != null) {
      payload.put("tenantCode", tenantCode);
    }
    return perform(post("/auth/login"), null, payload);
  }

  private String loginAccess(String username, String password, String tenantCode) throws Exception {
    MvcResult result = loginAttempt(username, password, tenantCode);
    if (result.getResponse().getStatus() != 200) {
      throw new AssertionError(
          "login failed: "
              + result.getResponse().getStatus()
              + " "
              + result.getResponse().getContentAsString());
    }
    return JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
  }

  private void cleanupFixtures() {
    List<Long> tenantIds =
        new ArrayList<>(
            jdbcTemplate.queryForList(
                "SELECT id FROM sys_tenant WHERE tenant_code LIKE 's15b%'", Long.class));
    for (Long tenantId : tenantIds) {
      for (String table :
          List.of(
              "sys_user_role",
              "sys_role_menu",
              "sys_role_permission",
              "sys_user",
              "sys_role",
              "sys_menu",
              "sys_permission",
              "sys_login_log",
              "sys_audit_log",
              "sys_tenant_archive")) {
        jdbcTemplate.update("DELETE FROM " + table + " WHERE tenant_id = ?", tenantId);
      }
      jdbcTemplate.update("DELETE FROM sys_tenant WHERE id = ?", tenantId);
    }

    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN "
            + "(SELECT id FROM sys_user WHERE username LIKE 's15b_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN "
            + "(SELECT id FROM sys_role WHERE role_code LIKE 'S15B%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN "
            + "(SELECT id FROM sys_role WHERE role_code LIKE 'S15B%') "
            + "OR permission_id IN "
            + "(SELECT id FROM sys_permission WHERE permission_code LIKE 's15b:%')");
    jdbcTemplate.update("DELETE FROM sys_login_log WHERE username LIKE 's15b_%'");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's15b_%'");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S15B%'");
    jdbcTemplate.update("DELETE FROM sys_permission WHERE permission_code LIKE 's15b:%'");
    jdbcTemplate.update(
        "DELETE FROM sys_audit_log WHERE request_params LIKE '%s15b%' "
            + "OR request_uri LIKE '%s15b%'");
  }
}
