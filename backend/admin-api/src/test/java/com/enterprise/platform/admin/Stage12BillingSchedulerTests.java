package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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

/**
 * Stage 12-2 scheduler integration: the real Stage 7 JobScheduler (500ms poll) fires the
 * billing.bill.cycle job on its cron, the registered handler generates the bill for the completed
 * cycle and the notification centre stores the "账单已生成" SITE message.
 */
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:s12b_scheduler_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
      "platform.message.scheduler-enabled=true",
      "platform.message.poll-interval-ms=500",
      "platform.report.cache-provider=memory"
    })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage12BillingSchedulerTests {

  private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;

  private String adminToken;

  @BeforeEach
  void setUp() throws Exception {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
    adminToken = loginAccess("admin", "Admin@123456");
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
  }

  @Test
  void cronJobSchedulerGeneratesBillAndSendsSiteNotification() throws Exception {
    Map<String, Object> plan = new LinkedHashMap<>();
    plan.put("planCode", "S12BSCHED");
    plan.put("planName", "定时计费套餐");
    plan.put("billingCycle", "MONTH");
    plan.put("price", "10.0000");
    plan.put("currency", "CNY");
    plan.put("overagePolicy", "REJECT");
    plan.put("status", "ENABLED");
    plan.put("quotas", List.of());
    String planId =
        JsonPath.read(okBody(perform(post("/billing/plans"), adminToken, plan)), "$.data.id")
            .toString();

    LocalDateTime start =
        LocalDateTime.now()
            .minusMonths(1)
            .minusSeconds(5)
            .truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    Map<String, Object> sub = new LinkedHashMap<>();
    sub.put("planId", planId);
    sub.put("startAt", ISO.format(start));
    String subId =
        JsonPath.read(okBody(perform(post("/billing/subscriptions"), adminToken, sub)), "$.data.id")
            .toString();

    // Register the real billing.* jobs (sys_job rows through JobService) ...
    String jobs = okBody(perform(post("/billing/jobs/ensure"), adminToken, null));
    List<Map<String, Object>> jobList = JsonPath.read(jobs, "$.data");
    assertThat(jobList).hasSize(2);
    // ... then shorten both crons to every second so the real scheduler fires them quickly.
    jdbcTemplate.update(
        "UPDATE sys_job SET cron_expression = '* * * * * *', next_run_at = NULL, status = 1 "
            + "WHERE invoke_target LIKE 'billing.%'");

    long deadline = System.currentTimeMillis() + 25_000;
    long bills = 0;
    while (System.currentTimeMillis() < deadline) {
      bills =
          jdbcTemplate.queryForObject(
              "SELECT COUNT(*) FROM billing_bill WHERE subscription_id = ?",
              Long.class,
              Long.parseLong(subId));
      if (bills >= 1) {
        break;
      }
      Thread.sleep(250);
    }
    assertThat(bills).as("scheduled bill generation").isGreaterThanOrEqualTo(1);
    // Scheduler triggered the handler at least once; the sys_job_log row is SUCCESS.
    Long successLogs =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_job_log l JOIN sys_job j ON j.id = l.job_id "
                + "WHERE j.invoke_target = 'billing.bill.cycle' AND l.success = 1 AND l.trigger_type = 'SCHEDULE'",
            Long.class);
    assertThat(successLogs).isGreaterThanOrEqualTo(1L);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM billing_bill WHERE subscription_id = ?",
                Long.class,
                Long.parseLong(subId)))
        .isEqualTo(1L);
    Map<String, Object> bill =
        jdbcTemplate.queryForMap(
            "SELECT total_amount, status FROM billing_bill WHERE subscription_id = ?",
            Long.parseLong(subId));
    assertThat(bill.get("total_amount").toString()).isEqualTo("10.0000");
    // The generated bill is visible through the API too.
    String page =
        okBody(perform(get("/billing/bills").param("subscriptionId", subId), adminToken, null));
    assertThat(JsonPath.<Integer>read(page, "$.data.total")).isEqualTo(1);
    // The subscription cycle job also ran on the scheduler (it expires the past-due subscription).
    Long subLogs =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_job_log l JOIN sys_job j ON j.id = l.job_id "
                + "WHERE j.invoke_target = 'billing.subscription.cycle' AND l.success = 1 AND l.trigger_type = 'SCHEDULE'",
            Long.class);
    assertThat(subLogs).isGreaterThanOrEqualTo(1L);
    // Notification centre stored the bill message (SITE) for the subscription creator.
    Long notifications =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_notification WHERE title = '计费账单已生成' AND link_url = '/billing/bill'",
            Long.class);
    assertThat(notifications).isGreaterThanOrEqualTo(1L);
    // Scheduler stops before leaving test data behind.
    jdbcTemplate.update("UPDATE sys_job SET status = 0 WHERE invoke_target LIKE 'billing.%'");
  }

  // ------------------------------------------------------------------ helpers

  private String loginAccess(String username, String password) throws Exception {
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("uuid", uuid);
    payload.put("code", "ab12");
    MvcResult result = perform(post("/auth/login"), null, payload);
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(200);
    return JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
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

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM billing_payment_callback_log");
    jdbcTemplate.update("DELETE FROM billing_event");
    jdbcTemplate.update("DELETE FROM billing_payment");
    jdbcTemplate.update("DELETE FROM billing_invoice");
    jdbcTemplate.update("DELETE FROM billing_bill_item");
    jdbcTemplate.update("DELETE FROM billing_bill");
    jdbcTemplate.update("DELETE FROM billing_usage");
    jdbcTemplate.update("DELETE FROM billing_subscription_quota");
    jdbcTemplate.update("DELETE FROM billing_subscription");
    jdbcTemplate.update("DELETE FROM billing_plan_quota");
    jdbcTemplate.update("DELETE FROM billing_plan");
    jdbcTemplate.update(
        "DELETE FROM sys_job_log WHERE job_id IN (SELECT id FROM sys_job WHERE invoke_target LIKE 'billing.%')");
    jdbcTemplate.update("DELETE FROM sys_job WHERE invoke_target LIKE 'billing.%'");
    jdbcTemplate.update("DELETE FROM sys_audit_log WHERE module = 'billing'");
    jdbcTemplate.update("DELETE FROM sys_notification WHERE link_url LIKE '/billing/%'");
  }
}
