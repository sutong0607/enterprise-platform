package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.admin.service.LogRetentionService;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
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

/**
 * Stage 14 data protection: tenant destruction (archive -> soft delete -> physical purge) and log
 * retention cleanup (audit 180d / login 90d windows, batched deletes).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage14DataProtectionTests {

  private static final long PURGE_TENANT_ID = 19102L;
  private static final long PURGE_USER_ID = 19101L;

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private AuthStore authStore;

  private String adminToken;

  @BeforeEach
  void setUp() throws Exception {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanPurgeFixture();
    adminToken = loginAccess("admin", "Admin@123456");
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanPurgeFixture();
  }

  private void cleanPurgeFixture() {
    jdbcTemplate.update("DELETE FROM sys_tenant_archive WHERE tenant_id = ?", PURGE_TENANT_ID);
    jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ?", PURGE_TENANT_ID);
    jdbcTemplate.update("DELETE FROM sys_tenant WHERE id = ?", PURGE_TENANT_ID);
  }

  @Test
  void tenantDestructionArchivesThenPhysicallyPurgesAndKeepsTheDefaultTenant() throws Exception {
    jdbcTemplate.update(
        "INSERT INTO sys_tenant (id, tenant_id, tenant_code, tenant_name, status, expire_at) VALUES (?, ?, ?, ?, 1, ?)",
        PURGE_TENANT_ID,
        PURGE_TENANT_ID,
        "s14-purge",
        "S14 待销毁租户",
        "2099-12-31 23:59:59.000");
    jdbcTemplate.update(
        "INSERT INTO sys_user (id, tenant_id, username, password, nickname, status) VALUES (?, ?, ?, ?, ?, 1)",
        PURGE_USER_ID,
        PURGE_TENANT_ID,
        "s14_purge_user",
        "$2a$10$ilBaRYtUn3ZPx37oVpTngO9gEIGjjV2rROcwYZ7WRDgwW6atwGNNu",
        "S14 待销毁用户");

    // Default tenant is protected.
    MvcResult defaultTenant =
        perform(post("/system/tenants/1/purge"), adminToken, Map.of("reason", "must be rejected"));
    assertThat(defaultTenant.getResponse().getStatus()).isEqualTo(400);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_tenant WHERE id = 1", Integer.class))
        .isEqualTo(1);

    // Unknown tenant -> 404.
    MvcResult missing =
        perform(post("/system/tenants/999999/purge"), adminToken, Map.of("reason", "not found"));
    assertThat(missing.getResponse().getStatus()).isEqualTo(404);

    // Missing reason -> 400.
    MvcResult noReason =
        perform(post("/system/tenants/" + PURGE_TENANT_ID + "/purge"), adminToken, Map.of());
    assertThat(noReason.getResponse().getStatus()).isEqualTo(400);

    // Destructive call: archive then soft delete then physical purge.
    MvcResult purged =
        perform(
            post("/system/tenants/" + PURGE_TENANT_ID + "/purge"),
            adminToken,
            Map.of("reason", "Stage 14 purge integration test"));
    assertThat(purged.getResponse().getStatus())
        .as(purged.getResponse().getContentAsString())
        .isEqualTo(200);
    String body = purged.getResponse().getContentAsString();
    assertThat(JsonPath.<String>read(body, "$.data.tenantCode")).isEqualTo("s14-purge");
    assertThat(JsonPath.<Integer>read(body, "$.data.totalArchivedRows")).isGreaterThanOrEqualTo(2);
    Map<String, Object> counts = JsonPath.read(body, "$.data.tableCounts");
    assertThat(counts).containsKey("sys_user").containsKey("sys_tenant");
    String archiveId = JsonPath.<Object>read(body, "$.data.archiveId").toString();

    // Physical cleanup: no tenant-scoped rows remain anywhere (including the tenant row).
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE tenant_id = ?",
                Integer.class,
                PURGE_TENANT_ID))
        .isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_tenant WHERE id = ?", Integer.class, PURGE_TENANT_ID))
        .isZero();

    // Archive survives with the rows needed for legal/audit retention.
    Map<String, Object> archive =
        jdbcTemplate.queryForMap(
            "SELECT tenant_code, archive_json, table_counts_json, status, created_by, created_at FROM sys_tenant_archive WHERE id = ?",
            Long.parseLong(archiveId));
    assertThat(archive.get("tenant_code")).isEqualTo("s14-purge");
    assertThat(String.valueOf(archive.get("archive_json")))
        .contains("s14_purge_user")
        .contains("S14 待销毁租户");
    assertThat(String.valueOf(archive.get("table_counts_json"))).contains("sys_user");
    assertThat(archive.get("status")).isEqualTo("ARCHIVED");
    assertThat(archive.get("created_by")).isNotNull();
    assertThat(archive.get("created_at")).isNotNull();

    // Audit row records the destructive action with traceId.
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'system' AND action = 'tenant-purge' AND request_uri LIKE ?",
                Integer.class,
                "%" + PURGE_TENANT_ID + "/purge%"))
        .isGreaterThanOrEqualTo(1);

    // A role without system:tenant:delete cannot call the destructive endpoint.
    // (Already covered by the no-permission role matrix in Stage14SecurityIntegrationTests.)
  }

  @Test
  void logRetentionDeletesOnlyRowsOlderThanTheConfiguredWindow() {
    long oldLoginId = 9_140_000_001L;
    long newLoginId = 9_140_000_002L;
    LocalDateTime now = LocalDateTime.now();
    jdbcTemplate.update("DELETE FROM sys_login_log WHERE id IN (?, ?)", oldLoginId, newLoginId);
    jdbcTemplate.update(
        "INSERT INTO sys_login_log (id, tenant_id, user_id, username, created_at, updated_at) VALUES (?, 1, 1, 's14_old_login', ?, ?)",
        oldLoginId,
        now.minusDays(400),
        now);
    jdbcTemplate.update(
        "INSERT INTO sys_login_log (id, tenant_id, user_id, username, created_at, updated_at) VALUES (?, 1, 1, 's14_new_login', ?, ?)",
        newLoginId,
        now,
        now);

    LogRetentionService service = new LogRetentionService(jdbcTemplate, false, 180, 90, 5000);
    Map<String, Integer> deleted = service.cleanup();
    assertThat(deleted.get("sys_login_log")).isGreaterThanOrEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE id = ?", Integer.class, oldLoginId))
        .isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE id = ?", Integer.class, newLoginId))
        .isEqualTo(1);

    // Sweep is idempotent: a second run deletes nothing more from our fixtures.
    service.cleanup();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE id = ?", Integer.class, newLoginId))
        .isEqualTo(1);
    jdbcTemplate.update("DELETE FROM sys_login_log WHERE id = ?", newLoginId);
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
}
