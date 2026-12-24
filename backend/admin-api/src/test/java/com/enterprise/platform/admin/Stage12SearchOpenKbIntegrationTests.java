package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 12-1 integration tests (H2 + MockMvc + real listeners): search index sync from CRM and KB
 * writes, permission/data-scope/KB-visibility filtering, index rebuild; AppKey secrets at rest and
 * one-time reveal, HMAC signature + anti-replay + rate limiting + rotation/disable; OAuth2 code
 * exchange; webhook signature, failure retry and delivery logs; KB draft/publish/version rollback.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage12SearchOpenKbIntegrationTests {

  private static final String PASSWORD = "Stage12@123";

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

  // ------------------------------------------------------------------ 1 search

  @Test
  void searchIndexSyncPermissionFilterAndRebuild() throws Exception {
    String selfRole =
        createRole(
            "S12_SELF",
            "S12 本人数据",
            "4",
            List.of(
                permId("search:global:use"),
                permId("crm:customer:list"),
                permId("crm:customer:create"),
                permId("crm:customer:update"),
                permId("crm:opportunity:list")));
    String selfUser = createUser("s12_self", "1", List.of(selfRole), "s12_self@example.com");
    String selfToken = loginAccess("s12_self", PASSWORD);
    assertThat(selfUser).isNotBlank();

    String adminCustomerId = createCustomer("S12ALPHA 管理客户");
    assertThat(searchDocCount("CUSTOMER", adminCustomerId)).isEqualTo(1);
    assertThat(searchDocTitle("CUSTOMER", adminCustomerId)).isEqualTo("S12ALPHA 管理客户");

    // admin (ALL data scope) finds the new customer; SELF user cannot see someone else's record.
    String adminBody = searchBody("S12ALPHA", adminToken);
    assertThat(numberAt(adminBody, "$.data.total")).isEqualTo(1);
    assertThat(JsonPath.<List<String>>read(adminBody, "$.data.groups[0].items[*].title"))
        .contains("S12ALPHA 管理客户");
    String selfBody = searchBody("S12ALPHA", selfToken);
    assertThat(numberAt(selfBody, "$.data.total")).isEqualTo(0);

    // SELF user creates own customer → event-indexed after commit and visible to its creator.
    String ownId = createCustomerAs(selfToken, "S12SELF 自建客户");
    assertThat(searchDocCount("CUSTOMER", ownId)).isEqualTo(1);
    String ownSearch = searchBody("S12SELF", selfToken);
    assertThat(numberAt(ownSearch, "$.data.total")).isEqualTo(1);
    assertThat(numberAt(searchBody("S12SELF", adminToken), "$.data.total")).isEqualTo(1);

    // Update re-indexes title/content (no stale document).
    Map<String, Object> rename = new LinkedHashMap<>();
    rename.put("customerName", "S12ALPHA 管理客户-已更新");
    okBody(perform(put("/crm/customers/{id}", adminCustomerId), adminToken, rename));
    assertThat(searchDocTitle("CUSTOMER", adminCustomerId)).isEqualTo("S12ALPHA 管理客户-已更新");
    assertThat(searchBody("已更新", adminToken)).contains("S12ALPHA 管理客户-已更新");

    // Delete removes the document from the index.
    okBody(perform(deleteRequest("/crm/customers/{id}", adminCustomerId), adminToken, null));
    assertThat(searchDocCount("CUSTOMER", adminCustomerId)).isEqualTo(0);
    assertThat(searchBody("已更新", adminToken)).doesNotContain("S12ALPHA 管理客户-已更新");

    // A user without search:global:use gets 403 even though they can list customers.
    String noSearchRole =
        createRole("S12_NOSEARCH", "S12 无搜索权限", "4", List.of(permId("crm:customer:list")));
    createUser("s12_nosearch", "1", List.of(noSearchRole), "s12_nosearch@example.com");
    String noSearchToken = loginAccess("s12_nosearch", PASSWORD);
    assertStandardError(
        perform(get("/search").param("keyword", "S12ALPHA"), noSearchToken, null), 403);

    // Rebuild is an audited ops endpoint: clear index manually, rebuild, search works again.
    jdbcTemplate.update("DELETE FROM search_document");
    assertThat(searchBody("S12SELF", adminToken)).doesNotContain("S12SELF 自建客户");
    MvcResult rebuilt = perform(post("/search/rebuild"), adminToken, null);
    String rebuildBody = okBody(rebuilt);
    assertThat(numberAt(rebuildBody, "$.data.indexed")).isGreaterThanOrEqualTo(1);
    assertThat(JsonPath.<Map<String, Object>>read(rebuildBody, "$.data.contributors"))
        .containsKey("crm");
    assertThat(searchBody("S12SELF", adminToken)).contains("S12SELF 自建客户");
    assertThat(searchBody("S12SELF", selfToken)).contains("S12SELF 自建客户");
    assertThat(
            JsonPath.<List<String>>read(searchBody("S12SELF", adminToken), "$.data.groups[*].type"))
        .contains("CUSTOMER");
  }

  // ------------------------------------------------------------------ 2 open app signature

  @Test
  void openAppSecretSignedApiReplayRotationAndDisable() throws Exception {
    Map<String, Object> created = createOpenApp("S12 签名应用", 100, List.of("profile", "crm.read"));
    String appId = (String) created.get("id");
    String appKey = (String) created.get("appKey");
    String secret = (String) created.get("secret");

    // secret is shown once, never returned by detail/list, stored only as AES-GCM ciphertext.
    String detail = okBody(perform(get("/open/apps/{id}", appId), adminToken, null));
    assertThat(detail).doesNotContain(secret);
    assertThat(detail).doesNotContain("appSecret");
    String cipher =
        jdbcTemplate.queryForObject(
            "SELECT secret_cipher FROM open_app WHERE id = ?", String.class, Long.parseLong(appId));
    assertThat(cipher).isNotNull().startsWith("v1:").isNotEqualTo(secret);
    assertThat(okBody(perform(get("/open/apps"), adminToken, null))).doesNotContain(secret);

    String ts = String.valueOf(Instant.now().getEpochSecond());
    String nonce = "s12-nonce-" + UUID.randomUUID();
    MvcResult ok = signedPing(appKey, secret, ts, nonce, "/open/api/v1/ping");
    assertThat(ok.getResponse().getStatus())
        .as(ok.getResponse().getContentAsString())
        .isEqualTo(200);
    assertThat(JsonPath.<String>read(ok.getResponse().getContentAsString(), "$.data.appKey"))
        .isEqualTo(appKey);

    // exact replay (same nonce) is rejected even though the signature is valid.
    MvcResult replay = signedPing(appKey, secret, ts, nonce, "/open/api/v1/ping");
    assertStandardError(replay, 401);
    assertThat(messageOf(replay)).contains("重放");

    // tampered signature rejected.
    String badNonce = "s12-nonce-" + UUID.randomUUID();
    MvcResult badSig =
        mockMvc
            .perform(
                get("/open/api/v1/ping")
                    .header("X-App-Key", appKey)
                    .header("X-Timestamp", ts)
                    .header("X-Nonce", badNonce)
                    .header("X-Signature", "deadbeef"))
            .andReturn();
    assertStandardError(badSig, 401);

    // stale timestamp rejected before nonce consumption.
    String oldTs = String.valueOf(Instant.now().getEpochSecond() - 3600);
    assertStandardError(
        signedPing(appKey, secret, oldTs, "s12-old-" + UUID.randomUUID(), "/open/api/v1/ping"),
        401);

    // disabled app rejects previously valid signatures.
    okBody(perform(post("/open/apps/{id}/disable", appId), adminToken, null));
    MvcResult disabled =
        signedPing(appKey, secret, ts, "s12-disabled-" + UUID.randomUUID(), "/open/api/v1/ping");
    assertStandardError(disabled, 401);
    assertThat(messageOf(disabled)).contains("禁用");

    // re-enable + rotate: the old secret stops working, the new one (shown once) works.
    okBody(perform(post("/open/apps/{id}/enable", appId), adminToken, null));
    MvcResult rotatedResult =
        perform(post("/open/apps/{id}/rotate-secret", appId), adminToken, null);
    String rotatedBody = okBody(rotatedResult);
    String newSecret = JsonPath.read(rotatedBody, "$.data.appSecret");
    assertThat(newSecret).isNotEqualTo(secret);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT secret_cipher FROM open_app WHERE id = ?",
                String.class,
                Long.parseLong(appId)))
        .isNotEqualTo(cipher);
    MvcResult oldSecret =
        signedPing(appKey, secret, ts, "s12-oldsecret-" + UUID.randomUUID(), "/open/api/v1/ping");
    assertStandardError(oldSecret, 401);
    MvcResult newSecretResult =
        signedPing(
            appKey, newSecret, ts, "s12-newsecret-" + UUID.randomUUID(), "/open/api/v1/ping");
    assertThat(newSecretResult.getResponse().getStatus())
        .as(newSecretResult.getResponse().getContentAsString())
        .isEqualTo(200);

    // ambiguous/unsupported type rejected; open apps endpoints require permissions.
    String noOpenRole = createRole("S12_NOOPEN", "S12 无开放平台权限", "4", List.of());
    createUser("s12_noopen", "1", List.of(noOpenRole), "s12_noopen@example.com");
    String noOpenToken = loginAccess("s12_noopen", PASSWORD);
    assertStandardError(perform(get("/open/apps"), noOpenToken, null), 403);
  }

  // ------------------------------------------------------------------ 3 rate limit + OAuth

  @Test
  void rateLimitAndOAuthAuthorizationCodeFlow() throws Exception {
    Map<String, Object> created =
        createOpenApp(
            "S12 限流与OAuth",
            3,
            List.of("profile", "crm.read"),
            List.of("https://partner.example.com/callback"));
    String appId = (String) created.get("id");
    String appKey = (String) created.get("appKey");
    String secret = (String) created.get("secret");

    String ts = String.valueOf(Instant.now().getEpochSecond());
    for (int i = 1; i <= 3; i++) {
      MvcResult allowed =
          signedPing(
              appKey, secret, ts, "s12-rate-" + i + "-" + UUID.randomUUID(), "/open/api/v1/ping");
      assertThat(allowed.getResponse().getStatus())
          .as("request " + i + ": " + allowed.getResponse().getContentAsString())
          .isEqualTo(200);
      assertThat(allowed.getResponse().getHeader("X-RateLimit-Remaining"))
          .isEqualTo(String.valueOf(3 - i));
    }
    MvcResult limited =
        signedPing(appKey, secret, ts, "s12-rate-4-" + UUID.randomUUID(), "/open/api/v1/ping");
    assertThat(limited.getResponse().getStatus()).isEqualTo(429);
    assertThat(limited.getResponse().getHeader("Retry-After")).isNotBlank();
    assertStandardError(limited, 429);
    assertThat(messageOf(limited)).contains("频繁");

    // The fixed-window Redis key must exist in production Redis; here assert the limiter rejected
    // after exactly N requests, which is the observable contract (in-memory fallback in H2 tests).
    // OAuth2: logged-in user authorizes, client secret + one-time code exchanges for a token.
    Map<String, Object> authorizePayload = new LinkedHashMap<>();
    authorizePayload.put("appKey", appKey);
    authorizePayload.put("redirectUri", "https://partner.example.com/callback");
    authorizePayload.put("scopes", List.of("profile"));
    authorizePayload.put("state", "s12-state");
    String authBody = okBody(perform(post("/open/oauth/authorize"), adminToken, authorizePayload));
    String code = JsonPath.read(authBody, "$.data.code");
    assertThat(JsonPath.<String>read(authBody, "$.data.state")).isEqualTo("s12-state");

    Map<String, Object> tokenPayload = new LinkedHashMap<>();
    tokenPayload.put("grantType", "authorization_code");
    tokenPayload.put("appKey", appKey);
    tokenPayload.put("appSecret", secret);
    tokenPayload.put("code", code);
    tokenPayload.put("redirectUri", "https://partner.example.com/callback");
    String tokenBody = okBody(perform(post("/open/oauth/token"), null, tokenPayload));
    String accessToken = JsonPath.read(tokenBody, "$.data.accessToken");
    assertThat(accessToken).startsWith("ot_");
    assertThat(JsonPath.<String>read(tokenBody, "$.data.tokenType")).isEqualTo("Bearer");
    String tokenHash =
        jdbcTemplate.queryForObject(
            "SELECT token_hash FROM open_oauth_token WHERE token_hash = ?",
            String.class,
            sha256Hex(accessToken));
    assertThat(tokenHash).isNotNull();
    // Token is stored only as a hash, never in plaintext.
    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM open_oauth_token", Integer.class))
        .isEqualTo(1);
    assertThat(accessToken).isNotEqualTo(tokenHash);

    MvcResult userinfo =
        mockMvc
            .perform(get("/open/oauth/userinfo").header("Authorization", "Bearer " + accessToken))
            .andReturn();
    String userinfoBody = okBody(userinfo);
    assertThat(JsonPath.<String>read(userinfoBody, "$.data.userId")).isEqualTo("1");
    assertThat(JsonPath.<String>read(userinfoBody, "$.data.appKey")).isEqualTo(appKey);

    // Authorization code is single-use.
    MvcResult reusedCode = perform(post("/open/oauth/token"), null, tokenPayload);
    assertStandardError(reusedCode, 401);
    assertThat(messageOf(reusedCode)).contains("授权码");

    // Wrong client secret is rejected; unknown redirect is rejected at authorize time.
    Map<String, Object> badToken = new LinkedHashMap<>(tokenPayload);
    Map<String, Object> auth2 = new LinkedHashMap<>(authorizePayload);
    String code2 =
        JsonPath.read(
            okBody(perform(post("/open/oauth/authorize"), adminToken, auth2)), "$.data.code");
    badToken.put("appSecret", "wrong");
    badToken.put("code", code2);
    assertStandardError(perform(post("/open/oauth/token"), null, badToken), 401);

    Map<String, Object> badRedirect = new LinkedHashMap<>(authorizePayload);
    badRedirect.put("redirectUri", "https://evil.example.com/callback");
    assertStandardError(perform(post("/open/oauth/authorize"), adminToken, badRedirect), 400);

    // A disabled app can neither authorize nor exchange tokens.
    okBody(perform(post("/open/apps/{id}/disable", appId), adminToken, null));
    assertStandardError(perform(post("/open/oauth/token"), null, tokenPayload), 401);
    Map<String, Object> authorizeDisabled = new LinkedHashMap<>(authorizePayload);
    assertStandardError(perform(post("/open/oauth/authorize"), adminToken, authorizeDisabled), 401);
  }

  // ------------------------------------------------------------------ 4 webhook

  @Test
  void webhookDeliverySignatureRetryAndLogs() throws Exception {
    List<RecordedRequest> calls = Collections.synchronizedList(new ArrayList<>());
    AtomicInteger counter = new AtomicInteger();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/hook",
        exchange -> {
          byte[] body = exchange.getRequestBody().readAllBytes();
          String raw = new String(body, StandardCharsets.UTF_8);
          int n = counter.incrementAndGet();
          calls.add(
              new RecordedRequest(
                  exchange.getRequestMethod(),
                  raw,
                  exchange.getRequestHeaders().getFirst("X-Webhook-Signature"),
                  exchange.getRequestHeaders().getFirst("X-Webhook-Timestamp"),
                  exchange.getRequestHeaders().getFirst("X-Webhook-Event"),
                  exchange.getRequestHeaders().getFirst("X-Webhook-Id"),
                  exchange.getRequestHeaders().getFirst("X-Webhook-Delivery")));
          int status = n < 3 ? 500 : 200;
          byte[] response = (status == 200 ? "ok" : "boom").getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "text/plain");
          exchange.sendResponseHeaders(status, response.length);
          exchange.getResponseBody().write(response);
          exchange.close();
        });
    server.start();
    String hookUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/hook";
    try {
      Map<String, Object> app = createOpenApp("S12 Webhook 应用", 100, List.of("profile"));
      Map<String, Object> webhookPayload = new LinkedHashMap<>();
      webhookPayload.put("appId", app.get("id"));
      webhookPayload.put("webhookName", "S12 客户事件");
      webhookPayload.put("url", hookUrl);
      webhookPayload.put("eventTypes", List.of("crm.customer.created"));
      String webhookBody = okBody(perform(post("/open/webhooks"), adminToken, webhookPayload));
      String webhookId = JsonPath.read(webhookBody, "$.data.webhook.id");
      String webhookSecret = JsonPath.read(webhookBody, "$.data.secret");
      assertThat(webhookSecret).startsWith("whsec_");
      assertThat(webhookBody).contains(webhookSecret);

      String webhookCipher =
          jdbcTemplate.queryForObject(
              "SELECT secret_cipher FROM open_webhook WHERE id = ?",
              String.class,
              Long.parseLong(webhookId));
      assertThat(webhookCipher).startsWith("v1:").isNotEqualTo(webhookSecret);
      assertThat(okBody(perform(get("/open/webhooks/{id}", webhookId), adminToken, null)))
          .doesNotContain(webhookSecret);

      // Business write → after-commit event → delivery created and attempted (first attempt 500).
      createCustomer("S12WEBHOOK 触发客户");
      assertThat(calls).hasSize(1);
      RecordedRequest first = calls.get(0);
      assertThat(first.method()).isEqualTo("POST");
      assertThat(first.event()).isEqualTo("crm.customer.created");
      assertThat(first.webhookId()).isEqualTo(webhookId);
      assertThat(first.deliveryId()).isNotBlank();
      String expectedSig =
          "sha256=" + hmacHex(webhookSecret, first.timestamp() + "." + first.body());
      assertThat(first.signature()).isEqualTo(expectedSig);
      assertThat(first.body()).contains("\"type\":\"crm.customer.created\"");

      String firstDeliveries =
          okBody(perform(get("/open/webhooks/{id}/deliveries", webhookId), adminToken, null));
      assertThat(numberAt(firstDeliveries, "$.data.total")).isEqualTo(1);
      assertThat(JsonPath.<String>read(firstDeliveries, "$.data.list[0].status"))
          .isEqualTo("PENDING");
      assertThat(numberAt(firstDeliveries, "$.data.list[0].attempts")).isEqualTo(1);
      assertThat(numberAt(firstDeliveries, "$.data.list[0].lastHttpStatus")).isEqualTo(500);
      assertThat(JsonPath.<String>read(firstDeliveries, "$.data.list[0].nextRetryAt")).isNotBlank();
      String deliveryId = JsonPath.read(firstDeliveries, "$.data.list[0].id");

      // Manual retry #1 → second attempt still 500, attempts=2, still PENDING with a next retry.
      String second =
          okBody(
              perform(
                  post("/open/webhooks/{id}/deliveries/{did}/retry", webhookId, deliveryId),
                  adminToken,
                  null));
      assertThat(JsonPath.<String>read(second, "$.data.status")).isEqualTo("PENDING");
      assertThat(numberAt(second, "$.data.attempts")).isEqualTo(2);
      assertThat(calls).hasSize(2);

      // Manual retry #2 → third attempt 200 → SUCCESS, attempts=3, deliveredAt set.
      String third =
          okBody(
              perform(
                  post("/open/webhooks/{id}/deliveries/{did}/retry", webhookId, deliveryId),
                  adminToken,
                  null));
      assertThat(JsonPath.<String>read(third, "$.data.status")).isEqualTo("SUCCESS");
      assertThat(numberAt(third, "$.data.attempts")).isEqualTo(3);
      assertThat(numberAt(third, "$.data.lastHttpStatus")).isEqualTo(200);
      assertThat(JsonPath.<String>read(third, "$.data.deliveredAt")).isNotBlank();
      assertThat(calls).hasSize(3);
      // Signature remains correct on retries (same payload, fresh timestamp).
      RecordedRequest thirdRequest = calls.get(2);
      assertThat(thirdRequest.signature())
          .isEqualTo(
              "sha256="
                  + hmacHex(webhookSecret, thirdRequest.timestamp() + "." + thirdRequest.body()));

      // A SUCCESS delivery cannot be retried again, and logs remain one row with final state.
      assertStandardError(
          perform(
              post("/open/webhooks/{id}/deliveries/{did}/retry", webhookId, deliveryId),
              adminToken,
              null),
          400);
      String finalList =
          okBody(perform(get("/open/webhooks/{id}/deliveries", webhookId), adminToken, null));
      assertThat(numberAt(finalList, "$.data.total")).isEqualTo(1);
      assertThat(JsonPath.<String>read(finalList, "$.data.list[0].status")).isEqualTo("SUCCESS");

      // Disabled subscription receives no new delivery.
      okBody(perform(post("/open/webhooks/{id}/disable", webhookId), adminToken, null));
      createCustomer("S12WEBHOOK-DISABLED 客户");
      String afterDisable =
          okBody(perform(get("/open/webhooks/{id}/deliveries", webhookId), adminToken, null));
      assertThat(numberAt(afterDisable, "$.data.total")).isEqualTo(1);
    } finally {
      server.stop(0);
    }
  }

  // ------------------------------------------------------------------ 5 knowledge base

  @Test
  void knowledgeBaseVisibilityVersionsRollbackAndFullTextSearch() throws Exception {
    String readerRole =
        createRole(
            "S12_KB_READER",
            "S12 知识库读者",
            "4",
            List.of(
                permId("kb:space:list"),
                permId("kb:doc:list"),
                permId("kb:doc:read"),
                permId("search:global:use")));
    String outsiderRole =
        createRole(
            "S12_KB_OUTSIDER",
            "S12 知识库外部人",
            "4",
            List.of(
                permId("kb:space:list"),
                permId("kb:doc:list"),
                permId("kb:doc:read"),
                permId("search:global:use")));
    createUser("s12_reader", "1", List.of(readerRole), "s12_reader@example.com");
    createUser("s12_outsider", "1", List.of(outsiderRole), "s12_outsider@example.com");
    String readerToken = loginAccess("s12_reader", PASSWORD);
    String outsiderToken = loginAccess("s12_outsider", PASSWORD);

    // Role-restricted space: only reader role (and admin role 1) may see anything in it.
    String privateSpaceId = createSpace("S12 私密知识库", "ROLES", List.of(readerRole, "1"));
    String folderId = createDoc(privateSpaceId, "0", "S12 手册目录", "DIR", null, "INHERIT", List.of());
    String restrictedDocId =
        createDoc(
            privateSpaceId,
            folderId,
            "S12 私密手册",
            "DOC",
            "# S12 私密手册\n\nS12SPACE 仅指定角色可见内容。",
            "INHERIT",
            List.of());
    String published =
        okBody(perform(post("/kb/docs/{id}/publish", restrictedDocId), adminToken, Map.of()));
    assertThat(JsonPath.<String>read(published, "$.data.status")).isEqualTo("PUBLISHED");
    assertThat(numberAt(published, "$.data.currentVersion")).isEqualTo(1);

    // Published doc entered the index; reader sees it, outsider cannot see it in search nor API.
    assertThat(searchDocCount("KB_DOC", restrictedDocId)).isEqualTo(1);
    String readerSearch = searchBody("S12SPACE", readerToken, "KB_DOC");
    assertThat(numberAt(readerSearch, "$.data.total")).isEqualTo(1);
    assertThat(JsonPath.<List<String>>read(readerSearch, "$.data.groups[0].items[*].title"))
        .contains("S12 私密手册");
    assertThat(numberAt(searchBody("S12SPACE", outsiderToken, "KB_DOC"), "$.data.total"))
        .isEqualTo(0);
    assertStandardError(perform(get("/kb/docs/{id}", restrictedDocId), outsiderToken, null), 404);
    assertStandardError(
        perform(get("/kb/docs").param("spaceId", privateSpaceId), outsiderToken, null), 404);
    assertStandardError(perform(get("/kb/spaces/{id}", privateSpaceId), outsiderToken, null), 404);
    assertThat(okBody(perform(get("/kb/spaces"), outsiderToken, null))).doesNotContain("S12 私密知识库");

    // Public space with a RESTRICTED document: outsiders see the space but not the document.
    String publicSpaceId = createSpace("S12 公共知识库", "PUBLIC", List.of());
    String restrictedId =
        createDoc(
            publicSpaceId,
            "0",
            "S12 角色限定文档",
            "DOC",
            "S12RESTRICTED 文档正文",
            "RESTRICTED",
            List.of(readerRole));
    okBody(perform(post("/kb/docs/{id}/publish", restrictedId), adminToken, Map.of()));
    assertThat(numberAt(searchBody("S12RESTRICTED", outsiderToken, "KB_DOC"), "$.data.total"))
        .isEqualTo(0);
    assertThat(numberAt(searchBody("S12RESTRICTED", readerToken, "KB_DOC"), "$.data.total"))
        .isEqualTo(1);
    String outsiderDocs =
        okBody(perform(get("/kb/docs").param("spaceId", publicSpaceId), outsiderToken, null));
    assertThat(outsiderDocs).doesNotContain("S12 角色限定文档");
    assertStandardError(perform(get("/kb/docs/{id}", restrictedId), outsiderToken, null), 404);
    // reader can list it but has no kb:doc:edit permission, so writes are forbidden.
    String readerDocs =
        okBody(perform(get("/kb/docs").param("spaceId", publicSpaceId), readerToken, null));
    assertThat(readerDocs).contains("S12 角色限定文档");
    Map<String, Object> editAttempt = new LinkedHashMap<>();
    editAttempt.put("parentId", "0");
    editAttempt.put("docName", "越权修改");
    editAttempt.put("content", "x");
    editAttempt.put("visibility", "INHERIT");
    editAttempt.put("visibleRoles", List.of());
    assertStandardError(perform(put("/kb/docs/{id}", restrictedId), readerToken, editAttempt), 403);

    // Draft/publish/versions/rollback.
    String docId =
        createDoc(publicSpaceId, "0", "S12 版本文档", "DOC", "S12VER v1 原始内容", "INHERIT", List.of());
    String draft = okBody(perform(get("/kb/docs/{id}", docId), adminToken, null));
    assertThat(JsonPath.<String>read(draft, "$.data.status")).isEqualTo("DRAFT");
    // Draft is not indexed and not readable by a read-only outsider.
    assertThat(searchDocCount("KB_DOC", docId)).isEqualTo(0);
    assertStandardError(perform(get("/kb/docs/{id}", docId), outsiderToken, null), 404);

    String v1 =
        okBody(
            perform(post("/kb/docs/{id}/publish", docId), adminToken, Map.of("remark", "first")));
    assertThat(numberAt(v1, "$.data.publishedVersion")).isEqualTo(1);
    assertThat(searchBody("S12VER", outsiderToken, "KB_DOC")).contains("S12 版本文档");
    assertThat(searchBody("S12VER", outsiderToken, "KB_DOC")).contains("v1 原始内容");

    // Edit turns a published doc back into DRAFT and removes it from search until republished.
    Map<String, Object> edit = new LinkedHashMap<>();
    edit.put("parentId", "0");
    edit.put("docName", "S12 版本文档");
    edit.put("content", "S12VER v2 更新内容");
    edit.put("visibility", "INHERIT");
    edit.put("visibleRoles", List.of());
    String edited = okBody(perform(put("/kb/docs/{id}", docId), adminToken, edit));
    assertThat(JsonPath.<String>read(edited, "$.data.status")).isEqualTo("DRAFT");
    assertThat(numberAt(searchBody("S12VER", outsiderToken, "KB_DOC"), "$.data.total"))
        .isEqualTo(0);
    // Re-publish creates v2 with the new content.
    String v2 =
        okBody(
            perform(post("/kb/docs/{id}/publish", docId), adminToken, Map.of("remark", "second")));
    assertThat(numberAt(v2, "$.data.publishedVersion")).isEqualTo(2);
    assertThat(searchBody("v2 更新", outsiderToken, "KB_DOC")).contains("S12 版本文档");

    String versionsBody = okBody(perform(get("/kb/docs/{id}/versions", docId), adminToken, null));
    assertThat(JsonPath.<List<Integer>>read(versionsBody, "$.data[*].versionNo"))
        .containsExactly(2, 1);
    assertThat(JsonPath.<String>read(versionsBody, "$.data[0].remark")).isEqualTo("second");
    assertThat(JsonPath.<String>read(versionsBody, "$.data[1].remark")).isEqualTo("first");

    // Roll back to v1: append-only new version v3, content of v1, searchable immediately.
    String rolled =
        okBody(
            perform(
                post("/kb/docs/{id}/rollback/{versionNo}", docId, 1),
                adminToken,
                Map.of("remark", "回到第一版")));
    assertThat(numberAt(rolled, "$.data.publishedVersion")).isEqualTo(3);
    assertThat(JsonPath.<String>read(rolled, "$.data.content")).isEqualTo("S12VER v1 原始内容");
    assertThat(JsonPath.<String>read(rolled, "$.data.status")).isEqualTo("PUBLISHED");
    String finalVersions = okBody(perform(get("/kb/docs/{id}/versions", docId), adminToken, null));
    assertThat(JsonPath.<List<Integer>>read(finalVersions, "$.data[*].versionNo"))
        .containsExactly(3, 2, 1);
    assertThat(JsonPath.<String>read(finalVersions, "$.data[0].remark")).isEqualTo("回到第一版");
    assertThat(searchBody("v2 更新", outsiderToken, "KB_DOC")).doesNotContain("S12 版本文档");
    String rolledSearch = searchBody("v1 原始内容", outsiderToken, "KB_DOC");
    assertThat(rolledSearch).contains("S12 版本文档");

    // Changing the space to ROLES excludes the outsider from search + tree on the next read.
    String privateRoleSpaceId = createSpace("S12 变更可见空间", "PUBLIC", List.of());
    String roleDoc =
        createDoc(
            privateRoleSpaceId, "0", "S12 空间可见性文档", "DOC", "S12CHANGE 正文", "INHERIT", List.of());
    okBody(perform(post("/kb/docs/{id}/publish", roleDoc), adminToken, Map.of()));
    assertThat(numberAt(searchBody("S12CHANGE", outsiderToken, "KB_DOC"), "$.data.total"))
        .isEqualTo(1);
    Map<String, Object> spaceUpdate = new LinkedHashMap<>();
    spaceUpdate.put("spaceName", "S12 变更可见空间");
    spaceUpdate.put("visibility", "ROLES");
    spaceUpdate.put("visibleRoles", List.of(readerRole));
    okBody(perform(put("/kb/spaces/{id}", privateRoleSpaceId), adminToken, spaceUpdate));
    assertThat(numberAt(searchBody("S12CHANGE", outsiderToken, "KB_DOC"), "$.data.total"))
        .isEqualTo(0);
    assertThat(numberAt(searchBody("S12CHANGE", readerToken, "KB_DOC"), "$.data.total"))
        .isEqualTo(1);
    assertStandardError(perform(get("/kb/docs/{id}", roleDoc), outsiderToken, null), 404);

    // KB rebuild contributor restores published docs after clearing the index.
    jdbcTemplate.update("DELETE FROM search_document WHERE doc_type = 'KB_DOC'");
    MvcResult rebuild = perform(post("/search/rebuild"), adminToken, null);
    assertThat(JsonPath.<Integer>read(okBody(rebuild), "$.data.contributors['knowledge-base']"))
        .isGreaterThanOrEqualTo(1);
    assertThat(searchBody("v1 原始内容", outsiderToken, "KB_DOC")).contains("S12 版本文档");
  }

  // ------------------------------------------------------------------ helpers

  private String createCustomer(String name) throws Exception {
    return createCustomerAs(adminToken, name);
  }

  private String createCustomerAs(String token, String name) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerName", name);
    String body = okBody(perform(post("/crm/customers"), token, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private int searchDocCount(String docType, String docId) {
    Integer count =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM search_document WHERE doc_type = ? AND doc_id = ? AND deleted = 0",
            Integer.class,
            docType,
            docId);
    return count == null ? 0 : count;
  }

  private String searchDocTitle(String docType, String docId) {
    return jdbcTemplate.queryForObject(
        "SELECT title FROM search_document WHERE doc_type = ? AND doc_id = ? AND deleted = 0",
        String.class,
        docType,
        docId);
  }

  private String searchBody(String keyword, String token) throws Exception {
    return searchBody(keyword, token, null);
  }

  private String searchBody(String keyword, String token, String types) throws Exception {
    var builder = get("/search").param("keyword", keyword);
    if (types != null) builder.param("types", types);
    return okBody(perform(builder, token, null));
  }

  private Map<String, Object> createOpenApp(String name, int rateLimit, List<String> scopes)
      throws Exception {
    return createOpenApp(name, rateLimit, scopes, List.of());
  }

  private Map<String, Object> createOpenApp(
      String name, int rateLimit, List<String> scopes, List<String> redirectUris) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("appName", name);
    payload.put("description", "Stage12 integration test app");
    payload.put("scopes", scopes);
    payload.put("rateLimitPerMinute", rateLimit);
    payload.put("redirectUris", redirectUris);
    String body = okBody(perform(post("/open/apps"), adminToken, payload));
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", JsonPath.read(body, "$.data.app.id"));
    out.put("appKey", JsonPath.read(body, "$.data.app.appKey"));
    out.put("secret", JsonPath.read(body, "$.data.appSecret"));
    return out;
  }

  private MvcResult signedPing(
      String appKey, String secret, String timestamp, String nonce, String path) throws Exception {
    String canonical =
        appKey + "\n" + timestamp + "\n" + nonce + "\nGET\n" + path + "\n" + sha256Hex("");
    String signature = hmacHex(secret, canonical);
    return mockMvc
        .perform(
            get(path)
                .header("X-App-Key", appKey)
                .header("X-Timestamp", timestamp)
                .header("X-Nonce", nonce)
                .header("X-Signature", signature))
        .andReturn();
  }

  private String createSpace(String name, String visibility, List<String> roles) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("spaceName", name);
    payload.put("description", "Stage12 integration test space");
    payload.put("visibility", visibility);
    payload.put("visibleRoles", roles);
    String body = okBody(perform(post("/kb/spaces"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private String createDoc(
      String spaceId,
      String parentId,
      String name,
      String type,
      String content,
      String visibility,
      List<String> roles)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("spaceId", spaceId);
    payload.put("parentId", parentId);
    payload.put("docName", name);
    payload.put("docType", type);
    payload.put("content", content);
    payload.put("visibility", visibility);
    payload.put("visibleRoles", roles);
    payload.put("sortNo", 0);
    String body = okBody(perform(post("/kb/docs"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private long permId(String code) {
    Long id =
        jdbcTemplate.queryForObject(
            "SELECT id FROM sys_permission WHERE permission_code = ?", Long.class, code);
    assertThat(id).as("permission " + code).isNotNull();
    return id;
  }

  private String createRole(String code, String name, String dataScope, List<Long> permissionIds)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
    if (dataScope != null) payload.put("dataScope", dataScope);
    String body = okBody(perform(post("/system/roles"), adminToken, payload));
    String id = JsonPath.read(body, "$.data.id");
    if (!permissionIds.isEmpty()) {
      okBody(
          perform(
              put("/system/roles/{id}/permissions", id),
              adminToken,
              Map.of("permissionIds", permissionIds)));
    }
    return id;
  }

  private String createUser(String username, Object deptId, List<String> roleIds, String email)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", PASSWORD);
    payload.put("nickname", username);
    payload.put("deptId", deptId);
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
      throw new AssertionError(
          "login failed: "
              + result.getResponse().getStatus()
              + " "
              + result.getResponse().getContentAsString());
    }
    return JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
  }

  private MvcResult perform(
      AbstractMockHttpServletRequestBuilder<?> builder, String accessToken, Object payload)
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

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder deleteRequest(
      String template, Object... vars) {
    return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
        template, vars);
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
  }

  private String messageOf(MvcResult result) throws Exception {
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    return String.valueOf(body.get("message"));
  }

  private long numberAt(String body, String path) {
    Object value = JsonPath.read(body, path);
    if (value == null) return 0;
    if (value instanceof Number number) return number.longValue();
    return Long.parseLong(String.valueOf(value));
  }

  private static String sha256Hex(String value) throws Exception {
    byte[] digest =
        MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    return hex(digest);
  }

  private static String hmacHex(String secret, String data) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    return hex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
  }

  private static String hex(byte[] bytes) {
    StringBuilder sb = new StringBuilder(bytes.length * 2);
    for (byte b : bytes) sb.append(String.format("%02x", b));
    return sb.toString();
  }

  private record RecordedRequest(
      String method,
      String body,
      String signature,
      String timestamp,
      String event,
      String webhookId,
      String deliveryId) {}

  // ------------------------------------------------------------------ cleanup

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM kb_doc_version");
    jdbcTemplate.update("DELETE FROM kb_doc");
    jdbcTemplate.update("DELETE FROM kb_space");
    jdbcTemplate.update("DELETE FROM open_webhook_delivery");
    jdbcTemplate.update("DELETE FROM open_webhook");
    jdbcTemplate.update("DELETE FROM open_oauth_token");
    jdbcTemplate.update("DELETE FROM open_oauth_code");
    jdbcTemplate.update("DELETE FROM open_app");
    jdbcTemplate.update("DELETE FROM search_document");
    jdbcTemplate.update("DELETE FROM crm_customer");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's12_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's12_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S12_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S12_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_dept WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S12_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S12_%'");
    jdbcTemplate.update("DELETE FROM sys_audit_log WHERE module IN ('search','open','kb')");
  }
}
