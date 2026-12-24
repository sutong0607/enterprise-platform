package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.enterprise.platform.common.web.TraceContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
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

/**
 * Stage 14 security regression pack: response headers/HSTS, field encryption at rest + audit
 * masking, SQL injection attempts, stateless Bearer-only auth (CSRF surface), and horizontal
 * authorization (a role with no permissions is denied across report/file/billing/KB/CRM/workflow).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage14SecurityIntegrationTests {

  private static final String PASSWORD = "Stage14@123";

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private AuthStore authStore;

  private String adminToken;
  private final String suffix = Long.toString(System.currentTimeMillis() % 1_000_000_000L);

  @BeforeEach
  void setUp() throws Exception {
    cleanState();
    adminToken = loginAccess("admin", "Admin@123456");
  }

  @AfterEach
  void tearDown() {
    cleanState();
  }

  private void cleanState() {
    TraceContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's14_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's14_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S14_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S14_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S14_%'");
    jdbcTemplate.update("DELETE FROM crm_customer WHERE customer_no LIKE 'S14-%'");
    jdbcTemplate.update(
        "DELETE FROM sys_audit_log WHERE module = 'crm' AND action = 'customer-create'");
    jdbcTemplate.update("DELETE FROM report_dataset WHERE dataset_name LIKE 'S14 %'");
  }

  // ------------------------------------------------------------------ 1. headers / HSTS

  @Test
  void securityHeadersArePresentAndHstsOnlyOnHttps() throws Exception {
    MvcResult plain = mockMvc.perform(get("/auth/captcha")).andReturn();
    assertThat(plain.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    assertThat(plain.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY");
    assertThat(plain.getResponse().getHeader("Referrer-Policy")).isEqualTo("no-referrer");
    assertThat(plain.getResponse().getHeader("Permissions-Policy")).contains("geolocation=()");
    assertThat(plain.getResponse().getHeader("Content-Security-Policy"))
        .contains("default-src 'none'");
    assertThat(plain.getResponse().getHeader("Strict-Transport-Security")).isNull();

    MvcResult https =
        mockMvc.perform(get("/auth/captcha").header("X-Forwarded-Proto", "https")).andReturn();
    assertThat(https.getResponse().getHeader("Strict-Transport-Security"))
        .contains("max-age=31536000")
        .contains("includeSubDomains");

    // Error responses still carry the headers (defense in depth, no bypass by status).
    MvcResult unauthorised = mockMvc.perform(get("/auth/me")).andReturn();
    assertThat(unauthorised.getResponse().getStatus()).isEqualTo(401);
    assertThat(unauthorised.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
  }

  // ------------------------------------------------------------------ 2. field encryption +
  // masking

  @Test
  void mobileIsEncryptedAtRestDecryptedForApiAndPhoneMaskedInAuditLog() throws Exception {
    String username = "s14_enc_" + suffix;
    String rawMobile = "13812345678";
    Map<String, Object> user = new LinkedHashMap<>();
    user.put("username", username);
    user.put("password", PASSWORD);
    user.put("nickname", "S14 加密用户");
    user.put("deptId", 1L);
    user.put("roleIds", List.of());
    user.put("mobile", rawMobile);
    String created = okBody(perform(post("/system/users"), adminToken, user));
    assertThat(JsonPath.<String>read(created, "$.data.mobile")).isEqualTo(rawMobile);

    String stored =
        jdbcTemplate.queryForObject(
            "SELECT mobile FROM sys_user WHERE username = ?", String.class, username);
    assertThat(stored).startsWith("enc:v1:").doesNotContain(rawMobile);
    // ciphertext is non-deterministic (random IV) — querying by plaintext cannot match
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE mobile = ?", Integer.class, rawMobile))
        .isZero();

    String list =
        okBody(perform(get("/system/users").param("keyword", username), adminToken, null));
    List<Map<String, Object>> rows = JsonPath.read(list, "$.data");
    assertThat(rows).anySatisfy(row -> assertThat(row.get("mobile")).isEqualTo(rawMobile));

    // CRM customer create is @AuditLog: phone must be masked before persistence (no plaintext).
    String customerNo = "S14-MASK-" + suffix;
    Map<String, Object> customer = new LinkedHashMap<>();
    customer.put("customerNo", customerNo);
    customer.put("customerName", "S14 脱敏客户");
    customer.put("phone", "13912345678");
    okBody(perform(post("/crm/customers"), adminToken, customer));
    waitUntil(
        () ->
            jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM sys_audit_log WHERE action = 'customer-create' AND resource = 'crm_customer' AND request_params LIKE ?",
                    Integer.class,
                    "%" + customerNo + "%")
                > 0,
        "customer-create audit row");

    Map<String, Object> audit =
        jdbcTemplate.queryForMap(
            "SELECT request_params FROM sys_audit_log WHERE action = 'customer-create' AND request_params LIKE ? ORDER BY id DESC LIMIT 1",
            "%" + customerNo + "%");
    String params = String.valueOf(audit.get("request_params"));
    assertThat(params).doesNotContain("13912345678").contains("***");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE request_params LIKE '%13912345678%'",
                Integer.class))
        .isZero();
  }

  // ------------------------------------------------------------------ 3. injection attempts

  @Test
  void sqlInjectionAttemptsAreRejectedOrHarmless() throws Exception {
    long customersBefore =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM crm_customer", Long.class);

    // sortBy is whitelisted; a stacked/DDL payload cannot alter the schema or drop data.
    MvcResult sorted =
        perform(
            get("/crm/customers")
                .param("sortBy", "id desc; drop table crm_customer")
                .param("sortOrder", "desc"),
            adminToken,
            null);
    assertThat(sorted.getResponse().getStatus()).isIn(200, 400);
    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM crm_customer", Long.class))
        .isEqualTo(customersBefore);
    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM crm_customer", Long.class))
        .isEqualTo(customersBefore == 0 ? 0L : customersBefore);

    // keyword is bound as a parameter: classic tautology returns no rows, never the whole table.
    MvcResult keyword =
        perform(get("/crm/customers").param("keyword", "' OR 1=1 --"), adminToken, null);
    assertThat(keyword.getResponse().getStatus()).isEqualTo(200);
    Object keywordTotal = JsonPath.read(keyword.getResponse().getContentAsString(), "$.data.total");
    assertThat(((Number) keywordTotal).intValue())
        .isLessThanOrEqualTo((int) customersBefore)
        .isZero();

    // Global search keyword is also parameter-bound.
    MvcResult search = perform(get("/search").param("keyword", "' OR 1=1 --"), adminToken, null);
    assertThat(search.getResponse().getStatus()).isEqualTo(200);
    assertThat(search.getResponse().getContentAsString())
        .doesNotContain("sys_user")
        .doesNotContain("admin@example.com");

    // Report dataset guard rejects UNION / cross-table exfiltration templates before execution.
    Map<String, Object> malicious = new LinkedHashMap<>();
    malicious.put("datasetName", "S14 SQLi dataset " + suffix);
    malicious.put("sqlTemplate", "SELECT id FROM crm_customer UNION SELECT id FROM sys_user");
    malicious.put("params", List.of());
    malicious.put("fields", List.of());
    MvcResult unionDataset = perform(post("/report/datasets"), adminToken, malicious);
    assertThat(unionDataset.getResponse().getStatus()).isEqualTo(400);

    // Second-order: a stored dataset whose template tries a comment/stacked statement is rejected.
    malicious.put("datasetName", "S14 SQLi dataset 2 " + suffix);
    malicious.put("sqlTemplate", "SELECT id FROM crm_customer; DELETE FROM crm_customer");
    assertThat(perform(post("/report/datasets"), adminToken, malicious).getResponse().getStatus())
        .isEqualTo(400);

    // /system/users list does not accept a keyword filter at all (package-level @PreAuthorize
    // only), so there is no keyword SQL surface there; the sort whitelist is the only ordering
    // input.
  }

  // ------------------------------------------------------------------ 4. CSRF surface

  @Test
  void apiIsStatelessBearerOnlySoCookiesDoNotAuthenticateAndNoCookieIsIssued() throws Exception {
    // A cookie alone (even a forged session id) must not authenticate: no session is created.
    MvcResult cookieOnly =
        mockMvc
            .perform(get("/auth/me").cookie(new Cookie("JSESSIONID", "forged-session")))
            .andReturn();
    assertThat(cookieOnly.getResponse().getStatus()).isEqualTo(401);
    assertThat(cookieOnly.getResponse().getHeader("Set-Cookie")).isNull();

    // Login (valid captcha) succeeds with a Bearer access token and issues no cookies.
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", "admin");
    payload.put("password", "Admin@123456");
    payload.put("uuid", uuid);
    payload.put("code", "ab12");
    MvcResult login = perform(post("/auth/login"), null, payload);
    assertThat(login.getResponse().getStatus()).isEqualTo(200);
    assertThat(login.getResponse().getHeader("Set-Cookie")).isNull();
    String token = JsonPath.read(login.getResponse().getContentAsString(), "$.data.accessToken");
    assertThat(
            mockMvc
                .perform(get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(200);
  }

  // ------------------------------------------------------------------ 5. horizontal authorization

  @Test
  void noPermissionRoleIsDeniedAcrossReportFileBillingKbCrmWorkflow() throws Exception {
    Map<String, Object> role = new LinkedHashMap<>();
    role.put("roleCode", "S14_NO_PERM_" + suffix);
    role.put("roleName", "S14 无权限角色");
    String roleBody = okBody(perform(post("/system/roles"), adminToken, role));
    String roleId = JsonPath.read(roleBody, "$.data.id");

    String username = "s14_noperm_" + suffix;
    Map<String, Object> user = new LinkedHashMap<>();
    user.put("username", username);
    user.put("password", PASSWORD);
    user.put("nickname", username);
    user.put("deptId", 1L);
    user.put("roleIds", List.of(roleId));
    okBody(perform(post("/system/users"), adminToken, user));
    String limited = loginAccess(username, PASSWORD);

    List<String> deniedPaths =
        List.of(
            "/report/datasets",
            "/report/dashboards/available",
            "/files",
            "/billing/bills",
            "/billing/plans",
            "/kb/spaces",
            "/crm/customers",
            "/workflow/tasks/todo");
    for (String path : deniedPaths) {
      MvcResult denied = perform(get(path), limited, null);
      assertThat(denied.getResponse().getStatus())
          .as("GET %s without permission", path)
          .isEqualTo(403);
    }

    // The same endpoints remain available to the SUPER_ADMIN token.
    assertThat(perform(get("/billing/bills"), adminToken, null).getResponse().getStatus())
        .isEqualTo(200);
    assertThat(perform(get("/report/datasets"), adminToken, null).getResponse().getStatus())
        .isEqualTo(200);
  }

  // ------------------------------------------------------------------ helpers

  private MvcResult perform(
      MockHttpServletRequestBuilder builder, String accessToken, Object payload) throws Exception {
    if (accessToken != null) {
      builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
    if (payload != null) {
      builder
          .contentType(MediaType.APPLICATION_JSON)
          .content(jsonMapper.writeValueAsString(payload));
    }
    return mockMvc.perform(builder).andReturn();
  }

  private String okBody(MvcResult result) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(200);
    String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    @SuppressWarnings("unchecked")
    Map<String, Object> body = jsonMapper.readValue(raw, Map.class);
    assertThat(body.get("code")).isEqualTo(0);
    return raw;
  }

  private String loginAccess(String username, String password) throws Exception {
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("uuid", uuid);
    payload.put("code", "ab12");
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

  private void waitUntil(BooleanSupplier condition, String what) throws Exception {
    long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
    while (System.nanoTime() < deadline) {
      if (condition.getAsBoolean()) return;
      Thread.sleep(50);
    }
    throw new AssertionError("timed out waiting for " + what);
  }
}
