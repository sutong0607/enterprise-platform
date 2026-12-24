package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 11 scheduler integration: the real Stage 7 JobScheduler (poll 500ms, enabled in this
 * isolated H2 database) fires the subscription's sys_job on its cron, the registered
 * report.subscription handler builds a snapshot and the Stage 7 notification centre stores the SITE
 * notification.
 */
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:s11_scheduler_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
      "platform.message.scheduler-enabled=true",
      "platform.message.poll-interval-ms=500",
      "platform.report.cache-provider=memory"
    })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage11ReportSchedulerTests {

  private static final String PASSWORD = "Stage11@123";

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
  void cronJobSchedulerTriggersSubscriptionAndDeliversNotification() throws Exception {
    jdbcTemplate.update(
        "INSERT INTO crm_customer (id, tenant_id, customer_no, customer_name, owner_id, dept_id, status) VALUES (2801, 1, 'S11J-001', '定时客户甲', 1, 1, 1)");
    jdbcTemplate.update(
        "INSERT INTO crm_customer (id, tenant_id, customer_no, customer_name, owner_id, dept_id, status) VALUES (2802, 1, 'S11J-002', '定时客户乙', 1, 1, 1)");
    String datasetId =
        JsonPath.read(
            okBody(
                perform(
                    post("/report/datasets"),
                    adminToken,
                    dataset(
                        "S11 定时数据",
                        "SELECT c.customer_no AS customer_no, c.customer_name AS customer_name FROM crm_customer c WHERE c.deleted = 0 ORDER BY c.customer_no"))),
            "$.data.id");
    String dashboardId =
        JsonPath.read(
            okBody(
                perform(
                    post("/report/dashboards"),
                    adminToken,
                    Map.of(
                        "dashboardName",
                        "S11 定时看板",
                        "gridCols",
                        12,
                        "visibleRoleIds",
                        List.of(1),
                        "refreshSeconds",
                        0,
                        "cacheSeconds",
                        0,
                        "widgets",
                        List.of(
                            Map.of(
                                "title",
                                "定时明细",
                                "widgetType",
                                "TABLE",
                                "datasetId",
                                datasetId,
                                "params",
                                Map.of(),
                                "fieldMap",
                                Map.of(),
                                "x",
                                0,
                                "y",
                                0,
                                "w",
                                12,
                                "h",
                                4))))),
            "$.data.id");
    okBody(perform(post("/report/dashboards/{id}/publish", dashboardId), adminToken, null));

    String recv = createUser("s11_sched_recv", List.of(), "s11_sched_recv@example.com");
    String subscriptionId = createScheduledSubscription(dashboardId, recv);

    long deadline = System.currentTimeMillis() + 20_000;
    long notifications = 0;
    while (System.currentTimeMillis() < deadline) {
      notifications =
          jdbcTemplate.queryForObject(
              "SELECT COUNT(*) FROM sys_notification WHERE title LIKE '报表订阅%'", Long.class);
      if (notifications >= 1) {
        break;
      }
      Thread.sleep(200);
    }
    assertThat(notifications).as("scheduler should fire the subscription cron").isEqualTo(1);

    Map<String, Object> notification =
        jdbcTemplate.queryForMap(
            "SELECT receiver_id, channel, title, content, link_url, notification_type FROM sys_notification WHERE title LIKE '报表订阅%'");
    assertThat(((Number) notification.get("RECEIVER_ID")).longValue())
        .isEqualTo(Long.parseLong(recv));
    assertThat(notification.get("CHANNEL")).isEqualTo("SITE");
    assertThat(String.valueOf(notification.get("TITLE"))).isEqualTo("报表订阅：S11 定时看板");
    assertThat(String.valueOf(notification.get("CONTENT")))
        .contains("看板《S11 定时看板》")
        .contains("定时明细");
    assertThat(String.valueOf(notification.get("LINK_URL")))
        .isEqualTo("/report/dashboard/view?id=" + dashboardId);
    assertThat(notification.get("NOTIFICATION_TYPE")).isEqualTo("SYSTEM");

    Map<String, Object> snapshot =
        jdbcTemplate.queryForMap(
            "SELECT trigger_type, status, notified_count, recipient_count, snapshot_json FROM report_snapshot WHERE subscription_id = ?",
            Long.parseLong(subscriptionId));
    assertThat(snapshot.get("TRIGGER_TYPE")).isEqualTo("SCHEDULE");
    assertThat(snapshot.get("STATUS")).isEqualTo("SUCCESS");
    assertThat(((Number) snapshot.get("NOTIFIED_COUNT")).intValue()).isEqualTo(1);
    assertThat(String.valueOf(snapshot.get("SNAPSHOT_JSON"))).contains("S11J-002");

    Map<String, Object> sub =
        jdbcTemplate.queryForMap(
            "SELECT last_status, last_run_at, job_id FROM report_subscription WHERE id = ?",
            Long.parseLong(subscriptionId));
    assertThat(sub.get("LAST_STATUS")).isEqualTo("SUCCESS");
    assertThat(sub.get("LAST_RUN_AT")).isNotNull();
    long jobId = ((Number) sub.get("JOB_ID")).longValue();
    Map<String, Object> jobLog =
        jdbcTemplate.queryForMap(
            "SELECT success, trigger_type, invoke_target FROM sys_job_log WHERE job_id = ? ORDER BY id DESC LIMIT 1",
            jobId);
    assertThat(((Number) jobLog.get("SUCCESS")).intValue()).isEqualTo(1);
    assertThat(jobLog.get("TRIGGER_TYPE")).isEqualTo("SCHEDULE");
    assertThat(jobLog.get("INVOKE_TARGET")).isEqualTo("report.subscription");

    // stop the cron before returning so the daemon scheduler does not keep firing this job
    Map<String, Object> off = new LinkedHashMap<>();
    off.put("subscriptionName", "S11 定时看板");
    off.put("targetType", "DASHBOARD");
    off.put("targetId", dashboardId);
    off.put("cronExpression", "*/2 * * * * *");
    off.put("recipients", List.of(Map.of("type", "USER", "value", recv)));
    off.put("channels", List.of("SITE"));
    off.put("enabled", false);
    okBody(perform(put("/report/subscriptions/{id}", subscriptionId), adminToken, off));
    Map<String, Object> jobAfter =
        jdbcTemplate.queryForMap("SELECT status, next_run_at FROM sys_job WHERE id = ?", jobId);
    assertThat(((Number) jobAfter.get("STATUS")).intValue()).isZero();
    assertThat(jobAfter.get("NEXT_RUN_AT")).isNull();
  }

  // ------------------------------------------------------------------ helpers

  private String createScheduledSubscription(String dashboardId, String recv) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("subscriptionName", "S11 定时看板");
    payload.put("targetType", "DASHBOARD");
    payload.put("targetId", dashboardId);
    payload.put("cronExpression", "*/2 * * * * *");
    payload.put("recipients", List.of(Map.of("type", "USER", "value", recv)));
    payload.put("channels", List.of("SITE"));
    payload.put("enabled", true);
    String body = okBody(perform(post("/report/subscriptions"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private Map<String, Object> dataset(String name, String sql) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("datasetName", name);
    map.put("description", "Stage 11 scheduler test");
    map.put("sqlTemplate", sql);
    map.put("params", List.of());
    map.put("fields", List.of());
    map.put("timeoutSeconds", 10);
    map.put("maxRows", 100);
    map.put("cacheSeconds", 0);
    return map;
  }

  private String createUser(String username, List<String> roleIds, String email) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", PASSWORD);
    payload.put("nickname", username);
    payload.put("deptId", "1");
    payload.put("email", email);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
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
      throw new AssertionError("login failed: " + result.getResponse().getContentAsString());
    }
    return JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
  }

  private MvcResult perform(
      org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<?> builder,
      String accessToken,
      Object payload)
      throws Exception {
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
    jdbcTemplate.update("DELETE FROM report_snapshot");
    jdbcTemplate.update("DELETE FROM report_subscription");
    jdbcTemplate.update("DELETE FROM report_widget");
    jdbcTemplate.update("DELETE FROM report_dashboard");
    jdbcTemplate.update("DELETE FROM report_access_rule");
    jdbcTemplate.update("DELETE FROM report_dataset");
    jdbcTemplate.update("DELETE FROM sys_notification WHERE title LIKE '报表订阅%'");
    jdbcTemplate.update(
        "DELETE FROM sys_job_log WHERE job_id IN (SELECT id FROM sys_job WHERE job_group = 'REPORT_SUBSCRIPTION')");
    jdbcTemplate.update("DELETE FROM sys_job WHERE job_group = 'REPORT_SUBSCRIPTION'");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's11_sched_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's11_sched_%'");
    jdbcTemplate.update("DELETE FROM crm_customer");
    jdbcTemplate.update("DELETE FROM sys_audit_log WHERE module = 'report'");
  }
}
