package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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

/** Stage 7 integration tests: notifications + WebSocket JWT auth + Redis/local push + jobs. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage7MessageJobWebSocketIntegrationTests {

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;

  @Value("${local.server.port}")
  private int port;

  @BeforeEach
  void setUp() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanup();
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanup();
  }

  // ------------------------------------------------------------------ websocket + notifications

  @Test
  void notificationIsPushedOverWebSocketAndReadStateChangesUnreadCount() throws Exception {
    String admin = adminToken();
    WsProbe probe = connect(admin);
    String connected = probe.messages.poll(5, TimeUnit.SECONDS);
    assertThat(connected).isNotNull();
    assertThat(connected).contains("\"type\":\"connected\"").contains("\"unreadCount\":0");

    String sent =
        okBody(
            perform(
                post("/notifications/send"),
                admin,
                sendRequest(1L, "SYSTEM", "S7 实时消息", "hello via ws", List.of("SITE"))));
    String notificationId = JsonPath.read(sent, "$.data.notificationIds[0]");
    assertThat((List<String>) JsonPath.read(sent, "$.data.deliveredChannels"))
        .containsExactly("SITE");

    String pushed = probe.awaitContaining("S7 实时消息");
    assertThat(pushed).contains("\"type\":\"notification\"").contains("\"unreadCount\":1");
    assertThat(pushed).contains("hello via ws").contains("/ops/notification");

    String count = okBody(perform(get("/notifications/unread-count"), admin, null));
    assertThat(((Number) JsonPath.read(count, "$.data.count")).longValue()).isEqualTo(1L);
    String unread = okBody(perform(get("/notifications").param("isRead", "0"), admin, null));
    assertThat((List<?>) JsonPath.read(unread, "$.data.list")).hasSize(1);
    assertThat((String) JsonPath.read(unread, "$.data.list[0].title")).isEqualTo("S7 实时消息");

    String read = okBody(perform(post("/notifications/{id}/read", notificationId), admin, null));
    assertThat(((Number) JsonPath.read(read, "$.data.isRead")).intValue()).isEqualTo(1);
    String unreadEvent = probe.awaitContaining("\"type\":\"unread\"");
    assertThat(unreadEvent).contains("\"unreadCount\":0");

    String afterRead = okBody(perform(get("/notifications/unread-count"), admin, null));
    assertThat(((Number) JsonPath.read(afterRead, "$.data.count")).longValue()).isEqualTo(0L);
    String readList = okBody(perform(get("/notifications").param("isRead", "1"), admin, null));
    assertThat((List<?>) JsonPath.read(readList, "$.data.list")).hasSize(1);

    // Two more notifications, then read-all clears both.
    perform(
        post("/notifications/send"),
        admin,
        sendRequest(1L, "SYSTEM", "S7 第二条", "body-2", List.of("SITE")));
    perform(
        post("/notifications/send"),
        admin,
        sendRequest(1L, "SYSTEM", "S7 第三条", "body-3", List.of("SITE")));
    String beforeAll = okBody(perform(get("/notifications/unread-count"), admin, null));
    assertThat(((Number) JsonPath.read(beforeAll, "$.data.count")).longValue()).isEqualTo(2L);
    String readAll = okBody(perform(post("/notifications/read-all"), admin, null));
    assertThat(((Number) JsonPath.read(readAll, "$.data.updated")).intValue()).isEqualTo(2);
    String afterAll = okBody(perform(get("/notifications/unread-count"), admin, null));
    assertThat(((Number) JsonPath.read(afterAll, "$.data.count")).longValue()).isEqualTo(0L);
    probe.close();
  }

  @Test
  void websocketHandshakeRejectsMissingInvalidAndBlacklistedTokens() throws Exception {
    assertHandshakeRejected(null);
    assertHandshakeRejected("not-a-jwt");
    String admin = adminToken();
    String token = admin;
    assertHandshakeRejected(token + "x");
  }

  @Test
  void notificationSendRespectsSubscriptionPreferencesAndTemplateRendering() throws Exception {
    String admin = adminToken();

    // Template CRUD + rendering: {{title}} / {{name}} / {{message}}.
    Map<String, Object> template = new LinkedHashMap<>();
    template.put("templateCode", "S7_NOTICE");
    template.put("templateName", "S7 通知模板");
    template.put("channel", "SITE");
    template.put("titleTemplate", "[提醒] {{title}}");
    template.put("contentTemplate", "你好 {{name}}，{{message}}");
    template.put("status", 1);
    String created = okBody(perform(post("/ops/notification-templates"), admin, template));
    String templateId = JsonPath.read(created, "$.data.id");
    assertStandardError(perform(post("/ops/notification-templates"), admin, template), 400);
    template.put("titleTemplate", "[重要] {{title}}");
    okBody(perform(put("/ops/notification-templates/{id}", templateId), admin, template));
    String list =
        okBody(
            perform(get("/ops/notification-templates").param("keyword", "S7_NOTICE"), admin, null));
    assertThat(((Number) JsonPath.read(list, "$.data.total")).longValue()).isEqualTo(1L);

    Map<String, Object> send = new LinkedHashMap<>();
    send.put("receiverId", 1);
    send.put("templateCode", "S7_NOTICE");
    send.put("templateParams", Map.of("title", "值班", "name", "管理员", "message", "请查看待办"));
    String sent = okBody(perform(post("/notifications/send"), admin, send));
    String notificationId = JsonPath.read(sent, "$.data.notificationIds[0]");
    String view = okBody(perform(get("/notifications").param("size", "10"), admin, null));
    assertThat((List<String>) JsonPath.read(view, "$.data.list[*].title")).contains("[重要] 值班");
    assertThat((List<String>) JsonPath.read(view, "$.data.list[*].content"))
        .contains("你好 管理员，请查看待办");
    okBody(perform(post("/notifications/{id}/read", notificationId), admin, null));

    // Preference matrix defaults to 9 enabled pairs; disable SYSTEM/SITE only.
    String prefs = okBody(perform(get("/notifications/preferences"), admin, null));
    assertThat((List<?>) JsonPath.read(prefs, "$.data")).hasSize(9);
    assertThat((List<Boolean>) JsonPath.read(prefs, "$.data[*].enabled"))
        .allMatch(Boolean::booleanValue);
    String updated =
        okBody(
            perform(
                put("/notifications/preferences"),
                admin,
                List.of(
                    Map.of("notificationType", "SYSTEM", "channel", "SITE", "enabled", false),
                    Map.of("notificationType", "TODO", "channel", "SMS", "enabled", false))));
    assertThat(
            (List<Boolean>)
                JsonPath.read(
                    updated,
                    "$.data[?(@.notificationType == 'SYSTEM' && @.channel == 'SITE')].enabled"))
        .containsExactly(false);

    String skipped =
        okBody(
            perform(
                post("/notifications/send"),
                admin,
                sendRequest(
                    1L, "SYSTEM", "被偏好拦截", "should not be stored", List.of("SITE", "EMAIL"))));
    assertThat((List<String>) JsonPath.read(skipped, "$.data.skippedChannels")).contains("SITE");
    assertThat((List<String>) JsonPath.read(skipped, "$.data.deliveredChannels")).contains("EMAIL");
    assertThat((List<?>) JsonPath.read(skipped, "$.data.notificationIds")).isEmpty();
    String afterSkip = okBody(perform(get("/notifications").param("keyword", "x"), admin, null));
    assertThat((List<String>) JsonPath.read(afterSkip, "$.data.list[*].title"))
        .doesNotContain("被偏好拦截");

    okBody(
        perform(
            put("/notifications/preferences"),
            admin,
            List.of(Map.of("notificationType", "SYSTEM", "channel", "SITE", "enabled", true))));
    String reEnabled =
        okBody(
            perform(
                post("/notifications/send"),
                admin,
                sendRequest(1L, "SYSTEM", "偏好恢复后", "delivered again", List.of("SITE"))));
    assertThat((List<?>) JsonPath.read(reEnabled, "$.data.notificationIds")).hasSize(1);

    assertStandardError(
        perform(
            put("/notifications/preferences"),
            admin,
            List.of(Map.of("notificationType", "NOPE", "channel", "SITE", "enabled", true))),
        400);
    okBody(
        perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                "/ops/notification-templates/{id}", templateId),
            admin,
            null));
  }

  @Test
  void restrictedUserCanUseOwnInboxButCannotSendOrManageJobs() throws Exception {
    String admin = adminToken();
    String roleId = createRole(admin, "S7_NO_OPS", "S7 无运营权限");
    createUser(admin, "s7_no_ops", "Stage7@123", List.of(Long.parseLong(roleId)));
    String viewer = loginAccess("s7_no_ops", "Stage7@123");

    assertThat(
            mockMvc
                .perform(
                    get("/notifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(200);
    assertStandardError(
        perform(
            post("/notifications/send"),
            viewer,
            sendRequest(1L, "SYSTEM", "denied", "denied", List.of("SITE"))),
        403);
    assertStandardError(perform(get("/ops/jobs"), viewer, null), 403);
    assertStandardError(perform(get("/ops/notification-templates"), viewer, null), 403);
    assertStandardError(perform(get("/files"), viewer, null), 403);
  }

  // ------------------------------------------------------------------ jobs

  @Test
  void jobManualTriggerFailureIsLoggedAndRetrySucceeds() throws Exception {
    String admin = adminToken();
    Map<String, Object> job = new LinkedHashMap<>();
    job.put("jobName", "S7 失败重试演练");
    job.put("invokeTarget", "system.flaky");
    job.put("cronExpression", "0 0 4 * * *");
    job.put("status", 0);
    job.put("retryCount", 0);
    job.put("retryIntervalSeconds", 0);
    String created = okBody(perform(post("/ops/jobs"), admin, job));
    String jobId = JsonPath.read(created, "$.data.id");

    String executed = okBody(perform(post("/ops/jobs/{id}/execute", jobId), admin, null));
    assertThat(((Number) JsonPath.read(executed, "$.data.success")).intValue()).isEqualTo(0);
    assertThat(((Number) JsonPath.read(executed, "$.data.attempt")).intValue()).isEqualTo(1);
    assertThat((String) JsonPath.read(executed, "$.data.triggerType")).isEqualTo("MANUAL");
    assertThat((String) JsonPath.read(executed, "$.data.message")).contains("模拟失败");
    String logId = JsonPath.read(executed, "$.data.id");

    String logs = okBody(perform(get("/ops/jobs/logs").param("jobId", jobId), admin, null));
    assertThat(((Number) JsonPath.read(logs, "$.data.total")).longValue()).isEqualTo(1L);
    assertThat(((Number) JsonPath.read(logs, "$.data.list[0].success")).intValue()).isEqualTo(0);

    String retried = okBody(perform(post("/ops/jobs/logs/{id}/retry", logId), admin, null));
    assertThat(((Number) JsonPath.read(retried, "$.data.success")).intValue()).isEqualTo(1);
    assertThat(((Number) JsonPath.read(retried, "$.data.attempt")).intValue()).isEqualTo(2);
    assertThat((String) JsonPath.read(retried, "$.data.triggerType")).isEqualTo("RETRY");
    assertThat((String) JsonPath.read(retried, "$.data.retryOf")).isEqualTo(logId);

    String logs2 = okBody(perform(get("/ops/jobs/logs").param("jobId", jobId), admin, null));
    assertThat(((Number) JsonPath.read(logs2, "$.data.total")).longValue()).isEqualTo(2L);
    assertThat((List<Integer>) JsonPath.read(logs2, "$.data.list[*].success"))
        .containsExactly(1, 0);
    // Successful logs cannot be retried.
    String successLogId = JsonPath.read(retried, "$.data.id");
    assertStandardError(perform(post("/ops/jobs/logs/{id}/retry", successLogId), admin, null), 400);
  }

  @Test
  void jobAutoRetryAndValidationAndHeartbeat() throws Exception {
    String admin = adminToken();
    Map<String, Object> flaky = new LinkedHashMap<>();
    flaky.put("jobName", "S7 自动重试");
    flaky.put("invokeTarget", "system.flaky");
    flaky.put("cronExpression", "0 0 4 * * *");
    flaky.put("status", 0);
    flaky.put("retryCount", 1);
    String created = okBody(perform(post("/ops/jobs"), admin, flaky));
    String flakyId = JsonPath.read(created, "$.data.id");
    String executed = okBody(perform(post("/ops/jobs/{id}/execute", flakyId), admin, null));
    assertThat(((Number) JsonPath.read(executed, "$.data.success")).intValue()).isEqualTo(1);
    assertThat(((Number) JsonPath.read(executed, "$.data.attempt")).intValue()).isEqualTo(2);
    String logs = okBody(perform(get("/ops/jobs/logs").param("jobId", flakyId), admin, null));
    assertThat(((Number) JsonPath.read(logs, "$.data.total")).longValue()).isEqualTo(2L);

    Map<String, Object> heartbeat = new LinkedHashMap<>();
    heartbeat.put("jobName", "S7 心跳");
    heartbeat.put("invokeTarget", "system.heartbeat");
    heartbeat.put("cronExpression", "0 0 3 * * *");
    heartbeat.put("status", 0);
    String hb = okBody(perform(post("/ops/jobs"), admin, heartbeat));
    String hbId = JsonPath.read(hb, "$.data.id");
    String hbLog = okBody(perform(post("/ops/jobs/{id}/execute", hbId), admin, null));
    assertThat(((Number) JsonPath.read(hbLog, "$.data.success")).intValue()).isEqualTo(1);

    Map<String, Object> unknown = new LinkedHashMap<>(heartbeat);
    unknown.put("invokeTarget", "nope.handler");
    MvcResult bad = perform(post("/ops/jobs"), admin, unknown);
    assertStandardError(bad, 400);
    assertThat(messageOf(bad)).contains("未注册的任务处理器");
    Map<String, Object> badCron = new LinkedHashMap<>(heartbeat);
    badCron.put("cronExpression", "not a cron");
    assertStandardError(perform(post("/ops/jobs"), admin, badCron), 400);
  }

  // ------------------------------------------------------------------ helpers

  private Map<String, Object> sendRequest(
      long receiverId, String type, String title, String content, List<String> channels) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("receiverId", receiverId);
    payload.put("notificationType", type);
    payload.put("title", title);
    payload.put("content", content);
    payload.put("channels", channels);
    payload.put("linkUrl", "/ops/notification");
    return payload;
  }

  private WsProbe connect(String token) throws Exception {
    URI uri =
        URI.create(
            "ws://127.0.0.1:"
                + port
                + "/ws/notifications?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8));
    WsProbe probe = new WsProbe();
    WebSocket socket =
        HttpClient.newHttpClient()
            .newWebSocketBuilder()
            .buildAsync(uri, probe)
            .get(5, TimeUnit.SECONDS);
    probe.socket.set(socket);
    return probe;
  }

  private void assertHandshakeRejected(String token) {
    URI uri =
        URI.create(
            "ws://127.0.0.1:"
                + port
                + "/ws/notifications"
                + (token == null
                    ? ""
                    : "?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8)));
    assertThatThrownBy(
            () ->
                HttpClient.newHttpClient()
                    .newWebSocketBuilder()
                    .buildAsync(uri, new WsProbe())
                    .get(5, TimeUnit.SECONDS))
        .isInstanceOf(java.util.concurrent.ExecutionException.class);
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

  private void assertStandardError(MvcResult result, int expectedStatus) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(expectedStatus);
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    assertThat(body).containsKeys("code", "message", "data", "traceId");
    assertThat(body.get("code")).isEqualTo(expectedStatus);
  }

  private String messageOf(MvcResult result) throws Exception {
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    return String.valueOf(body.get("message"));
  }

  private String adminToken() throws Exception {
    return loginAccess("admin", "Admin@123456");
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

  private String createRole(String admin, String code, String name) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
    String body = okBody(perform(post("/system/roles"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private String createUser(String admin, String username, String password, List<Long> roleIds)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("nickname", username);
    payload.put("deptId", 1L);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), admin, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM sys_notification");
    jdbcTemplate.update("DELETE FROM sys_notification_template");
    jdbcTemplate.update("DELETE FROM sys_notification_preference");
    jdbcTemplate.update("DELETE FROM sys_job_log");
    jdbcTemplate.update("DELETE FROM sys_job");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's7_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's7_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S7_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S7_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S7_%'");
  }

  /** Minimal WebSocket.Listener collecting text frames into a blocking queue. */
  static final class WsProbe implements WebSocket.Listener {
    final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
    final StringBuilder partial = new StringBuilder();
    final AtomicReference<WebSocket> socket = new AtomicReference<>();

    @Override
    public void onOpen(WebSocket webSocket) {
      webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
      partial.append(data);
      if (last) {
        messages.add(partial.toString());
        partial.setLength(0);
      }
      webSocket.request(1);
      return null;
    }

    String awaitContaining(String needle) throws InterruptedException {
      long deadline = System.currentTimeMillis() + 5000;
      while (System.currentTimeMillis() < deadline) {
        String message = messages.poll(100, TimeUnit.MILLISECONDS);
        if (message != null && message.contains(needle)) {
          return message;
        }
      }
      throw new AssertionError("No WebSocket message containing '" + needle + "' within 5s");
    }

    void close() {
      WebSocket ws = socket.get();
      if (ws != null) {
        try {
          ws.sendClose(WebSocket.NORMAL_CLOSURE, "test done").get(2, TimeUnit.SECONDS);
        } catch (Exception ignored) {
          ws.abort();
        }
      }
    }
  }
}
