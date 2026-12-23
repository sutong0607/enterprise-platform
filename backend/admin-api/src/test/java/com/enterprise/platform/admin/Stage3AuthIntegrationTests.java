package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.config.SecurityProperties;
import com.enterprise.platform.iam.security.JwtService;
import com.enterprise.platform.iam.service.PermissionService;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage3AuthIntegrationTests {

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private JwtService jwtService;
  @Autowired private PermissionService permissionService;
  @Autowired private SecurityProperties securityProperties;

  @BeforeEach
  void cleanAuthState() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    jdbcTemplate.update("DELETE FROM sys_login_log");
    permissionService.evictUserPermissions(1L, 1L);
  }

  @AfterEach
  void clearTenantContext() {
    TenantContext.clear();
  }

  @Test
  void captchaEndpointReturnsPngAndStoresAnswerInAuthStore() throws Exception {
    MvcResult result = mockMvc.perform(get("/auth/captcha")).andExpect(status().isOk()).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    String body = result.getResponse().getContentAsString();
    String uuid = JsonPath.read(body, "$.data.uuid");
    String imageBase64 = JsonPath.read(body, "$.data.imageBase64");

    assertThat(uuid).isNotBlank();
    assertThat(imageBase64).isNotBlank();
    byte[] image = Base64.getDecoder().decode(imageBase64);
    assertThat(image.length).isGreaterThan(100);
    assertThat(image[0] & 0xff).isEqualTo(0x89);
    assertThat(image[1] & 0xff).isEqualTo(0x50);
    String stored = authStore.getCaptchaValue(uuid);
    assertThat(stored).isNotBlank().hasSize(4);
  }

  @Test
  void successfulLoginReturnsTokensUserPermissionsAndWritesLoginLog() throws Exception {
    MvcResult result = attemptLogin("admin", "Admin@123456");
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    String body = result.getResponse().getContentAsString();

    assertThat((Integer) JsonPath.read(body, "$.code")).isZero();
    String accessToken = JsonPath.read(body, "$.data.accessToken");
    String refreshToken = JsonPath.read(body, "$.data.refreshToken");
    assertThat(accessToken).isNotBlank();
    assertThat(refreshToken).isNotBlank().isNotEqualTo(accessToken);
    assertThat((String) JsonPath.read(body, "$.data.tokenType")).isEqualTo("Bearer");
    assertThat(((Number) JsonPath.read(body, "$.data.expiresIn")).longValue()).isEqualTo(1800L);
    assertThat((String) JsonPath.read(body, "$.data.user.username")).isEqualTo("admin");
    assertThat((String) JsonPath.read(body, "$.data.user.id")).isEqualTo("1");
    assertThat((List<String>) JsonPath.read(body, "$.data.permissions"))
        .contains("dashboard:overview:view", "system:user:list", "system:user:create");

    JwtService.AccessTokenClaims claims = jwtService.parseAccessToken(accessToken);
    assertThat(claims.userId()).isEqualTo(1L);
    assertThat(claims.tenantId()).isEqualTo(1L);
    assertThat(claims.username()).isEqualTo("admin");
    assertThat(claims.jti()).isNotBlank();
    assertThat(claims.permissions()).contains("system:role:list");

    Map<String, Object> payload = jwtPayload(accessToken);
    assertThat(payload)
        .containsKeys("userId", "tenantId", "jti", "permissions", "permDigest", "exp");
    assertThat(payload.get("permDigest")).isNotNull();
    assertThat(String.valueOf(payload.get("permDigest"))).hasSize(64);

    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE username = 'admin' AND success = 1",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  void wrongPasswordAndUnknownUsernameReturnSameErrorAndDoNotRevealExistence() throws Exception {
    MvcResult wrongPassword = attemptLogin("admin", "definitely-wrong");
    MvcResult unknownUser = attemptLogin("not-an-existing-user", "definitely-wrong");

    assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);
    assertThat(unknownUser.getResponse().getStatus()).isEqualTo(401);
    String first = wrongPassword.getResponse().getContentAsString();
    String second = unknownUser.getResponse().getContentAsString();
    assertThat(JsonPath.read(first, "$.code").toString()).isEqualTo("401");
    assertThat(JsonPath.read(second, "$.code").toString()).isEqualTo("401");
    assertThat((String) JsonPath.read(first, "$.message")).isEqualTo("用户名或密码错误");
    assertThat((String) JsonPath.read(second, "$.message")).isEqualTo("用户名或密码错误");
    assertThat(first).doesNotContain("不存在").doesNotContain("not-an-existing-user");
    assertThat(second).doesNotContain("不存在");
    assertThat(first).contains("\"data\":null");
    assertThat(first).contains("\"traceId\":");

    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_login_log", Integer.class))
        .isEqualTo(2);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE username = 'admin' AND success = 0",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  void repeatedFailuresLockTheAccount() throws Exception {
    int maxFailures = securityProperties.loginMaxFailures();
    for (int i = 1; i < maxFailures; i++) {
      MvcResult result = attemptLogin("admin", "wrong-" + i);
      assertThat(result.getResponse().getStatus()).isEqualTo(401);
      assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.message"))
          .isEqualTo("用户名或密码错误");
    }
    MvcResult threshold = attemptLogin("admin", "wrong-threshold");
    assertThat(threshold.getResponse().getStatus()).isEqualTo(401);
    assertThat((String) JsonPath.read(threshold.getResponse().getContentAsString(), "$.message"))
        .contains("账号已锁定");

    MvcResult afterLock = attemptLogin("admin", "Admin@123456");
    assertThat(afterLock.getResponse().getStatus()).isEqualTo(401);
    assertThat((String) JsonPath.read(afterLock.getResponse().getContentAsString(), "$.message"))
        .contains("账号已锁定");
  }

  @Test
  void meWithoutTokenReturns401StandardResult() throws Exception {
    MvcResult result = mockMvc.perform(get("/auth/me")).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(401);
    assertThat(
            MediaType.APPLICATION_JSON.isCompatibleWith(
                MediaType.parseMediaType(result.getResponse().getContentType())))
        .isTrue();
    String body = result.getResponse().getContentAsString();
    assertThat((Integer) JsonPath.read(body, "$.code")).isEqualTo(401);
    assertThat((String) JsonPath.read(body, "$.message")).isNotBlank();
    assertThat(body).contains("\"data\":null");
    assertThat((String) JsonPath.read(body, "$.traceId"))
        .isNotBlank()
        .isEqualTo(result.getResponse().getHeader("X-Trace-Id"));
  }

  @Test
  void meWithTokenReturnsUserPermissionsRolesAndMenuTree() throws Exception {
    Tokens tokens = loginTokens();
    MvcResult result =
        mockMvc
            .perform(
                get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
            .andExpect(status().isOk())
            .andReturn();
    String body = result.getResponse().getContentAsString();
    assertThat((Integer) JsonPath.read(body, "$.code")).isZero();
    assertThat((String) JsonPath.read(body, "$.data.user.username")).isEqualTo("admin");
    assertThat((String) JsonPath.read(body, "$.data.user.tenantId")).isEqualTo("1");
    assertThat((List<String>) JsonPath.read(body, "$.data.permissions"))
        .contains("system:user:list", "system:role:list");
    assertThat((List<String>) JsonPath.read(body, "$.data.roles")).contains("SUPER_ADMIN");
    assertThat((List<?>) JsonPath.read(body, "$.data.menus")).isNotEmpty();
    assertThat(body).contains("\"menuName\":\"系统管理\"").contains("\"children\":[");
    assertThat(body).contains("\"menuName\":\"用户管理\"").contains("\"menuName\":\"新增用户\"");
  }

  @Test
  void refreshRotatesOldTokenAndOldRefreshIsRejected() throws Exception {
    Tokens first = loginTokens();
    MvcResult refreshed =
        mockMvc
            .perform(
                post("/auth/refresh")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("refreshToken", first.refreshToken()))))
            .andReturn();
    assertThat(refreshed.getResponse().getStatus()).isEqualTo(200);
    String refreshedBody = refreshed.getResponse().getContentAsString();
    String secondAccess = JsonPath.read(refreshedBody, "$.data.accessToken");
    String secondRefresh = JsonPath.read(refreshedBody, "$.data.refreshToken");
    assertThat(secondAccess).isNotEqualTo(first.accessToken());
    assertThat(secondRefresh).isNotEqualTo(first.refreshToken());
    assertThat(jwtService.parseAccessToken(secondAccess).jti())
        .isNotEqualTo(jwtService.parseAccessToken(first.accessToken()).jti());

    MvcResult replay =
        mockMvc
            .perform(
                post("/auth/refresh")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("refreshToken", first.refreshToken()))))
            .andReturn();
    assertThat(replay.getResponse().getStatus()).isEqualTo(401);
    assertThat((Integer) JsonPath.read(replay.getResponse().getContentAsString(), "$.code"))
        .isEqualTo(401);
    assertThat((String) JsonPath.read(replay.getResponse().getContentAsString(), "$.message"))
        .isNotBlank();
    assertThat(replay.getResponse().getContentAsString()).contains("\"traceId\":");

    mockMvc
        .perform(get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + secondAccess))
        .andExpect(status().isOk());
  }

  @Test
  void logoutBlacklistsAccessTokenAndRevokesRefreshToken() throws Exception {
    Tokens tokens = loginTokens();
    MvcResult logout =
        mockMvc
            .perform(
                post("/auth/logout")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("refreshToken", tokens.refreshToken()))))
            .andReturn();
    assertThat(logout.getResponse().getStatus()).isEqualTo(200);
    assertThat((Integer) JsonPath.read(logout.getResponse().getContentAsString(), "$.code"))
        .isZero();

    MvcResult afterLogout =
        mockMvc
            .perform(
                get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
            .andReturn();
    assertThat(afterLogout.getResponse().getStatus()).isEqualTo(401);
    assertThat((Integer) JsonPath.read(afterLogout.getResponse().getContentAsString(), "$.code"))
        .isEqualTo(401);
    assertThat(afterLogout.getResponse().getContentAsString()).contains("\"traceId\":");

    MvcResult refreshAfterLogout =
        mockMvc
            .perform(
                post("/auth/refresh")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("refreshToken", tokens.refreshToken()))))
            .andReturn();
    assertThat(refreshAfterLogout.getResponse().getStatus()).isEqualTo(401);
  }

  @Test
  void permissionCacheCanBeEvictedForRoleChanges() throws Exception {
    loginTokens();
    assertThat(authStore.getCachedPermissions(1L, 1L)).isNotNull();
    permissionService.evictUserPermissions(1L, 1L);
    assertThat(authStore.getCachedPermissions(1L, 1L)).isNull();
    Tokens tokens = loginTokens();
    assertThat(authStore.getCachedPermissions(1L, 1L)).isNotNull();
    mockMvc
        .perform(
            get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
        .andExpect(status().isOk());
    assertThat(authStore.getCachedPermissions(1L, 1L)).isNotNull();
  }

  @Test
  void methodSecurityDenialReturns403StandardResult() throws Exception {
    Tokens tokens = loginTokens();
    MvcResult result =
        mockMvc
            .perform(
                get("/test/security/forbidden")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
            .andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(403);
    String body = result.getResponse().getContentAsString();
    assertThat((Integer) JsonPath.read(body, "$.code")).isEqualTo(403);
    assertThat((String) JsonPath.read(body, "$.message")).isNotBlank();
    assertThat(body).contains("\"data\":null");
    assertThat((String) JsonPath.read(body, "$.traceId"))
        .isNotBlank()
        .isEqualTo(result.getResponse().getHeader("X-Trace-Id"));
  }

  private MvcResult attemptLogin(String username, String password) throws Exception {
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("uuid", uuid);
    payload.put("code", "ab12");
    return mockMvc
        .perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(json(payload)))
        .andReturn();
  }

  private Tokens loginTokens() throws Exception {
    MvcResult result = attemptLogin("admin", "Admin@123456");
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    String body = result.getResponse().getContentAsString();
    return new Tokens(
        JsonPath.read(body, "$.data.accessToken"), JsonPath.read(body, "$.data.refreshToken"));
  }

  private String json(Object value) {
    return jsonMapper.writeValueAsString(value);
  }

  private Map<String, Object> jwtPayload(String token) {
    String[] parts = token.split("\\.");
    assertThat(parts).hasSize(3);
    String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
    return jsonMapper.readValue(payload, Map.class);
  }

  private record Tokens(String accessToken, String refreshToken) {}
}
