package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.admin.test.TestConfigEntity;
import com.enterprise.platform.admin.test.TestConfigMapper;
import com.enterprise.platform.admin.test.TestContextFilter;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class Stage2InfrastructureIntegrationTests {

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private TestConfigMapper configMapper;

  @BeforeEach
  void cleanDatabase() {
    TenantContext.clear();
    jdbcTemplate.update("DELETE FROM sys_audit_log");
    jdbcTemplate.update("DELETE FROM sys_config");
  }

  @AfterEach
  void clearContext() {
    TenantContext.clear();
  }

  @Test
  void openApiGroupsAndBearerSchemeAreAvailable() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs/platform"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat").value("JWT"))
        .andExpect(jsonPath("$.paths['/placeholder']").exists())
        .andExpect(jsonPath("$.paths['/auth/login']").exists())
        .andExpect(jsonPath("$.paths['/auth/me']").exists())
        .andExpect(jsonPath("$.paths['/system/users']").exists())
        .andExpect(jsonPath("$.paths['/system/roles/{id}/assign']").exists())
        .andExpect(jsonPath("$.paths['/test/data-scope/customers']").exists());
    for (String group : new String[] {"platform", "workflow", "crm"}) {
      mockMvc.perform(get("/v3/api-docs/" + group)).andExpect(status().isOk());
    }
    MvcResult config =
        mockMvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk()).andReturn();
    assertThat(config.getResponse().getContentAsString())
        .contains("/v3/api-docs/platform")
        .contains("/v3/api-docs/workflow")
        .contains("/v3/api-docs/crm");
  }

  @Test
  void businessAndAccessErrorsUseStandardResult() throws Exception {
    MvcResult business =
        mockMvc
            .perform(get("/test/errors/business"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(1000))
            .andExpect(jsonPath("$.message").value("测试业务异常"))
            .andExpect(jsonPath("$.traceId").isNotEmpty())
            .andReturn();
    String body = business.getResponse().getContentAsString();
    assertThat(JsonPath.read(body, "$.traceId").toString())
        .isEqualTo(business.getResponse().getHeader("X-Trace-Id"))
        .isNotEmpty();
    assertThat(body).contains("\"data\":null");

    mockMvc
        .perform(get("/test/errors/unauthorized"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value(401))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
    mockMvc
        .perform(get("/test/errors/forbidden"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value(403))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
  }

  @Test
  void unknownExceptionReturnsOpaqueServerError(CapturedOutput output) throws Exception {
    MvcResult result =
        mockMvc
            .perform(get("/test/errors/unknown"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.message").value("系统内部错误"))
            .andExpect(jsonPath("$.traceId").isNotEmpty())
            .andReturn();
    assertThat(result.getResponse().getContentAsString())
        .doesNotContain("内部秘密")
        .doesNotContain("IllegalStateException")
        .doesNotContain("at com.enterprise");
    assertThat(output.getOut()).contains("Unhandled server exception");
  }

  @Test
  void validationErrorsAreFieldLevelAndNotServerErrors() throws Exception {
    mockMvc
        .perform(
            post("/test/validation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"age\":0,\"mobile\":\"bad\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value(400))
        .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("name")))
        .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("age")))
        .andExpect(jsonPath("$.data.name").isNotEmpty())
        .andExpect(jsonPath("$.data.age").isNotEmpty())
        .andExpect(jsonPath("$.data.mobile").isNotEmpty())
        .andExpect(jsonPath("$.traceId").isNotEmpty());

    mockMvc
        .perform(
            post("/test/validation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"合法用户\",\"age\":18,\"unknown\":\"ignored\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value(0))
        .andExpect(jsonPath("$.data.name").value("合法用户"));
  }

  @Test
  void unknownEndpointReturnsStandardResult() throws Exception {
    mockMvc
        .perform(get("/test/not-a-real-endpoint"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.code").value(404))
        .andExpect(jsonPath("$.message").isNotEmpty())
        .andExpect(jsonPath("$.traceId").isNotEmpty());
  }

  @Test
  void serializationUsesStringLongsAndConfiguredDateTime() throws Exception {
    mockMvc
        .perform(get("/test/serialization"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("9007199254740993"))
        .andExpect(jsonPath("$.data.time").value("2026-12-23 22:00:00.123"));
  }

  @Test
  void crudAutoFillOptimisticLockAndLogicalDelete() throws Exception {
    MockHttpServletRequestBuilder create =
        createConfigRequest("fill-key", "5", "42").contentType(MediaType.APPLICATION_JSON);
    MvcResult created =
        mockMvc
            .perform(create)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.tenantId").value("5"))
            .andExpect(jsonPath("$.data.createdBy").value("42"))
            .andExpect(jsonPath("$.data.createdAt").isNotEmpty())
            .andReturn();
    long id =
        Long.parseLong(
            JsonPath.read(created.getResponse().getContentAsString(), "$.data.id").toString());
    Integer autoFill =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_config WHERE id = ? AND tenant_id = 5 AND created_by = 42 "
                + "AND updated_by = 42 AND created_at IS NOT NULL AND updated_at IS NOT NULL "
                + "AND deleted = 0 AND version = 0",
            Integer.class,
            id);
    assertThat(autoFill).isEqualTo(1);

    MvcResult updated =
        mockMvc
            .perform(
                put("/test/crud/configs/" + id)
                    .header(TestContextFilter.TENANT_HEADER, "5")
                    .header(TestContextFilter.USER_HEADER, "42")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"configName\":\"更新后\",\"configValue\":\"v2\",\"remark\":\"updated\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.configName").value("更新后"))
            .andExpect(jsonPath("$.data.version").value(1))
            .andReturn();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT version FROM sys_config WHERE id = ?", Integer.class, id))
        .isEqualTo(1);

    mockMvc
        .perform(
            delete("/test/crud/configs/" + id)
                .header(TestContextFilter.TENANT_HEADER, "5")
                .header(TestContextFilter.USER_HEADER, "42"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value(0));
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT deleted FROM sys_config WHERE id = ?", Integer.class, id))
        .isEqualTo(1);
    mockMvc
        .perform(
            get("/test/crud/configs/" + id)
                .header(TestContextFilter.TENANT_HEADER, "5")
                .header(TestContextFilter.USER_HEADER, "42"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value(404));
    assertThat(updated.getResponse().getStatus()).isEqualTo(200);
    awaitAuditTotal(5, 3);
  }

  @Test
  void tenantIsolationPreventsCrossTenantRead() throws Exception {
    MvcResult tenantOne =
        mockMvc
            .perform(createConfigRequest("isolation-key", "1", "11"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.tenantId").value("1"))
            .andExpect(jsonPath("$.data.createdBy").value("11"))
            .andReturn();
    long idOne = idOf(tenantOne);
    awaitAuditTotal(1, 1);

    mockMvc
        .perform(
            get("/test/crud/configs")
                .header(TestContextFilter.TENANT_HEADER, "2")
                .header(TestContextFilter.USER_HEADER, "22"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(0));
    mockMvc
        .perform(
            get("/test/crud/configs/" + idOne)
                .header(TestContextFilter.TENANT_HEADER, "2")
                .header(TestContextFilter.USER_HEADER, "22"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value(404));

    MvcResult tenantTwo =
        mockMvc
            .perform(createConfigRequest("isolation-key", "2", "22"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.tenantId").value("2"))
            .andExpect(jsonPath("$.data.createdBy").value("22"))
            .andReturn();
    long idTwo = idOf(tenantTwo);
    assertThat(idTwo).isNotEqualTo(idOne);

    mockMvc
        .perform(
            get("/test/crud/configs")
                .header(TestContextFilter.TENANT_HEADER, "2")
                .header(TestContextFilter.USER_HEADER, "22"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(1))
        .andExpect(jsonPath("$.data[0].id").value(String.valueOf(idTwo)));
    mockMvc
        .perform(
            get("/test/crud/configs")
                .header(TestContextFilter.TENANT_HEADER, "1")
                .header(TestContextFilter.USER_HEADER, "11"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(1))
        .andExpect(jsonPath("$.data[0].id").value(String.valueOf(idOne)));

    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_id FROM sys_config WHERE id = ?", Long.class, idOne))
        .isEqualTo(1L);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT tenant_id FROM sys_config WHERE id = ?", Long.class, idTwo))
        .isEqualTo(2L);
    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_config", Integer.class))
        .isEqualTo(2);
    awaitAuditTotal(2, 1);
  }

  @Test
  void auditLogRecordsMaskedSensitiveParameters() throws Exception {
    String secretPassword = "super-secret-password";
    String secretToken = "super-secret-token-value";
    String secretMobile = "13800138000";
    MvcResult result =
        mockMvc
            .perform(
                createConfigRequest("audit-key", "9", "99")
                    .queryParam("password", secretPassword)
                    .queryParam("token", secretToken)
                    .queryParam("mobile", secretMobile))
            .andExpect(status().isOk())
            .andReturn();
    awaitAuditTotal(9, 1);

    String rowFilter =
        "WHERE tenant_id = 9 AND module = 'test' AND action = 'config-create' ORDER BY id DESC LIMIT 1";
    String requestParams =
        jdbcTemplate.queryForObject(
            "SELECT request_params FROM sys_audit_log " + rowFilter, String.class);
    String traceId =
        jdbcTemplate.queryForObject(
            "SELECT trace_id FROM sys_audit_log " + rowFilter, String.class);
    Long userId =
        jdbcTemplate.queryForObject("SELECT user_id FROM sys_audit_log " + rowFilter, Long.class);
    String username =
        jdbcTemplate.queryForObject(
            "SELECT username FROM sys_audit_log " + rowFilter, String.class);
    Integer success =
        jdbcTemplate.queryForObject(
            "SELECT success FROM sys_audit_log " + rowFilter, Integer.class);
    String requestUri =
        jdbcTemplate.queryForObject(
            "SELECT request_uri FROM sys_audit_log " + rowFilter, String.class);

    assertThat(requestParams).doesNotContain(secretPassword, secretToken, secretMobile);
    assertThat(requestParams)
        .contains("\"password\":\"***\"")
        .contains("\"token\":\"***\"")
        .contains("\"mobile\":\"***\"");
    assertThat(userId).isEqualTo(99L);
    assertThat(username).isEqualTo("test-user-99");
    assertThat(success).isEqualTo(1);
    assertThat(traceId).isEqualTo(result.getResponse().getHeader("X-Trace-Id")).isNotEmpty();
    assertThat(requestUri).isEqualTo("/test/crud/configs");
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
  }

  @Test
  void traceIdIsEchoedInHeaderBodyAndMdcLog(CapturedOutput output) throws Exception {
    String requested = "stage2trace-123456";
    mockMvc
        .perform(get("/test/trace").header("X-Trace-Id", requested))
        .andExpect(status().isOk())
        .andExpect(header().string("X-Trace-Id", requested))
        .andExpect(jsonPath("$.data.traceId").value(requested))
        .andExpect(jsonPath("$.traceId").value(requested));
    assertThat(output.getOut()).contains(requested);
    assertThat(output.getOut()).containsPattern("\\[" + requested + "\\].*stage2 trace probe");

    MvcResult generated =
        mockMvc.perform(get("/test/trace")).andExpect(status().isOk()).andReturn();
    assertThat(generated.getResponse().getHeader("X-Trace-Id")).matches("[A-Za-z0-9_-]{8,64}");
  }

  @Test
  void paginationPluginReturnsPageAndRespectsTenantContext() {
    TenantContext.set(new CurrentUser(1L, 1L, "admin"));
    for (int i = 0; i < 3; i++) {
      TestConfigEntity entity = new TestConfigEntity();
      entity.setConfigKey("page-key-" + i);
      entity.setConfigName("page-name-" + i);
      entity.setConfigValue("v" + i);
      entity.setIsSystem(0);
      configMapper.insert(entity);
    }
    Page<TestConfigEntity> page =
        configMapper.selectPage(
            new Page<>(1, 2), Wrappers.<TestConfigEntity>query().orderByAsc("id"));
    assertThat(page.getTotal()).isEqualTo(3L);
    assertThat(page.getRecords()).hasSize(2);
    assertThat(page.getRecords())
        .allSatisfy(record -> assertThat(record.getTenantId()).isEqualTo(1L));
  }

  private MockHttpServletRequestBuilder createConfigRequest(
      String key, String tenantId, String userId) {
    MockHttpServletRequestBuilder builder =
        post("/test/crud/configs")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"configKey\":\""
                    + key
                    + "\",\"configName\":\"配置-"
                    + key
                    + "\",\"configValue\":\"v1\",\"remark\":\"stage2\"}");
    if (tenantId != null) {
      builder.header(TestContextFilter.TENANT_HEADER, tenantId);
    }
    if (userId != null) {
      builder.header(TestContextFilter.USER_HEADER, userId);
    }
    return builder;
  }

  private long idOf(MvcResult result) throws Exception {
    return Long.parseLong(
        JsonPath.read(result.getResponse().getContentAsString(), "$.data.id").toString());
  }

  private void awaitAuditTotal(long tenantId, int minimum) {
    Awaitility.await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(
            () ->
                assertThat(
                        jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = ? AND module = 'test'",
                            Integer.class,
                            tenantId))
                    .isGreaterThanOrEqualTo(minimum));
  }
}
