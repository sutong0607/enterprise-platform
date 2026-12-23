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
class Stage4RbacIntegrationTests {

  private static final String ADMIN_BCRYPT =
      "$2a$10$ilBaRYtUn3ZPx37oVpTngO9gEIGjjV2rROcwYZ7WRDgwW6atwGNNu";
  private static final long OTHER_TENANT_ID = 9002L;
  private static final long OTHER_USER_ID = 9001L;

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;

  @BeforeEach
  void cleanState() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanupFixtures();
  }

  @AfterEach
  void cleanAfter() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanupFixtures();
  }

  @Test
  void deptTreeMaterializedPathAndSubtreeMove() throws Exception {
    String admin = adminToken();
    String deptA = createDept(admin, "S4-研发部", 1L);
    String deptA1 = createDept(admin, "S4-研发一组", Long.parseLong(deptA));
    String deptB = createDept(admin, "S4-市场部", 1L);

    assertThat(pathOf(deptA)).isEqualTo("/1/" + deptA + "/");
    assertThat(pathOf(deptA1)).isEqualTo("/1/" + deptA + "/" + deptA1 + "/");

    MvcResult moved =
        perform(put("/system/depts/{id}", deptA), admin, Map.of("parentId", Long.parseLong(deptB)));
    assertThat(moved.getResponse().getStatus()).isEqualTo(200);

    assertThat(pathOf(deptA)).isEqualTo("/1/" + deptB + "/" + deptA + "/");
    assertThat(pathOf(deptA1)).isEqualTo("/1/" + deptB + "/" + deptA + "/" + deptA1 + "/");

    MvcResult cycle =
        perform(
            put("/system/depts/{id}", deptB), admin, deptRequest("S4-市场部", Long.parseLong(deptA1)));
    assertThat(cycle.getResponse().getStatus()).isEqualTo(400);
    assertStandardError(cycle, 400);

    MvcResult blockedDelete = perform(delete("/system/depts/{id}", deptA), admin, null);
    assertThat(blockedDelete.getResponse().getStatus()).isEqualTo(400);
    assertStandardError(blockedDelete, 400, 1000);

    String leaf = createDept(admin, "S4-临时部门", 1L);
    MvcResult deleted = perform(delete("/system/depts/{id}", leaf), admin, null);
    assertThat(deleted.getResponse().getStatus()).isEqualTo(200);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id = ? AND deleted = 0",
                Integer.class,
                Long.parseLong(leaf)))
        .isZero();
  }

  @Test
  void userCrudBcryptResetDisableAndDelete() throws Exception {
    String admin = adminToken();
    String roleId = createRole(admin, "S4_USER_ROLE", "S4 用户角色", null);

    Map<String, Object> create = new LinkedHashMap<>();
    create.put("username", "s4_alice");
    create.put("password", "OldPass@123");
    create.put("nickname", "爱丽丝");
    create.put("deptId", 1L);
    create.put("roleIds", List.of(Long.parseLong(roleId)));
    MvcResult created = perform(post("/system/users"), admin, create);
    String createdBody = okBody(created);
    assertThat(createdBody).doesNotContain("OldPass@123").doesNotContain("\"password\"");
    String userId = JsonPath.read(createdBody, "$.data.id");
    assertThat((List<String>) JsonPath.read(createdBody, "$.data.roleIds")).containsExactly(roleId);
    String hash =
        jdbcTemplate.queryForObject(
            "SELECT password FROM sys_user WHERE id = ?", String.class, Long.parseLong(userId));
    assertThat(hash).startsWith("$2a$").doesNotContain("OldPass@123");

    String oldToken = loginAccess("s4_alice", "OldPass@123", null);
    assertThat(oldToken).isNotBlank();

    MvcResult reset =
        perform(
            post("/system/users/{id}/reset-password", userId),
            admin,
            Map.of("newPassword", "NewPass@456"));
    assertThat(reset.getResponse().getStatus()).isEqualTo(200);
    MvcResult oldPassword = loginAttempt("s4_alice", "OldPass@123", null);
    assertThat(oldPassword.getResponse().getStatus()).isEqualTo(401);
    String newToken = loginAccess("s4_alice", "NewPass@456", null);
    assertThat(newToken).isNotBlank().isNotEqualTo(oldToken);

    Map<String, Object> update = new LinkedHashMap<>();
    update.put("nickname", "爱丽丝二号");
    update.put("roleIds", List.of());
    MvcResult updated = perform(put("/system/users/{id}", userId), admin, update);
    String updatedBody = okBody(updated);
    assertThat((String) JsonPath.read(updatedBody, "$.data.nickname")).isEqualTo("爱丽丝二号");
    assertThat((List<?>) JsonPath.read(updatedBody, "$.data.roleIds")).isEmpty();

    MvcResult disabled =
        perform(put("/system/users/{id}/status", userId), admin, Map.of("status", 0));
    assertThat(disabled.getResponse().getStatus()).isEqualTo(200);
    MvcResult meAfterDisable = perform(get("/auth/me"), newToken, null);
    assertThat(meAfterDisable.getResponse().getStatus()).isEqualTo(401);
    MvcResult loginAfterDisable = loginAttempt("s4_alice", "NewPass@456", null);
    assertThat(loginAfterDisable.getResponse().getStatus()).isEqualTo(401);

    MvcResult deleted = perform(delete("/system/users/{id}", userId), admin, null);
    assertThat(deleted.getResponse().getStatus()).isEqualTo(200);
    MvcResult getDeleted = perform(get("/system/users/{id}", userId), admin, null);
    assertStandardError(getDeleted, 404);
  }

  @Test
  void roleMenuAssignmentProducesDifferentMenuTreesAndPermissionSets() throws Exception {
    String admin = adminToken();
    String roleA = createRole(admin, "S4_MENU_A", "S4 菜单角色A", null);
    String roleB = createRole(admin, "S4_MENU_B", "S4 菜单角色B", null);
    assignMenus(admin, roleA, List.of(100L, 200L, 201L, 202L));
    assignPermissions(admin, roleA, List.of(1L, 2L, 3L));
    // Role B is assigned menu 201 but not permission system:user:list; that menu must be filtered.
    assignMenus(admin, roleB, List.of(200L, 201L, 203L));
    assignPermissions(admin, roleB, List.of(7L));

    createUser(admin, "s4_menua", "Menu@123", 1L, List.of(Long.parseLong(roleA)));
    createUser(admin, "s4_menub", "Menu@123", 1L, List.of(Long.parseLong(roleB)));
    String tokenA = loginAccess("s4_menua", "Menu@123", null);
    String tokenB = loginAccess("s4_menub", "Menu@123", null);

    String bodyA = okBody(perform(get("/auth/me"), tokenA, null));
    String bodyB = okBody(perform(get("/auth/me"), tokenB, null));
    List<String> rootA = JsonPath.read(bodyA, "$.data.menus[*].menuName");
    List<String> rootB = JsonPath.read(bodyB, "$.data.menus[*].menuName");
    assertThat(rootA).contains("工作台", "系统管理");
    assertThat(rootB).contains("系统管理").doesNotContain("工作台");
    assertThat(rootA).isNotEqualTo(rootB);
    assertThat(bodyA)
        .contains("用户管理")
        .contains("\"permissionCode\":\"system:user:create\"")
        .contains("\"perms\":\"system:user:create\"");
    assertThat(bodyB).contains("角色管理").doesNotContain("用户管理");
    assertThat((List<String>) JsonPath.read(bodyA, "$.data.permissions"))
        .contains("system:user:list", "system:user:create")
        .doesNotContain("system:role:list");
    assertThat((List<String>) JsonPath.read(bodyB, "$.data.permissions"))
        .contains("system:role:list")
        .doesNotContain("system:user:list");
  }

  @Test
  void noPermissionRoleGets403StandardResult() throws Exception {
    String admin = adminToken();
    String roleId = createRole(admin, "S4_NO_PERM", "S4 无权限角色", null);
    createUser(admin, "s4_noperm", "NoPerm@123", 1L, List.of(Long.parseLong(roleId)));
    String token = loginAccess("s4_noperm", "NoPerm@123", null);

    MvcResult result = perform(get("/system/users"), token, null);
    assertStandardError(result, 403);
    assertThat(result.getResponse().getContentAsString()).doesNotContain("S4_NO_PERM");
  }

  @Test
  void roleDataScopesProduceDifferentCustomerResultSets() throws Exception {
    String admin = adminToken();
    String deptA = createDept(admin, "S4-研发部", 1L);
    String deptA1 = createDept(admin, "S4-研发一组", Long.parseLong(deptA));
    String deptB = createDept(admin, "S4-市场部", 1L);

    String allRole = createRole(admin, "S4_SCOPE_ALL", "S4 全部", "1");
    String deptRole = createRole(admin, "S4_SCOPE_DEPT", "S4 本部门", "2");
    String childrenRole = createRole(admin, "S4_SCOPE_CHILD", "S4 本部门及下级", "3");
    String selfRole = createRole(admin, "S4_SCOPE_SELF", "S4 本人默认", null);
    String customRole = createRole(admin, "S4_SCOPE_CUSTOM", "S4 自定义", "5");
    assignDepts(admin, customRole, List.of(Long.parseLong(deptA1), Long.parseLong(deptB)));

    String selfRoleDetail = okBody(perform(get("/system/roles/{id}", selfRole), admin, null));
    assertThat((String) JsonPath.read(selfRoleDetail, "$.data.role.dataScope")).isEqualTo("4");
    assertThat((String) JsonPath.read(selfRoleDetail, "$.data.role.dataScopeName")).isEqualTo("本人");
    assertThat((List<?>) JsonPath.read(selfRoleDetail, "$.data.permissionIds")).isEmpty();
    assertThat((List<?>) JsonPath.read(selfRoleDetail, "$.data.menuIds")).isEmpty();

    createUser(
        admin,
        "s4_scope_all",
        "Scope@123",
        Long.parseLong(deptB),
        List.of(Long.parseLong(allRole)));
    createUser(
        admin,
        "s4_scope_dept",
        "Scope@123",
        Long.parseLong(deptA),
        List.of(Long.parseLong(deptRole)));
    createUser(
        admin,
        "s4_scope_child",
        "Scope@123",
        Long.parseLong(deptA),
        List.of(Long.parseLong(childrenRole)));
    createUser(
        admin,
        "s4_scope_self",
        "Scope@123",
        Long.parseLong(deptA),
        List.of(Long.parseLong(selfRole)));
    createUser(admin, "s4_scope_custom", "Scope@123", 1L, List.of(Long.parseLong(customRole)));

    String tokenAll = loginAccess("s4_scope_all", "Scope@123", null);
    String tokenDept = loginAccess("s4_scope_dept", "Scope@123", null);
    String tokenChild = loginAccess("s4_scope_child", "Scope@123", null);
    String tokenSelf = loginAccess("s4_scope_self", "Scope@123", null);
    String tokenCustom = loginAccess("s4_scope_custom", "Scope@123", null);

    createCustomer(tokenSelf, "S4-C1", "本人创建-研发部", Long.parseLong(deptA));
    createCustomer(admin, "S4-C2", "管理员创建-研发部", Long.parseLong(deptA));
    createCustomer(admin, "S4-C3", "管理员创建-研发一组", Long.parseLong(deptA1));
    createCustomer(admin, "S4-C4", "管理员创建-市场部", Long.parseLong(deptB));

    assertThat(customerNos(tokenAll)).containsExactlyInAnyOrder("S4-C1", "S4-C2", "S4-C3", "S4-C4");
    assertThat(customerNos(tokenDept)).containsExactlyInAnyOrder("S4-C1", "S4-C2");
    assertThat(customerNos(tokenChild)).containsExactlyInAnyOrder("S4-C1", "S4-C2", "S4-C3");
    assertThat(customerNos(tokenSelf)).containsExactly("S4-C1");
    assertThat(customerNos(tokenCustom)).containsExactlyInAnyOrder("S4-C3", "S4-C4");
    assertThat(customerNos(tokenSelf)).isNotEqualTo(customerNos(tokenDept));
  }

  @Test
  void outOfScopeUpdatesAreRejectedAndDataStaysUnchanged() throws Exception {
    String admin = adminToken();
    String deptA = createDept(admin, "S4-编辑研发部", 1L);
    String deptB = createDept(admin, "S4-编辑市场部", 1L);
    String deptRole = createRole(admin, "S4_EDIT_DEPT", "S4 编辑本部门", "2");
    String selfRole = createRole(admin, "S4_EDIT_SELF", "S4 编辑本人", "4");
    createUser(
        admin,
        "s4_dept_edit",
        "Edit@123",
        Long.parseLong(deptA),
        List.of(Long.parseLong(deptRole)));
    createUser(
        admin,
        "s4_self_edit",
        "Edit@123",
        Long.parseLong(deptA),
        List.of(Long.parseLong(selfRole)));
    String deptToken = loginAccess("s4_dept_edit", "Edit@123", null);
    String selfToken = loginAccess("s4_self_edit", "Edit@123", null);

    String deptCustomer = createCustomer(admin, "S4-EDIT-A", "部门A客户", Long.parseLong(deptA));
    String otherCustomer = createCustomer(admin, "S4-EDIT-B", "部门B客户", Long.parseLong(deptB));

    MvcResult outOfDept =
        perform(
            put("/test/data-scope/customers/{id}", otherCustomer),
            deptToken,
            Map.of("customerName", "越权修改"));
    assertStandardError(outOfDept, 404);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT customer_name FROM crm_customer WHERE id = ?",
                String.class,
                Long.parseLong(otherCustomer)))
        .isEqualTo("部门B客户");

    MvcResult outOfSelf =
        perform(
            put("/test/data-scope/customers/{id}", deptCustomer),
            selfToken,
            Map.of("customerName", "越权修改"));
    assertStandardError(outOfSelf, 404);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT customer_name FROM crm_customer WHERE id = ?",
                String.class,
                Long.parseLong(deptCustomer)))
        .isEqualTo("部门A客户");
  }

  @Test
  void crossTenantReadAndUpdateAreDenied() throws Exception {
    prepareOtherTenantUser();
    String admin = adminToken();

    MvcResult read = perform(get("/system/users/" + OTHER_USER_ID), admin, null);
    assertStandardError(read, 404);

    MvcResult oldBody = perform(get("/system/users"), admin, null);
    String oldBodyJson = okBody(oldBody);
    List<String> ids = JsonPath.read(oldBodyJson, "$.data[*].id");
    assertThat(ids).doesNotContain(String.valueOf(OTHER_USER_ID));

    MvcResult update =
        perform(put("/system/users/{id}", OTHER_USER_ID), admin, Map.of("nickname", "跨租户篡改"));
    assertStandardError(update, 404);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT nickname FROM sys_user WHERE id = ?", String.class, OTHER_USER_ID))
        .isEqualTo("异租户管理员");
  }

  @Test
  void tenantCodeSelectsTenantAndOldLoginContractStillWorks() throws Exception {
    prepareOtherTenantUser();

    MvcResult defaultLogin = loginAttempt("admin", "Admin@123456", null);
    assertThat(defaultLogin.getResponse().getStatus()).isEqualTo(200);
    String defaultBody = defaultLogin.getResponse().getContentAsString();
    assertThat((String) JsonPath.read(defaultBody, "$.data.user.tenantId")).isEqualTo("1");
    assertThat((String) JsonPath.read(defaultBody, "$.data.user.id")).isEqualTo("1");

    MvcResult otherLogin = loginAttempt("admin", "Admin@123456", "s4-tenant");
    assertThat(otherLogin.getResponse().getStatus()).isEqualTo(200);
    String otherBody = otherLogin.getResponse().getContentAsString();
    assertThat((String) JsonPath.read(otherBody, "$.data.user.tenantId"))
        .isEqualTo(String.valueOf(OTHER_TENANT_ID));
    assertThat((String) JsonPath.read(otherBody, "$.data.user.id"))
        .isEqualTo(String.valueOf(OTHER_USER_ID));
    assertThat((String) JsonPath.read(otherBody, "$.data.user.nickname")).isEqualTo("异租户管理员");

    MvcResult invalidTenant = loginAttempt("admin", "Admin@123456", "no-such-tenant");
    assertStandardError(invalidTenant, 400);
    assertThat(invalidTenant.getResponse().getContentAsString()).contains("租户不存在或已停用");
  }

  @Test
  void rolePermissionCacheIsEvictedAfterGrantAndRevoke() throws Exception {
    String admin = adminToken();
    String roleId = createRole(admin, "S4_GRANT_ROLE", "S4 授权缓存角色", null);
    createUser(admin, "s4_grant_user", "Grant@123", 1L, List.of(Long.parseLong(roleId)));
    String token = loginAccess("s4_grant_user", "Grant@123", null);

    assertStandardError(perform(get("/system/users"), token, null), 403);

    MvcResult grant = assignPermissions(admin, roleId, List.of(2L));
    assertThat(grant.getResponse().getStatus()).isEqualTo(200);
    MvcResult afterGrant = perform(get("/system/users"), token, null);
    assertThat(afterGrant.getResponse().getStatus()).isEqualTo(200);

    MvcResult revoke = assignPermissions(admin, roleId, List.of());
    assertThat(revoke.getResponse().getStatus()).isEqualTo(200);
    assertStandardError(perform(get("/system/users"), token, null), 403);
  }

  @Test
  void roleCrudDefaultsToSelfAndCanBeUpdatedDeleted() throws Exception {
    String admin = adminToken();
    Map<String, Object> create = new LinkedHashMap<>();
    create.put("roleCode", "S4_CRUD_ROLE");
    create.put("roleName", "S4 新建角色");
    MvcResult created = perform(post("/system/roles"), admin, create);
    String createdBody = okBody(created);
    String roleId = JsonPath.read(createdBody, "$.data.id");
    assertThat((String) JsonPath.read(createdBody, "$.data.dataScope")).isEqualTo("4");
    assertThat((String) JsonPath.read(createdBody, "$.data.dataScopeName")).isEqualTo("本人");

    Map<String, Object> update = new LinkedHashMap<>();
    update.put("roleName", "S4 已改角色");
    update.put("dataScope", "2");
    MvcResult updated = perform(put("/system/roles/{id}", roleId), admin, update);
    String updatedBody = okBody(updated);
    assertThat((String) JsonPath.read(updatedBody, "$.data.roleName")).isEqualTo("S4 已改角色");
    assertThat((String) JsonPath.read(updatedBody, "$.data.dataScope")).isEqualTo("2");

    MvcResult superDelete = perform(delete("/system/roles/{id}", 1L), admin, null);
    assertThat(superDelete.getResponse().getStatus()).isEqualTo(400);

    MvcResult deleted = perform(delete("/system/roles/{id}", roleId), admin, null);
    assertThat(deleted.getResponse().getStatus()).isEqualTo(200);
    assertStandardError(perform(get("/system/roles/{id}", roleId), admin, null), 404);
  }

  @Test
  void menuTreeCrudAndPermissionModuleQuery() throws Exception {
    String admin = adminToken();
    String dir = createMenu(admin, 0L, "S4-菜单目录", "M", null, null);
    String menu = createMenu(admin, Long.parseLong(dir), "S4-菜单子项", "C", "/s4-menu", null);
    String button = createMenu(admin, Long.parseLong(menu), "S4-按钮", "F", null, "s4:demo:button");

    String tree = okBody(perform(get("/system/menus"), admin, null));
    assertThat(tree).contains("S4-菜单目录", "S4-菜单子项", "S4-按钮");
    assertThat(tree).contains("\"perms\":\"s4:demo:button\"");

    Map<String, Object> update = new LinkedHashMap<>();
    update.put("parentId", Long.parseLong(dir));
    update.put("menuName", "S4-菜单子项改");
    update.put("menuType", "C");
    update.put("routePath", "/s4-menu-updated");
    update.put("permissionCode", "s4:demo:updated");
    MvcResult updated = perform(put("/system/menus/{id}", menu), admin, update);
    String updatedBody = okBody(updated);
    assertThat((String) JsonPath.read(updatedBody, "$.data.menuName")).isEqualTo("S4-菜单子项改");
    assertThat((String) JsonPath.read(updatedBody, "$.data.perms")).isEqualTo("s4:demo:updated");

    MvcResult childDelete = perform(delete("/system/menus/{id}", dir), admin, null);
    assertThat(childDelete.getResponse().getStatus()).isEqualTo(400);

    assertThat(perform(delete("/system/menus/{id}", button), admin, null).getResponse().getStatus())
        .isEqualTo(200);
    assertThat(perform(delete("/system/menus/{id}", menu), admin, null).getResponse().getStatus())
        .isEqualTo(200);
    assertThat(perform(delete("/system/menus/{id}", dir), admin, null).getResponse().getStatus())
        .isEqualTo(200);

    String permissions = okBody(perform(get("/system/permissions?module=system"), admin, null));
    List<String> codes = JsonPath.read(permissions, "$.data[*].permissionCode");
    assertThat(codes).contains("system:user:list", "system:role:assign");
    List<String> modules = JsonPath.read(permissions, "$.data[*].module");
    assertThat(modules).allMatch(module -> "system".equals(module));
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
    assertThat((String) body.get("traceId")).isNotBlank();
    return raw;
  }

  private void assertStandardError(MvcResult result, int expectedStatus) throws Exception {
    assertStandardError(result, expectedStatus, expectedStatus);
  }

  private void assertStandardError(MvcResult result, int expectedStatus, int expectedCode)
      throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(expectedStatus);
    String raw = result.getResponse().getContentAsString();
    assertThat(
            MediaType.APPLICATION_JSON.isCompatibleWith(
                MediaType.parseMediaType(result.getResponse().getContentType())))
        .isTrue();
    @SuppressWarnings("unchecked")
    Map<String, Object> body = jsonMapper.readValue(raw, Map.class);
    assertThat(body).containsKeys("code", "message", "data", "traceId");
    assertThat(body.get("code")).isEqualTo(expectedCode);
    assertThat(body.get("data")).isNull();
    assertThat((String) body.get("message")).isNotBlank();
    assertThat((String) body.get("traceId"))
        .isNotBlank()
        .isEqualTo(result.getResponse().getHeader("X-Trace-Id"));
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

  private String createDept(String admin, String name, long parentId) throws Exception {
    Map<String, Object> payload = deptRequest(name, parentId);
    String body = okBody(perform(post("/system/depts"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private Map<String, Object> deptRequest(String name, long parentId) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("parentId", parentId);
    payload.put("deptName", name);
    payload.put("sortNo", 10);
    return payload;
  }

  private String pathOf(String deptId) {
    return jdbcTemplate.queryForObject(
        "SELECT path FROM sys_dept WHERE id = ? AND deleted = 0",
        String.class,
        Long.parseLong(deptId));
  }

  private String createRole(String admin, String code, String name, String dataScope)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
    if (dataScope != null) {
      payload.put("dataScope", dataScope);
    }
    String body = okBody(perform(post("/system/roles"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private String createUser(
      String admin, String username, String password, long deptId, List<Long> roleIds)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("nickname", username);
    payload.put("deptId", deptId);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private MvcResult assignMenus(String admin, String roleId, List<Long> menuIds) throws Exception {
    MvcResult result =
        perform(put("/system/roles/{id}/menus", roleId), admin, Map.of("menuIds", menuIds));
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    return result;
  }

  private MvcResult assignPermissions(String admin, String roleId, List<Long> permissionIds)
      throws Exception {
    return perform(
        put("/system/roles/{id}/permissions", roleId),
        admin,
        Map.of("permissionIds", permissionIds));
  }

  private void assignDepts(String admin, String roleId, List<Long> deptIds) throws Exception {
    MvcResult result =
        perform(put("/system/roles/{id}/depts", roleId), admin, Map.of("deptIds", deptIds));
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
  }

  private String createCustomer(String token, String customerNo, String customerName, long deptId)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerNo", customerNo);
    payload.put("customerName", customerName);
    payload.put("deptId", deptId);
    String body = okBody(perform(post("/test/data-scope/customers"), token, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private List<String> customerNos(String token) throws Exception {
    String body = okBody(perform(get("/test/data-scope/customers"), token, null));
    return JsonPath.read(body, "$.data[*].customerNo");
  }

  private String createMenu(
      String admin, long parentId, String name, String type, String routePath, String perms)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("parentId", parentId);
    payload.put("menuName", name);
    payload.put("menuType", type);
    if (routePath != null) {
      payload.put("routePath", routePath);
    }
    if (perms != null) {
      payload.put("perms", perms);
    }
    String body = okBody(perform(post("/system/menus"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private void prepareOtherTenantUser() {
    jdbcTemplate.update(
        "INSERT INTO sys_tenant (id, tenant_id, tenant_code, tenant_name, status, expire_at) "
            + "VALUES (?, ?, 's4-tenant', 'S4 另一租户', 1, '2099-12-31 23:59:59.000')",
        OTHER_TENANT_ID,
        OTHER_TENANT_ID);
    jdbcTemplate.update(
        "INSERT INTO sys_user (id, tenant_id, username, password, nickname, status) "
            + "VALUES (?, ?, 'admin', ?, '异租户管理员', 1)",
        OTHER_USER_ID,
        OTHER_TENANT_ID,
        ADMIN_BCRYPT);
  }

  private void cleanupFixtures() {
    jdbcTemplate.update(
        "DELETE FROM crm_customer WHERE tenant_id = ? OR customer_no LIKE 'S4-%'", OTHER_TENANT_ID);
    jdbcTemplate.update(
        "DELETE FROM sys_role_dept WHERE tenant_id = ? OR role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S4_%')",
        OTHER_TENANT_ID);
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE tenant_id = ? OR role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S4_%') OR menu_id IN (SELECT id FROM sys_menu WHERE menu_name LIKE 'S4-%')",
        OTHER_TENANT_ID);
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE tenant_id = ? OR role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S4_%')",
        OTHER_TENANT_ID);
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE tenant_id = ? OR user_id IN (SELECT id FROM sys_user WHERE username LIKE 's4_%') OR role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S4_%')",
        OTHER_TENANT_ID);
    jdbcTemplate.update(
        "DELETE FROM sys_user WHERE tenant_id = ? OR username LIKE 's4_%'", OTHER_TENANT_ID);
    jdbcTemplate.update(
        "DELETE FROM sys_role WHERE tenant_id = ? OR role_code LIKE 'S4_%'", OTHER_TENANT_ID);
    jdbcTemplate.update("DELETE FROM sys_menu WHERE menu_name LIKE 'S4-%'");
    jdbcTemplate.update(
        "DELETE FROM sys_dept WHERE tenant_id = ? OR dept_name LIKE 'S4-%'", OTHER_TENANT_ID);
    jdbcTemplate.update(
        "DELETE FROM sys_tenant WHERE tenant_id = ? OR tenant_code = 's4-tenant'", OTHER_TENANT_ID);
    jdbcTemplate.update("DELETE FROM sys_login_log");
  }
}
