package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.enterprise.platform.iam.store.AuthStore;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 14 abuse rate limiting: captcha, login and the public payment callback return HTTP 429 with
 * a unified error body and Retry-After once the per-minute per-IP quota is exceeded. Runs in its
 * own context with deliberately low quotas.
 */
@SpringBootTest(
    properties = {
      "platform.security.rate-limit.enabled=true",
      "platform.security.rate-limit.captcha-per-minute=2",
      "platform.security.rate-limit.login-per-minute=2",
      "platform.security.rate-limit.callback-per-minute=2"
    })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage14RateLimitIntegrationTests {

  @Autowired private MockMvc mockMvc;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;

  @Test
  void captchaLoginAndPaymentCallbackAreRateLimitedWithUnified429() throws Exception {
    // ---- captcha: 2 allowed, 3rd is 429
    for (int i = 0; i < 2; i++) {
      assertThat(mockMvc.perform(get("/auth/captcha")).andReturn().getResponse().getStatus())
          .isEqualTo(200);
    }
    MvcResult limitedCaptcha = mockMvc.perform(get("/auth/captcha")).andReturn();
    assertThat(limitedCaptcha.getResponse().getStatus()).isEqualTo(429);
    assertThat(limitedCaptcha.getResponse().getHeader("Retry-After")).isNotBlank();
    assertThat(limitedCaptcha.getResponse().getHeader("X-RateLimit-Limit")).isEqualTo("2");
    String body = limitedCaptcha.getResponse().getContentAsString();
    assertThat(body).contains("\"code\":429").contains("\"message\":\"请求过于频繁，请稍后重试\"");
    assertThat(body).contains("\"traceId\"");
    assertThat(limitedCaptcha.getResponse().getHeader("X-Trace-Id")).isNotBlank();

    // ---- login: 2 attempts allowed, 3rd is 429 (valid captcha, so reject is purely rate limit)
    for (int i = 0; i < 2; i++) {
      String uuid = UUID.randomUUID().toString();
      authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("username", "admin");
      payload.put("password", "Admin@123456");
      payload.put("uuid", uuid);
      payload.put("code", "ab12");
      MvcResult login =
          mockMvc
              .perform(
                  post("/auth/login")
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(jsonMapper.writeValueAsString(payload)))
              .andReturn();
      assertThat(login.getResponse().getStatus()).isEqualTo(200);
    }
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> third = new LinkedHashMap<>();
    third.put("username", "admin");
    third.put("password", "Admin@123456");
    third.put("uuid", uuid);
    third.put("code", "ab12");
    MvcResult limitedLogin =
        mockMvc
            .perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(jsonMapper.writeValueAsString(third)))
            .andReturn();
    assertThat(limitedLogin.getResponse().getStatus()).isEqualTo(429);
    assertThat(limitedLogin.getResponse().getHeader("Retry-After")).isNotBlank();

    // ---- payment callback: 2 attempts allowed (processed/denied by signature), 3rd is 429
    for (int i = 0; i < 2; i++) {
      MvcResult cb =
          mockMvc
              .perform(
                  post("/billing/public/payment-callback")
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(
                          "{\"paymentNo\":\"x\",\"callbackId\":\"c\",\"providerTxnId\":\"t\",\"amount\":1,\"currency\":\"CNY\",\"status\":\"SUCCESS\"}")
                      .header("X-Billing-Signature", "bad")
                      .header(
                          "X-Billing-Timestamp", String.valueOf(System.currentTimeMillis() / 1000))
                      .header("X-Billing-Nonce", "N-" + i))
              .andReturn();
      assertThat(cb.getResponse().getStatus()).isNotEqualTo(429);
    }
    MvcResult limitedCallback =
        mockMvc
            .perform(
                post("/billing/public/payment-callback")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}")
                    .header("X-Billing-Signature", "bad")
                    .header(
                        "X-Billing-Timestamp", String.valueOf(System.currentTimeMillis() / 1000))
                    .header("X-Billing-Nonce", "N-3"))
            .andReturn();
    assertThat(limitedCallback.getResponse().getStatus()).isEqualTo(429);
    assertThat(limitedCallback.getResponse().getHeader("Retry-After")).isNotBlank();
  }
}
