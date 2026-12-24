package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.billing.support.BillingCrypto;
import com.enterprise.platform.iam.store.AuthStore;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 13: real-infrastructure integration test on MySQL 8.4 (Flyway V1..V14) + Redis 7.
 *
 * <p>By default Testcontainers starts both services (Docker required; the class is skipped when
 * neither Docker nor external services are available). For CI service containers or a local
 * MySQL/Redis the test can be pointed at them instead with {@code IT_MYSQL_URL}, {@code
 * IT_MYSQL_USER}, {@code IT_MYSQL_PASSWORD}, {@code IT_REDIS_HOST}, {@code IT_REDIS_PORT}, {@code
 * IT_REDIS_PASSWORD}. Run with {@code mvn -B -ntp -Pit verify}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("it")
class Stage13TestcontainersIT {

  private static final String EXTERNAL_MYSQL_URL = trim(System.getenv("IT_MYSQL_URL"));
  private static final String EXTERNAL_MYSQL_USER = trim(System.getenv("IT_MYSQL_USER"));
  private static final String EXTERNAL_MYSQL_PASSWORD = trim(System.getenv("IT_MYSQL_PASSWORD"));
  private static final String EXTERNAL_REDIS_HOST = trim(System.getenv("IT_REDIS_HOST"));
  private static final String EXTERNAL_REDIS_PORT = trim(System.getenv("IT_REDIS_PORT"));
  private static final String EXTERNAL_REDIS_PASSWORD = trim(System.getenv("IT_REDIS_PASSWORD"));
  private static final boolean EXTERNAL =
      EXTERNAL_MYSQL_URL != null && !EXTERNAL_MYSQL_URL.isBlank();

  private static final String ADMIN_BCRYPT =
      "$2a$10$ilBaRYtUn3ZPx37oVpTngO9gEIGjjV2rROcwYZ7WRDgwW6atwGNNu";
  private static final String PASSWORD = "Stage13@123";
  private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
  private static final long OTHER_TENANT_ID = 9002L;
  private static final long OTHER_USER_ID = 9001L;

  private static MySQLContainer<?> mysql;
  private static GenericContainer<?> redis;
  private static boolean servicesReady;
  private static String unavailableReason = "";

