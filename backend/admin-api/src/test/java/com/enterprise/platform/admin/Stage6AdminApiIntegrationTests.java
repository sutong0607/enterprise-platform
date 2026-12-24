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
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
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

/** Stage 6 API integration tests: dict/config CRUD, log queries and user-list data scope. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage6AdminApiIntegrationTests {

  private static final long OTHER_TENANT_ID = 9002L;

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
  void dictTypeAndDataCrudWithFiltersAndOptions() throws Exception {
    String admin = adminToken();
    Map<String, Object> typeRequest = new LinkedHashMap<>();
    typeRequest.put("dictName", "S6 颜色");
    typeRequest.put("dictType", "s6_color");
    typeRequest.put("status", 1);
    typeRequest.put("remark", "stage6 dict");
    String typeBody = okBody(perform(post("/system/dicts/types"), admin, typeRequest));
    String typeId = JsonPath.read(typeBody, "$.data.id");

    MvcResult duplicateType = perform(post("/system/dicts/types"), admin, typeRequest);
    assertStandardError(duplicateType, 400);
    assertThat(messageOf(duplicateType)).contains("已存在");

    String typesBody =
        okBody(
            mockMvc
                .perform(
                    get("/system/dicts/types")
                        .param("page", "1")
                        .param("size", "10")
                        .param("keyword", "s6_")
                        .param("sortBy", "dictType")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(typesBody, "$.data.total")).isEqualTo(1);
    assertThat((String) JsonPath.read(typesBody, "$.data.list[0].dictType")).isEqualTo("s6_color");
    assertThat((String) JsonPath.read(typesBody, "$.data.list[0].dictName")).isEqualTo("S6 颜色");

    Map<String, Object> updateType = new LinkedHashMap<>(typeRequest);
    updateType.put("dictName", "S6 颜色改");
    String updatedTypeBody =
        okBody(perform(put("/system/dicts/types/{id}", typeId), admin, updateType));
    assertThat((String) JsonPath.read(updatedTypeBody, "$.data.dictName")).isEqualTo("S6 颜色改");

    Map<String, Object> red = dataRequest("s6_color", "红色", "RED", 10, 1, 0);
    String redBody = okBody(perform(post("/system/dicts/data"), admin, red));
    String redId = JsonPath.read(redBody, "$.data.id");
    Map<String, Object> green = dataRequest("s6_color", "绿色", "GREEN", 5, 0, 0);
    String greenBody = okBody(perform(post("/system/dicts/data"), admin, green));
    String greenId = JsonPath.read(greenBody, "$.data.id");

    MvcResult duplicateValue = perform(post("/system/dicts/data"), admin, red);
    assertStandardError(duplicateValue, 400);
    assertThat(messageOf(duplicateValue)).contains("已存在");

    // Options return only enabled data ordered by sortNo (green is disabled).
    String options =
        okBody(perform(get("/system/dicts/options/{dictType}", "s6_color"), admin, null));
    assertThat((List<String>) JsonPath.read(options, "$.data[*].dictValue")).containsExactly("RED");

    String dataBody =
        okBody(
            mockMvc
                .perform(
                    get("/system/dicts/data")
                        .param("dictType", "s6_color")
                        .param("page", "1")
                        .param("size", "10")
                        .param("sortBy", "sortNo")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(dataBody, "$.data.total")).isEqualTo(2);
    assertThat((List<String>) JsonPath.read(dataBody, "$.data.list[*].dictValue"))
        .containsExactly("GREEN", "RED");
    assertThat((String) JsonPath.read(dataBody, "$.data.list[0].dictType")).isEqualTo("s6_color");

    String filteredData =
        okBody(
            mockMvc
                .perform(
                    get("/system/dicts/data")
                        .param("dictType", "s6_color")
                        .param("keyword", "红")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(filteredData, "$.data.total")).isEqualTo(1);

    Map<String, Object> updateRed = dataRequest("s6_color", "红色改", "RED", 10, 1, 0);
    updateRed.put("remark", "updated");
    String updatedData = okBody(perform(put("/system/dicts/data/{id}", redId), admin, updateRed));
    assertThat((String) JsonPath.read(updatedData, "$.data.dictLabel")).isEqualTo("红色改");

    MvcResult deleteTypeWithData = perform(delete("/system/dicts/types/{id}", typeId), admin, null);
    assertStandardError(deleteTypeWithData, 400);
    assertThat(messageOf(deleteTypeWithData)).contains("存在字典数据");

    okBody(perform(delete("/system/dicts/data/{id}", greenId), admin, null));
    okBody(perform(delete("/system/dicts/data/{id}", redId), admin, null));
    okBody(perform(delete("/system/dicts/types/{id}", typeId), admin, null));

    MvcResult deletedType = perform(get("/system/dicts/types/{id}", typeId), admin, null);
    assertStandardError(deletedType, 404);
    String afterDeleteOptions =
        okBody(perform(get("/system/dicts/options/{dictType}", "s6_color"), admin, null));
    assertThat((List<Object>) JsonPath.read(afterDeleteOptions, "$.data")).isEmpty();
  }

  @Test
  void configCrudSupportsPagingSortingAndFilters() throws Exception {
    String admin = adminToken();
    String idA = createConfig(admin, "s6-config-a", "A 配置", "va", 0);
    String idB = createConfig(admin, "s6-config-b", "B 配置", "vb", 1);
    String idC = createConfig(admin, "s6-config-c", "C 配置", "vc", 0);

    String page1 =
        okBody(
            mockMvc
                .perform(
                    get("/system/configs")
                        .param("page", "1")
                        .param("size", "2")
                        .param("keyword", "s6-config")
                        .param("sortBy", "configKey")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(page1, "$.data.total")).isEqualTo(3);
    assertThat((List<String>) JsonPath.read(page1, "$.data.list[*].configKey"))
        .containsExactly("s6-config-a", "s6-config-b");
    assertThat((String) JsonPath.read(page1, "$.data.list[0].configKey")).isEqualTo("s6-config-a");

    String page2 =
        okBody(
            mockMvc
                .perform(
                    get("/system/configs")
                        .param("page", "2")
                        .param("size", "2")
                        .param("keyword", "s6-config")
                        .param("sortBy", "configKey")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((List<String>) JsonPath.read(page2, "$.data.list[*].configKey"))
        .containsExactly("s6-config-c");

    String systemOnly =
        okBody(
            mockMvc
                .perform(
                    get("/system/configs")
                        .param("keyword", "s6-config")
                        .param("isSystem", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(systemOnly, "$.data.total")).isEqualTo(1);
    assertThat((String) JsonPath.read(systemOnly, "$.data.list[0].configKey"))
        .isEqualTo("s6-config-b");

    String byKey =
        okBody(
            mockMvc
                .perform(
                    get("/system/configs")
                        .param("keyword", "config-b")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(byKey, "$.data.total")).isEqualTo(1);

    Map<String, Object> updateB = configRequest("s6-config-b", "B 配置改", "vb2", 1);
    updateB.put("remark", "updated");
    String updated = okBody(perform(put("/system/configs/{id}", idB), admin, updateB));
    assertThat((String) JsonPath.read(updated, "$.data.configName")).isEqualTo("B 配置改");
    assertThat((String) JsonPath.read(updated, "$.data.configValue")).isEqualTo("vb2");

    // Duplicate config key is rejected with the backend message.
    MvcResult duplicate =
        perform(
            put("/system/configs/{id}", idC), admin, configRequest("s6-config-a", "冲突", "x", 0));
    assertStandardError(duplicate, 400);
    assertThat(messageOf(duplicate)).contains("参数键已存在");

    MvcResult tooLong =
        perform(
            post("/system/configs"),
            admin,
            configRequest("s6-config-long", "长配置", "x".repeat(2001), 0));
    assertStandardError(tooLong, 400);

    okBody(perform(delete("/system/configs/{id}", idA), admin, null));
    assertStandardError(perform(get("/system/configs/{id}", idA), admin, null), 404);
    String remaining =
        okBody(
            mockMvc
                .perform(
                    get("/system/configs")
                        .param("keyword", "s6-config")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(remaining, "$.data.total")).isEqualTo(2);
  }

  @Test
  void auditAndLoginLogsArePagedFilteredAndTenantScoped() throws Exception {
    String admin = adminToken();
    insertAudit(
        9_600_101L,
        1L,
        "s6-trace-1",
        "s6_audit_a",
        1001L,
        1,
        40L,
        LocalDateTime.of(2026, 1, 1, 10, 0, 1));
    insertAudit(
        9_600_102L,
        1L,
        "s6-trace-2",
        "s6_audit_b",
        1002L,
        1,
        50L,
        LocalDateTime.of(2026, 1, 1, 10, 0, 2));
    insertAudit(
        9_600_103L,
        1L,
        "s6-trace-3",
        "s6_audit_c",
        1003L,
        0,
        60L,
        LocalDateTime.of(2026, 1, 1, 10, 0, 3));
    insertAudit(
        9_600_104L,
        1L,
        "s6-trace-4",
        "s6_audit_d",
        1004L,
        1,
        70L,
        LocalDateTime.of(2026, 1, 1, 10, 0, 4));
    insertAudit(
        9_600_901L,
        OTHER_TENANT_ID,
        "s6-trace-other",
        "s6_audit_other",
        9001L,
        1,
        10L,
        LocalDateTime.of(2026, 1, 1, 10, 0, 1));

    String auditPage1 =
        okBody(
            mockMvc
                .perform(
                    get("/system/audit-logs")
                        .param("page", "1")
                        .param("size", "2")
                        .param("module", "s6-test")
                        .param("sortBy", "createdAt")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(auditPage1, "$.data.total")).isEqualTo(4);
    assertThat((List<String>) JsonPath.read(auditPage1, "$.data.list[*].username"))
        .containsExactly("s6_audit_a", "s6_audit_b");
    assertThat((List<Object>) JsonPath.read(auditPage1, "$.data.list[*].username"))
        .doesNotContain("s6_audit_other");

    String auditPage2 =
        okBody(
            mockMvc
                .perform(
                    get("/system/audit-logs")
                        .param("page", "2")
                        .param("size", "2")
                        .param("module", "s6-test")
                        .param("sortBy", "createdAt")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((List<String>) JsonPath.read(auditPage2, "$.data.list[*].username"))
        .containsExactly("s6_audit_c", "s6_audit_d");

    assertThat(totalAuditLogs(admin, "module", "s6-test", "username", "s6_audit_b")).isEqualTo(1);
    assertThat(totalAuditLogs(admin, "module", "s6-test", "userId", "1002")).isEqualTo(1);
    assertThat(totalAuditLogs(admin, "module", "s6-test", "success", "0")).isEqualTo(1);
    String range =
        okBody(
            mockMvc
                .perform(
                    get("/system/audit-logs")
                        .param("module", "s6-test")
                        .param("startTime", "2026-01-01 10:00:02")
                        .param("endTime", "2026-01-01 10:00:03")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(range, "$.data.total")).isEqualTo(2);
    assertThat((List<String>) JsonPath.read(range, "$.data.list[*].username"))
        .contains("s6_audit_b", "s6_audit_c");

    MvcResult badTime =
        mockMvc
            .perform(
                get("/system/audit-logs")
                    .param("startTime", "not-a-time")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
            .andReturn();
    assertStandardError(badTime, 400);
    assertThat(messageOf(badTime)).contains("时间格式");

    insertLogin(9_610_101L, 1L, "s6_login_a", 1, "S6-登录成功", LocalDateTime.of(2026, 1, 1, 11, 0, 1));
    insertLogin(9_610_102L, 1L, "s6_login_b", 0, "S6-密码错误", LocalDateTime.of(2026, 1, 1, 11, 0, 2));
    insertLogin(9_610_103L, 1L, "s6_login_c", 1, "S6-登录成功", LocalDateTime.of(2026, 1, 1, 11, 0, 3));
    insertLogin(
        9_610_901L,
        OTHER_TENANT_ID,
        "s6_login_other",
        1,
        "S6-登录成功",
        LocalDateTime.of(2026, 1, 1, 11, 0, 1));

    String loginPage =
        okBody(
            mockMvc
                .perform(
                    get("/system/login-logs")
                        .param("page", "1")
                        .param("size", "2")
                        .param("sortBy", "createdAt")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    // Other tests may have created tenant-1 admin login logs; filter by our username prefix.
    String loginMine =
        okBody(
            mockMvc
                .perform(
                    get("/system/login-logs")
                        .param("page", "1")
                        .param("size", "2")
                        .param("username", "s6_login_")
                        .param("sortBy", "createdAt")
                        .param("sortOrder", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(loginMine, "$.data.total")).isEqualTo(3);
    assertThat((List<String>) JsonPath.read(loginMine, "$.data.list[*].username"))
        .containsExactly("s6_login_a", "s6_login_b");
    assertThat((List<String>) JsonPath.read(loginPage, "$.data.list[*].username"))
        .doesNotContain("s6_login_other");

    String loginFailed =
        okBody(
            mockMvc
                .perform(
                    get("/system/login-logs")
                        .param("username", "s6_login_")
                        .param("success", "0")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((Integer) JsonPath.read(loginFailed, "$.data.total")).isEqualTo(1);
    assertThat((String) JsonPath.read(loginFailed, "$.data.list[0].username"))
        .isEqualTo("s6_login_b");

    String loginRange =
        okBody(
            mockMvc
                .perform(
                    get("/system/login-logs")
                        .param("username", "s6_login_")
                        .param("startTime", "2026-01-01 11:00:02")
                        .param("endTime", "2026-01-01 11:00:03")
                        .param("sortBy", "createdAt")
                        .param("sortOrder", "desc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andReturn());
    assertThat((List<String>) JsonPath.read(loginRange, "$.data.list[*].username"))
        .containsExactly("s6_login_c", "s6_login_b");
  }

  @Test
  void userListRespectsDataScopeByDepartment() throws Exception {
    String admin = adminToken();
    String deptA = createDept(admin, "S6-数据范围-A", 1L);
    String deptA1 = createDept(admin, "S6-数据范围-A1", Long.parseLong(deptA));
    String deptB = createDept(admin, "S6-数据范围-B", 1L);
    long deptAId = Long.parseLong(deptA);
    long deptA1Id = Long.parseLong(deptA1);
    long deptBId = Long.parseLong(deptB);

    long userListPerm = permissionId(admin, "system:user:list");
    String deptRole = createRole(admin, "S6_SCOPE_DEPT", "S6 本部门", "2");
    String childRole = createRole(admin, "S6_SCOPE_CHILD", "S6 本部门下级", "3");
    String selfRole = createRole(admin, "S6_SCOPE_SELF", "S6 仅本人", "4");
    String customRole = createRole(admin, "S6_SCOPE_CUSTOM", "S6 自定义", "5");
    assignPermissions(admin, deptRole, List.of(userListPerm));
    assignPermissions(admin, childRole, List.of(userListPerm));
    assignPermissions(admin, selfRole, List.of(userListPerm));
    assignPermissions(admin, customRole, List.of(userListPerm));
    assignDepts(admin, customRole, List.of(deptBId));

    String userDept = "s6_scope_dept";
    String userChild = "s6_scope_child";
    String userSelf = "s6_scope_self";
    String userCustom = "s6_scope_custom";
    createUser(admin, userDept, "Scope@123", deptAId, List.of(Long.parseLong(deptRole)));
    createUser(admin, userChild, "Scope@123", deptAId, List.of(Long.parseLong(childRole)));
    createUser(admin, userSelf, "Scope@123", deptAId, List.of(Long.parseLong(selfRole)));
    createUser(admin, userCustom, "Scope@123", 1L, List.of(Long.parseLong(customRole)));

    createUser(admin, "s6_target_a", "Scope@123", deptAId, List.of());
    createUser(admin, "s6_target_a1", "Scope@123", deptA1Id, List.of());
    createUser(admin, "s6_target_b", "Scope@123", deptBId, List.of());
    String selfOwnedId = createUser(admin, "s6_target_selfowned", "Scope@123", deptBId, List.of());
    Long selfUserId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM sys_user WHERE username = 's6_scope_self'", Long.class);
    jdbcTemplate.update(
        "UPDATE sys_user SET created_by = ? WHERE id = ?", selfUserId, Long.parseLong(selfOwnedId));

    String deptToken = loginAccess(userDept, "Scope@123", null);
    String childToken = loginAccess(userChild, "Scope@123", null);
    String selfToken = loginAccess(userSelf, "Scope@123", null);
    String customToken = loginAccess(userCustom, "Scope@123", null);

    List<String> adminNames = userNames(admin);
    assertThat(adminNames)
        .contains("s6_target_a", "s6_target_a1", "s6_target_b", "s6_target_selfowned");

    List<String> deptNames = userNames(deptToken);
    assertThat(deptNames)
        .contains("s6_target_a")
        .doesNotContain("s6_target_a1", "s6_target_b", "s6_target_selfowned");

    List<String> childNames = userNames(childToken);
    assertThat(childNames)
        .contains("s6_target_a", "s6_target_a1")
        .doesNotContain("s6_target_b", "s6_target_selfowned", "s6_target_a1x");

    List<String> customNames = userNames(customToken);
    assertThat(customNames).contains("s6_target_b").doesNotContain("s6_target_a", "s6_target_a1");

    List<String> selfNames = userNames(selfToken);
    assertThat(selfNames)
        .contains("s6_target_selfowned")
        .doesNotContain("s6_target_a", "s6_target_a1", "s6_target_b");
  }

  @Test
  void newAdminEndpointsDenyUsersWithoutPermissions() throws Exception {
    String admin = adminToken();
    String roleId = createRole(admin, "S6_NOPERM", "S6 无权限角色", null);
    createUser(admin, "s6_noperm", "NoPerm@123", 1L, List.of(Long.parseLong(roleId)));
    String token = loginAccess("s6_noperm", "NoPerm@123", null);

    for (String path :
        List.of(
            "/system/dicts/types", "/system/configs", "/system/audit-logs", "/system/login-logs")) {
      MvcResult result = perform(get(path), token, null);
      assertStandardError(result, 403);
    }
  }

  // ------------------------------------------------------------------ helpers

  private Map<String, Object> dataRequest(
      String dictType, String label, String value, int sortNo, int status, int isDefault) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("dictType", dictType);
    payload.put("dictLabel", label);
    payload.put("dictValue", value);
    payload.put("cssClass", "info");
    payload.put("isDefault", isDefault);
    payload.put("sortNo", sortNo);
    payload.put("status", status);
    return payload;
  }

  private String createConfig(String admin, String key, String name, String value, int isSystem)
      throws Exception {
    String body =
        okBody(perform(post("/system/configs"), admin, configRequest(key, name, value, isSystem)));
    return JsonPath.read(body, "$.data.id");
  }

  private Map<String, Object> configRequest(String key, String name, String value, int isSystem) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("configKey", key);
    payload.put("configName", name);
    payload.put("configValue", value);
    payload.put("isSystem", isSystem);
    return payload;
  }

  private void insertAudit(
      long id,
      long tenantId,
      String traceId,
      String username,
      long userId,
      int success,
      long durationMs,
      LocalDateTime createdAt) {
    jdbcTemplate.update(
        "INSERT INTO sys_audit_log (id, tenant_id, trace_id, user_id, username, module, resource, action, "
            + "http_method, request_uri, success, duration_ms, created_at, deleted) "
            + "VALUES (?, ?, ?, ?, ?, 's6-test', 's6-resource', 's6-action', 'POST', '/s6', ?, ?, ?, 0)",
        id,
        tenantId,
        traceId,
        userId,
        username,
        success,
        durationMs,
        Timestamp.valueOf(createdAt));
  }

  private void insertLogin(
      long id,
      long tenantId,
      String username,
      int success,
      String message,
      LocalDateTime createdAt) {
    jdbcTemplate.update(
        "INSERT INTO sys_login_log (id, tenant_id, user_id, username, login_type, success, message, created_at, deleted) "
            + "VALUES (?, ?, 1, ?, 'PASSWORD', ?, ?, ?, 0)",
        id,
        tenantId,
        username,
        success,
        message,
        Timestamp.valueOf(createdAt));
  }

  private int totalAuditLogs(String admin, String... pairs) throws Exception {
    var builder = get("/system/audit-logs").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin);
    for (int i = 0; i + 1 < pairs.length; i += 2) {
      builder.param(pairs[i], pairs[i + 1]);
    }
    String body = okBody(mockMvc.perform(builder).andReturn());
    return (Integer) JsonPath.read(body, "$.data.total");
  }

  private List<String> userNames(String token) throws Exception {
    String body = okBody(perform(get("/system/users"), token, null));
    return JsonPath.read(body, "$.data[*].username");
  }

  private long permissionId(String admin, String code) throws Exception {
    String body = okBody(perform(get("/system/permissions?module=system"), admin, null));
    List<Map<String, Object>> rows = JsonPath.read(body, "$.data[*]");
    return rows.stream()
        .filter(row -> code.equals(row.get("permissionCode")))
        .map(row -> Long.parseLong(String.valueOf(row.get("id"))))
        .findFirst()
        .orElseThrow();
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
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(expectedStatus);
    String raw = result.getResponse().getContentAsString();
    @SuppressWarnings("unchecked")
    Map<String, Object> body = jsonMapper.readValue(raw, Map.class);
    assertThat(body).containsKeys("code", "message", "data", "traceId");
    assertThat(body.get("code")).isEqualTo(expectedStatus);
    assertThat((String) body.get("message")).isNotBlank();
  }

  private String messageOf(MvcResult result) throws Exception {
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    return String.valueOf(body.get("message"));
  }

  private String adminToken() throws Exception {
    return loginAccess("admin", "Admin@123456", null);
  }

  private String loginAccess(String username, String password, String tenantCode) throws Exception {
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
    MvcResult result = perform(post("/auth/login"), null, payload);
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
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("parentId", parentId);
    payload.put("deptName", name);
    payload.put("sortNo", 10);
    String body = okBody(perform(post("/system/depts"), admin, payload));
    return JsonPath.read(body, "$.data.id");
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

  private void assignPermissions(String admin, String roleId, List<Long> permissionIds)
      throws Exception {
    MvcResult result =
        perform(
            put("/system/roles/{id}/permissions", roleId),
            admin,
            Map.of("permissionIds", permissionIds));
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
  }

  private void assignDepts(String admin, String roleId, List<Long> deptIds) throws Exception {
    MvcResult result =
        perform(put("/system/roles/{id}/depts", roleId), admin, Map.of("deptIds", deptIds));
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
  }

  private void cleanupFixtures() {
    jdbcTemplate.update(
        "DELETE FROM sys_role_dept WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S6_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S6_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S6_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S6_%') "
            + "OR user_id IN (SELECT id FROM sys_user WHERE username LIKE 's6_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's6_%'");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S6_%'");
    jdbcTemplate.update("DELETE FROM sys_dept WHERE dept_name LIKE 'S6-%'");
    jdbcTemplate.update("DELETE FROM sys_dict_data WHERE dict_type LIKE 's6_%'");
    jdbcTemplate.update("DELETE FROM sys_dict_type WHERE dict_type LIKE 's6_%'");
    jdbcTemplate.update("DELETE FROM sys_config WHERE config_key LIKE 's6-%'");
    jdbcTemplate.update("DELETE FROM sys_audit_log WHERE module = 's6-test'");
    jdbcTemplate.update("DELETE FROM sys_login_log WHERE username LIKE 's6_%'");
  }
}