  static {
    if (EXTERNAL) {
      servicesReady = true;
    } else {
      try {
        mysql =
            new MySQLContainer<>("mysql:8.4")
                .withDatabaseName("enterprise_platform_it")
                .withUsername("app")
                .withPassword("app123456");
        mysql.start();
        redis =
            new GenericContainer<>("redis:7")
                .withExposedPorts(6379)
                .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1))
                .withStartupTimeout(Duration.ofSeconds(60));
        redis.start();
        servicesReady = true;
      } catch (Throwable ex) {
        servicesReady = false;
        unavailableReason = ex.getClass().getSimpleName() + ": " + ex.getMessage();
        if (mysql != null) {
          try {
            mysql.stop();
          } catch (Throwable ignored) {
            // best effort cleanup
          }
        }
      }
    }
  }

  private static String trim(String value) {
    return value == null ? null : value.trim();
  }

  /** JUnit condition: only boot the application when Docker or external MySQL/Redis are usable. */
  static boolean servicesAvailable() {
    return servicesReady;
  }

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    if (EXTERNAL) {
      registry.add("spring.datasource.url", () -> EXTERNAL_MYSQL_URL);
      registry.add("spring.datasource.username", () -> EXTERNAL_MYSQL_USER);
      registry.add("spring.datasource.password", () -> EXTERNAL_MYSQL_PASSWORD);
      registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
      registry.add("spring.data.redis.host", () -> EXTERNAL_REDIS_HOST);
      registry.add(
          "spring.data.redis.port",
          () ->
              (EXTERNAL_REDIS_PORT == null || EXTERNAL_REDIS_PORT.isBlank()
                  ? "6379"
                  : EXTERNAL_REDIS_PORT));
      registry.add(
          "spring.data.redis.password",
          () -> EXTERNAL_REDIS_PASSWORD == null ? "" : EXTERNAL_REDIS_PASSWORD);
    } else {
      registry.add("spring.datasource.url", () -> mysql.getJdbcUrl());
      registry.add("spring.datasource.username", () -> mysql.getUsername());
      registry.add("spring.datasource.password", () -> mysql.getPassword());
      registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
      registry.add("spring.data.redis.host", () -> redis.getHost());
      registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
      registry.add("spring.data.redis.password", () -> "");
    }
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private AuthStore authStore;
  @Autowired private StringRedisTemplate redisTemplate;
  @Autowired private org.flywaydb.core.Flyway flyway;

  @Test
  @EnabledIf("servicesAvailable")
  void flywayMigratesMysqlAndRedisIsReachable() {
    assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("14");
    assertThat(flyway.info().current().getState().isApplied()).isTrue();
    assertThat(jdbcTemplate.queryForObject("SELECT VERSION()", String.class)).startsWith("8.4");
    assertThat(jdbcTemplate.queryForObject("SELECT DATABASE()", String.class))
        .isEqualTo("enterprise_platform_it");
    for (String table :
        List.of(
            "billing_plan",
            "kb_doc",
            "report_dashboard",
            "crm_customer",
            "form_instance",
            "sys_tenant_archive")) {
      assertThat(
              jdbcTemplate.queryForObject(
                  "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                  Integer.class,
                  table))
          .as("table " + table + " migrated")
          .isEqualTo(1);
    }
    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_permission", Integer.class))
        .isEqualTo(178);
    assertThat(flyway.info().applied()).hasSize(14);

    assertThat(redisTemplate.getConnectionFactory().getConnection().ping()).isEqualTo("PONG");
    redisTemplate.opsForValue().set("stage13:it:ping", "pong", Duration.ofMinutes(1));
    assertThat(redisTemplate.opsForValue().get("stage13:it:ping")).isEqualTo("pong");
    redisTemplate.delete("stage13:it:ping");

    // The real database must enforce the billing period/tenant unique indexes.
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema = DATABASE() "
                    + "AND table_name = 'billing_bill' AND index_name = 'uk_billing_bill_period'",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  @EnabledIf("servicesAvailable")
  void authLoginCaptchaRefreshAndTraceIdUseRealRedisAndDatabase() throws Exception {
    String token = loginAccess("admin", "Admin@123456", null);
    MvcResult me =
        mockMvc
            .perform(get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andReturn();
    assertThat(me.getResponse().getStatus()).isEqualTo(200);
    String meBody = me.getResponse().getContentAsString();
    assertThat(JsonPath.<String>read(meBody, "$.data.user.username")).isEqualTo("admin");
    assertThat(JsonPath.<List<String>>read(meBody, "$.data.permissions"))
        .contains("billing:bill:list", "crm:customer:list");

    // Wrong captcha is rejected and does not mint a token (Redis-backed captcha).
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> bad = new LinkedHashMap<>();
    bad.put("username", "admin");
    bad.put("password", "Admin@123456");
    bad.put("uuid", uuid);
    bad.put("code", "zzzz");
    MvcResult badLogin = perform(post("/auth/login"), null, bad);
    assertThat(badLogin.getResponse().getStatus()).isEqualTo(400);
    assertThat(badLogin.getResponse().getContentAsString()).contains("验证码");

    // Refresh token rotation with real Redis state.
    uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> good = new LinkedHashMap<>(bad);
    good.put("uuid", uuid);
    good.put("code", "ab12");
    MvcResult login = perform(post("/auth/login"), null, good);
    assertThat(login.getResponse().getStatus()).isEqualTo(200);
    String loginBody = login.getResponse().getContentAsString();
    String refreshToken = JsonPath.read(loginBody, "$.data.refreshToken");
    MvcResult refreshed =
        perform(post("/auth/refresh"), null, Map.of("refreshToken", refreshToken));
    assertThat(refreshed.getResponse().getStatus()).isEqualTo(200);
    String newAccess =
        JsonPath.read(refreshed.getResponse().getContentAsString(), "$.data.accessToken");
    assertThat(newAccess).isNotBlank().isNotEqualTo(token);
    MvcResult me2 =
        mockMvc
            .perform(get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + newAccess))
            .andReturn();
    assertThat(me2.getResponse().getStatus()).isEqualTo(200);
  }

  @Test
  @EnabledIf("servicesAvailable")
  void multiTenantIsolationAndDataScopeOnRealMysql() throws Exception {
    String admin = loginAccess("admin", "Admin@123456", null);

    jdbcTemplate.update(
        "INSERT INTO sys_tenant (id, tenant_id, tenant_code, tenant_name, status, expire_at) "
            + "VALUES (?, ?, 's13-it-tenant', 'Stage13 另一租户', 1, '2099-12-31 23:59:59.000')",
        OTHER_TENANT_ID,
        OTHER_TENANT_ID);
    jdbcTemplate.update(
        "INSERT INTO sys_user (id, tenant_id, username, password, nickname, status) "
            + "VALUES (?, ?, 'admin', ?, '异租户管理员', 1)",
        OTHER_USER_ID,
        OTHER_TENANT_ID,
        ADMIN_BCRYPT);

    // Cross-tenant reads are 404 and tenant-1 lists never expose tenant-2 rows.
    MvcResult crossRead = perform(get("/system/users/" + OTHER_USER_ID), admin, null);
    assertThat(crossRead.getResponse().getStatus()).isEqualTo(404);
    MvcResult users = perform(get("/system/users"), admin, null);
    assertThat(users.getResponse().getStatus()).isEqualTo(200);
    List<String> userIds = JsonPath.read(users.getResponse().getContentAsString(), "$.data[*].id");
    assertThat(userIds).doesNotContain(String.valueOf(OTHER_USER_ID));

    // Data scope: a DEPT-scoped user sees only customers of their own department.
    String deptA = createDept(admin, "S13-研发部");
    String deptB = createDept(admin, "S13-市场部");
    String roleId = createRole(admin, "S13_SCOPE_DEPT", "S13 本部门", "2");
    String userId = createUser(admin, "s13_scope_user", deptA, List.of(roleId));
    assertThat(userId).isNotBlank();
    String userToken = loginAccess("s13_scope_user", PASSWORD, null);

    String ownCustomer =
        createCustomer(userToken, "S13-C-OWN", "S13 本人部门客户", Long.parseLong(deptA));
    createCustomer(admin, "S13-C-OTHER", "S13 其它部门客户", Long.parseLong(deptB));
    assertThat(ownCustomer).isNotBlank();
    String list = okBody(perform(get("/test/data-scope/customers"), userToken, null));
    List<String> customerNos = JsonPath.read(list, "$.data[*].customerNo");
    assertThat(customerNos).contains("S13-C-OWN").doesNotContain("S13-C-OTHER");

    // Out-of-scope update is rejected and the row is unchanged.
    long otherId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM crm_customer WHERE customer_no = 'S13-C-OTHER' AND tenant_id = 1",
            Long.class);
    MvcResult outOfScope =
        perform(
            put("/test/data-scope/customers/" + otherId),
            userToken,
            Map.of("customerName", "越权修改"));
    assertThat(outOfScope.getResponse().getStatus()).isEqualTo(404);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT customer_name FROM crm_customer WHERE id = ?", String.class, otherId))
        .isEqualTo("S13 其它部门客户");
  }

  @Test
  @EnabledIf("servicesAvailable")
  void workflowApprovalChainValidatedByFormEngineOnRealDatabase() throws Exception {
    String admin = loginAccess("admin", "Admin@123456", null);

    Map<String, Object> field = new LinkedHashMap<>();
    field.put("key", "days");
    field.put("label", "请假天数");
    field.put("type", "NUMBER");
    field.put("required", true);
    field.put("rules", List.of(Map.of("type", "min", "value", 1)));
    Map<String, Object> schema = Map.of("fields", List.of(field));
    Map<String, Object> form = new LinkedHashMap<>();
    form.put("formKey", "s13_it_form");
    form.put("formName", "S13 请假表单");
    form.put("schema", schema);
    String formId =
        JsonPath.read(okBody(perform(post("/form/definitions"), admin, form)), "$.data.id");
    okBody(perform(post("/form/definitions/{id}/publish", formId), admin, null));

    Map<String, Object> def = new LinkedHashMap<>();
    def.put(
        "nodes",
        List.of(
            node("start", "开始", "START"),
            node("approve", "审批", "APPROVAL"),
            node("end", "结束", "END")));
    def.put("edges", List.of(edge("start", "approve"), edge("approve", "end")));
    def.put("settings", Map.of("rejectPolicy", "TO_STARTER"));
    Map<String, Object> definition = new LinkedHashMap<>();
    definition.put("defKey", "s13_it_flow");
    definition.put("defName", "S13 审批流程");
    definition.put("definition", def);
    String defId =
        JsonPath.read(
            okBody(perform(post("/workflow/definitions"), admin, definition)), "$.data.id");
    okBody(perform(post("/workflow/definitions/{id}/publish", defId), admin, null));

    // Form validation rejects a tampered value before the instance is created.
    Map<String, Object> invalid = startPayload("S13-BAD-1", Map.of("days", 0));
    MvcResult invalidResult = perform(post("/workflow/instances"), admin, invalid);
    assertThat(invalidResult.getResponse().getStatus()).isEqualTo(400);
    assertThat(invalidResult.getResponse().getContentAsString()).contains("表单校验失败");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM wf_instance WHERE business_key = 'S13-BAD-1'", Integer.class))
        .isZero();

    // Valid form data starts the workflow and persists a form instance row.
    Map<String, Object> started = startPayload("S13-GOOD-1", Map.of("days", 3));
    String startedBody = okBody(perform(post("/workflow/instances"), admin, started));
    String instanceId = JsonPath.read(startedBody, "$.data.instance.id");
    assertThat(JsonPath.<String>read(startedBody, "$.data.instance.status")).isEqualTo("RUNNING");
    List<Map<String, Object>> tasks = JsonPath.read(startedBody, "$.data.tasks");
    assertThat(tasks).hasSize(1);
    String taskId = String.valueOf(tasks.getFirst().get("id"));
    assertThat(String.valueOf(tasks.getFirst().get("status"))).isEqualTo("PENDING");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM form_instance WHERE business_key = 'S13-GOOD-1'",
                Integer.class))
        .isEqualTo(1);

    String approved =
        okBody(
            perform(post("/workflow/tasks/{id}/approve", taskId), admin, Map.of("comment", "同意")));
    assertThat(JsonPath.<String>read(approved, "$.data.instance.status")).isEqualTo("APPROVED");
    assertThat(JsonPath.<Object>read(approved, "$.data.instance.id").toString())
        .isEqualTo(instanceId);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM wf_instance WHERE id = ?",
                String.class,
                Long.parseLong(instanceId)))
        .isEqualTo("APPROVED");

    // The same businessKey is idempotent: a second start is rejected.
    MvcResult duplicate = perform(post("/workflow/instances"), admin, started);
    assertThat(duplicate.getResponse().getStatus()).isEqualTo(400);
  }

  @Test
  @EnabledIf("servicesAvailable")
  void billingPlanSubscriptionUsageBillPaymentCallbackIdempotentOnRealMysqlRedis()
      throws Exception {
    String admin = loginAccess("admin", "Admin@123456", null);
    String planId = createPlan(admin, "S13-IT-METERED", "计量套餐", "10.0000", "OVERAGE");
    LocalDateTime start =
        LocalDateTime.now()
            .minusMonths(1)
            .minusSeconds(10)
            .truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    Map<String, Object> sub = new LinkedHashMap<>();
    sub.put("planId", planId);
    sub.put("startAt", ISO.format(start));
    sub.put("autoRenew", false);
    String subId =
        JsonPath.read(okBody(perform(post("/billing/subscriptions"), admin, sub)), "$.data.id")
            .toString();

    // Usage report with the same dedupeKey twice is counted once.
    Map<String, Object> usage = new LinkedHashMap<>();
    usage.put("subscriptionId", subId);
    usage.put("metricCode", "api_calls");
    usage.put("quantity", "15");
    usage.put("source", "API");
    usage.put("occurredAt", ISO.format(start.plusDays(2)));
    usage.put("dedupeKey", "s13-it-usage-1");
    String firstUsage = okBody(perform(post("/billing/usage/report"), admin, usage));
    String secondUsage = okBody(perform(post("/billing/usage/report"), admin, usage));
    assertThat(JsonPath.<Boolean>read(firstUsage, "$.data.duplicate")).isFalse();
    assertThat(JsonPath.<Boolean>read(secondUsage, "$.data.duplicate")).isTrue();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM billing_usage WHERE dedupe_key = 's13-it-usage-1'",
                Integer.class))
        .isEqualTo(1);
    String subBody = okBody(perform(get("/billing/subscriptions/{id}", subId), admin, null));
    assertThat(
            new BigDecimal(
                String.valueOf(JsonPath.<Object>read(subBody, "$.data.quotas[0].usedQuota"))))
        .isEqualByComparingTo("15");

    // Bill generation: 10.0000 + (15 - 10) * 0.5000 = 12.5000, period unique & idempotent.
    Map<String, Object> gen = new LinkedHashMap<>();
    gen.put("subscriptionId", subId);
    gen.put("periodStart", ISO.format(start));
    String bill = okBody(perform(post("/billing/bills/generate"), admin, gen));
    String billId = JsonPath.read(bill, "$.data.id").toString();
    assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(bill, "$.data.totalAmount"))))
        .isEqualByComparingTo("12.5000");
    String billAgain = okBody(perform(post("/billing/bills/generate"), admin, gen));
    assertThat(JsonPath.read(billAgain, "$.data.id").toString()).isEqualTo(billId);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM billing_bill WHERE id = ?",
                Integer.class,
                Long.parseLong(billId)))
        .isEqualTo(1);

    // Payment creation is idempotent by idempotencyKey.
    Map<String, Object> pay = Map.of("billId", billId, "idempotencyKey", "s13-it-pay-1");
    String payment = okBody(perform(post("/billing/payments"), admin, pay));
    String paymentId = JsonPath.read(payment, "$.data.id").toString();
    String paymentNo = JsonPath.read(payment, "$.data.paymentNo");
    String paymentAgain = okBody(perform(post("/billing/payments"), admin, pay));
    assertThat(JsonPath.<String>read(paymentAgain, "$.data.paymentNo")).isEqualTo(paymentNo);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM billing_payment WHERE idempotency_key = 's13-it-pay-1'",
                Integer.class))
        .isEqualTo(1);

    // Signed public callback (HMAC + timestamp + Redis nonce) marks the bill PAID.
    String raw =
        jsonMapper.writeValueAsString(
            Map.of(
                "paymentNo", paymentNo,
                "callbackId", "S13-CB-1",
                "providerTxnId", "TXN-S13-1",
                "amount", new BigDecimal("12.5000"),
                "currency", "CNY",
                "status", "SUCCESS"));
    long now = Instant.now().getEpochSecond();
    String nonce = "S13N-" + UUID.randomUUID();
    String signature =
        BillingCrypto.sign(
            "stage13-it-billing-callback-secret-0123456789", String.valueOf(now), nonce, raw);
    MvcResult cb = paymentCallback(raw, signature, String.valueOf(now), nonce);
    assertThat(cb.getResponse().getStatus()).isEqualTo(200);
    String cbBody = cb.getResponse().getContentAsString();
    assertThat(JsonPath.<Boolean>read(cbBody, "$.data.accepted")).isTrue();
    assertThat(JsonPath.<Boolean>read(cbBody, "$.data.duplicate")).isFalse();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM billing_bill WHERE id = ?",
                String.class,
                Long.parseLong(billId)))
        .isEqualTo("PAID");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM billing_payment WHERE id = ?",
                String.class,
                Long.parseLong(paymentId)))
        .isEqualTo("SUCCESS");

    // Same callbackId with a fresh nonce+timestamp is a duplicate: no double ledger entry.
    long now2 = Instant.now().getEpochSecond();
    String nonce2 = "S13N-" + UUID.randomUUID();
    String signature2 =
        BillingCrypto.sign(
            "stage13-it-billing-callback-secret-0123456789", String.valueOf(now2), nonce2, raw);
    MvcResult dup = paymentCallback(raw, signature2, String.valueOf(now2), nonce2);
    assertThat(dup.getResponse().getStatus()).isEqualTo(200);
    assertThat(JsonPath.<Boolean>read(dup.getResponse().getContentAsString(), "$.data.duplicate"))
        .isTrue();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE callback_id = 'S13-CB-1'",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM billing_event WHERE biz_key = 'PAYMENT_SUCCEEDED:"
                    + paymentNo
                    + "'",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT duplicate_count FROM billing_payment_callback_log WHERE callback_id = 'S13-CB-1'",
                Integer.class))
        .isEqualTo(1);

    // Forged signature is rejected with 403 and logged as INVALID/REJECTED; money stays PAID.
    String forgedRaw =
        jsonMapper.writeValueAsString(
            Map.of(
                "paymentNo", paymentNo,
                "callbackId", "S13-CB-FORGED",
                "providerTxnId", "TXN-S13-FORGED",
                "amount", new BigDecimal("12.5000"),
                "currency", "CNY",
                "status", "SUCCESS"));
    MvcResult forged =
        paymentCallback(
            forgedRaw, "deadbeef", String.valueOf(now), "S13N-BAD-" + UUID.randomUUID());
    assertThat(forged.getResponse().getStatus()).isEqualTo(403);
    assertThat(forged.getResponse().getContentAsString()).contains("签名");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE callback_id = 'S13-CB-FORGED' "
                    + "AND verify_result = 'INVALID' AND process_status = 'REJECTED'",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT paid_amount FROM billing_bill WHERE id = ?",
                String.class,
                Long.parseLong(billId)))
        .isEqualTo("12.5000");
  }

  @Test
  @EnabledIf("servicesAvailable")
  void traceIdFlowsFromRequestHeaderToResponseAndAuditRow() throws Exception {
    String admin = loginAccess("admin", "Admin@123456", null);
    String traceId = "S13-IT-TRACE-0001";
    Map<String, Object> plan = new LinkedHashMap<>();
    plan.put("planCode", "S13-IT-TRACE");
    plan.put("planName", "Trace 套餐");
    plan.put("billingCycle", "MONTH");
    plan.put("price", "1.0000");
    plan.put("currency", "CNY");
    plan.put("overagePolicy", "REJECT");
    plan.put("status", "ENABLED");
    plan.put("quotas", List.of());
    MockHttpServletRequestBuilder builder =
        post("/billing/plans")
            .header("X-Trace-Id", traceId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
            .contentType(MediaType.APPLICATION_JSON)
            .content(jsonMapper.writeValueAsString(plan));
    MvcResult result = mockMvc.perform(builder).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    assertThat(result.getResponse().getHeader("X-Trace-Id")).isEqualTo(traceId);
    assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.traceId"))
        .isEqualTo(traceId);
    BooleanSupplier auditWritten =
        () ->
            jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM sys_audit_log WHERE trace_id = ? AND module = 'billing'",
                    Integer.class,
                    traceId)
                > 0;
    waitUntil(auditWritten, "audit row with trace_id " + traceId);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT module FROM sys_audit_log WHERE trace_id = ?", String.class, traceId))
        .isEqualTo("billing");
  }

  // ------------------------------------------------------------------ helpers

  private Map<String, Object> startPayload(String businessKey, Map<String, Object> formData) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("defKey", "s13_it_flow");
    payload.put("businessKey", businessKey);
    payload.put("title", "S13 审批-" + businessKey);
    payload.put("formKey", "s13_it_form");
    payload.put("formData", formData);
    payload.put("variables", Map.of());
    return payload;
  }

  private Map<String, Object> node(String key, String name, String type) {
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("key", key);
    node.put("name", name);
    node.put("type", type);
    if ("APPROVAL".equals(type)) {
      node.put("approvalMode", "ANY");
      Map<String, Object> rule = new LinkedHashMap<>();
      rule.put("type", "USER");
      rule.put("userIds", List.of("1"));
      node.put("approver", rule);
    }
    return node;
  }

  private Map<String, Object> edge(String from, String to) {
    Map<String, Object> edge = new LinkedHashMap<>();
    edge.put("from", from);
    edge.put("to", to);
    return edge;
  }

  private String createPlan(String admin, String code, String name, String price, String policy)
      throws Exception {
    Map<String, Object> plan = new LinkedHashMap<>();
    plan.put("planCode", code);
    plan.put("planName", name);
    plan.put("billingCycle", "MONTH");
    plan.put("price", price);
    plan.put("currency", "CNY");
    plan.put("overagePolicy", policy);
    plan.put("status", "ENABLED");
    Map<String, Object> quota = new LinkedHashMap<>();
    quota.put("metricCode", "api_calls");
    quota.put("metricName", "API 调用");
    quota.put("includedQuota", "10");
    quota.put("overageUnitPrice", "0.5000");
    plan.put("quotas", List.of(quota));
    String body = okBody(perform(post("/billing/plans"), admin, plan));
    return JsonPath.read(body, "$.data.id").toString();
  }

  private MvcResult paymentCallback(String raw, String signature, String timestamp, String nonce)
      throws Exception {
    return mockMvc
        .perform(
            post("/billing/public/payment-callback")
                .contentType(MediaType.APPLICATION_JSON)
                .content(raw)
                .header("X-Billing-Signature", signature)
                .header("X-Billing-Timestamp", timestamp)
                .header("X-Billing-Nonce", nonce))
        .andReturn();
  }

  private String createDept(String admin, String name) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("parentId", 1L);
    payload.put("deptName", name);
    payload.put("sortNo", 10);
    String body = okBody(perform(post("/system/depts"), admin, payload));
    return JsonPath.read(body, "$.data.id").toString();
  }

  private String createRole(String admin, String code, String name, String dataScope)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
    payload.put("dataScope", dataScope);
    String body = okBody(perform(post("/system/roles"), admin, payload));
    return JsonPath.read(body, "$.data.id").toString();
  }

  private String createUser(String admin, String username, String deptId, List<String> roleIds)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", PASSWORD);
    payload.put("nickname", username);
    payload.put("deptId", deptId);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), admin, payload));
    return JsonPath.read(body, "$.data.id").toString();
  }

  private String createCustomer(String token, String customerNo, String customerName, long deptId)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerNo", customerNo);
    payload.put("customerName", customerName);
    payload.put("deptId", deptId);
    String body = okBody(perform(post("/test/data-scope/customers"), token, payload));
    return JsonPath.read(body, "$.data.id").toString();
  }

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
    String raw = result.getResponse().getContentAsString();
    @SuppressWarnings("unchecked")
    Map<String, Object> body = jsonMapper.readValue(raw, Map.class);
    assertThat(body.get("code")).isEqualTo(0);
    return raw;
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

  private void waitUntil(BooleanSupplier condition, String what) throws Exception {
    long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
    while (System.nanoTime() < deadline) {
      if (condition.getAsBoolean()) {
        return;
      }
      Thread.sleep(50);
    }
    throw new AssertionError("timed out waiting for " + what);
  }
}
