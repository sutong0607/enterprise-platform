package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.billing.config.BillingProperties;
import com.enterprise.platform.billing.support.BillingCrypto;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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
 * Stage 12-2 billing integration: plans, subscriptions, usage quotas, bills, invoices, callbacks.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage12BillingIntegrationTests {

  private static final String PASSWORD = "Stage12B@123";
  private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private BillingProperties billingProperties;

  private String adminToken;

  @BeforeEach
  void setUp() throws Exception {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanup();
    adminToken = loginAccess("admin", "Admin@123456");
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) {
      memory.clear();
    }
    cleanup();
  }

  // ------------------------------------------------------------------ A. plans + subscription
  // state machine

  @Test
  void planCrudVersionAndSubscriptionStateMachine() throws Exception {
    String planId =
        createPlan(
            "S12B-BASIC",
            "基础套餐",
            "MONTH",
            "99.9900",
            "REJECT",
            List.of(quota("api_calls", "API 调用", "100", "0.5000")));
    String body = okBody(perform(get("/billing/plans/{id}", planId), adminToken, null));
    assertThat(JsonPath.<String>read(body, "$.data.planCode")).isEqualTo("S12B-BASIC");
    assertThat(dec(body, "$.data.price")).isEqualByComparingTo("99.9900");
    assertThat(JsonPath.<List<Object>>read(body, "$.data.quotas")).hasSize(1);

    String pageBody =
        okBody(
            perform(
                get("/billing/plans").param("keyword", "S12B").param("size", "10"),
                adminToken,
                null));
    assertThat(numberAt(pageBody, "$.data.total")).isGreaterThanOrEqualTo(1);

    // Update bumps plan_version and keeps the old subscription snapshot.
    String subId = createSubscription(planId, LocalDateTime.now(), false);
    String subBefore = okBody(perform(get("/billing/subscriptions/{id}", subId), adminToken, null));
    assertThat(JsonPath.<Integer>read(subBefore, "$.data.planVersion")).isEqualTo(1);
    assertThat(JsonPath.<String>read(subBefore, "$.data.status")).isEqualTo("ACTIVE");

    Map<String, Object> update =
        planPayload(
            "S12B-BASIC",
            "基础套餐 v2",
            "MONTH",
            "109.9900",
            "OVERAGE",
            List.of(quota("api_calls", "API 调用", "200", "0.6000")));
    String updated = okBody(perform(put("/billing/plans/{id}", planId), adminToken, update));
    assertThat(JsonPath.<Integer>read(updated, "$.data.planVersion")).isEqualTo(2);
    assertThat(dec(updated, "$.data.price")).isEqualByComparingTo("109.9900");

    String subAfter = okBody(perform(get("/billing/subscriptions/{id}", subId), adminToken, null));
    assertThat(JsonPath.<Integer>read(subAfter, "$.data.planVersion")).isEqualTo(1);
    assertThat(dec(subAfter, "$.data.price")).isEqualByComparingTo("99.9900");
    assertThat(dec(subAfter, "$.data.quotas[0].includedQuota")).isEqualByComparingTo("100");

    // Second PENDING/ACTIVE subscription is blocked by the tenant-unique active_flag index.
    assertStandardError(
        perform(
            post("/billing/subscriptions"),
            adminToken,
            subPayload(planId, LocalDateTime.now().plusDays(1), false)),
        400);

    // Renewal extends end_at by one month.
    String renewed =
        okBody(perform(post("/billing/subscriptions/{id}/renew", subId), adminToken, null));
    LocalDateTime endBefore = dt(subBefore, "$.data.endAt");
    LocalDateTime endAfter = dt(renewed, "$.data.endAt");
    assertThat(endAfter).isAfter(endBefore);

    // Illegal transitions: activate an ACTIVE subscription / cancel after cancel.
    assertStandardError(
        perform(post("/billing/subscriptions/{id}/activate", subId), adminToken, null), 400);

    // Change plan applies the new plan version snapshot and resets quota counters.
    String planV2 =
        createPlan(
            "S12B-PRO",
            "专业套餐",
            "YEAR",
            "1099.0000",
            "OVERAGE",
            List.of(
                quota("api_calls", "API 调用", "1000", "0.2500"),
                quota("storage_gb", "存储 GB", "50", "1.5000")));
    String changed =
        okBody(
            perform(
                put("/billing/subscriptions/{id}/plan", subId),
                adminToken,
                Map.of("planId", planV2)));
    assertThat(JsonPath.<Integer>read(changed, "$.data.planVersion")).isEqualTo(1);
    assertThat(JsonPath.<String>read(changed, "$.data.planName")).isEqualTo("专业套餐");
    assertThat(JsonPath.<List<Object>>read(changed, "$.data.quotas")).hasSize(2);
    assertThat(dec(changed, "$.data.quotas[0].usedQuota")).isEqualByComparingTo("0");
    // YEAR cycle => endAt is startAt + 12 months.
    LocalDateTime start = dt(changed, "$.data.startAt");
    LocalDateTime end = dt(changed, "$.data.endAt");
    assertThat(end).isEqualTo(start.plusMonths(12));

    String cancelled =
        okBody(
            perform(
                post("/billing/subscriptions/{id}/cancel", subId),
                adminToken,
                Map.of("reason", "S12B cancel")));
    assertThat(JsonPath.<String>read(cancelled, "$.data.status")).isEqualTo("CANCELLED");
    assertStandardError(
        perform(post("/billing/subscriptions/{id}/renew", subId), adminToken, null), 400);
    assertStandardError(
        perform(post("/billing/subscriptions/{id}/cancel", subId), adminToken, null), 400);
    assertStandardError(
        perform(
            put("/billing/subscriptions/{id}/plan", subId), adminToken, Map.of("planId", planV2)),
        400);

    // Deleting a plan with an ACTIVE subscription is rejected; after cancel it is allowed.
    String sub2 = createSubscription(planV2, LocalDateTime.now(), false);
    assertStandardError(perform(delete("/billing/plans/{id}", planV2), adminToken, null), 400);
    okBody(perform(post("/billing/subscriptions/{id}/cancel", sub2), adminToken, null));
    okBody(perform(delete("/billing/plans/{id}", planV2), adminToken, null));
    assertStandardError(perform(get("/billing/plans/{id}", planV2), adminToken, null), 404);

    waitUntil(
        () ->
            auditCount("billing", "plan-create") >= 1
                && auditCount("billing", "subscription-renew") >= 1
                && auditCount("billing", "plan-delete") >= 1,
        "billing audit rows");
  }

  // ------------------------------------------------------------------ B. quota policies +
  // idempotent usage

  @Test
  void quotaPoliciesAndIdempotentUsage() throws Exception {
    String planId =
        createPlan(
            "S12B-REJECT",
            "拒绝超额",
            "MONTH",
            "20.0000",
            "REJECT",
            List.of(quota("api_calls", "API 调用", "10", "1.0000")));
    String subId = createSubscription(planId, LocalDateTime.now(), false);

    String first =
        okBody(
            perform(
                post("/billing/usage/report"),
                adminToken,
                usagePayload(subId, "api_calls", "6", null, "dedupe-1")));
    assertThat(JsonPath.<Boolean>read(first, "$.data.duplicate")).isFalse();
    assertThat(dec(first, "$.data.usage.quantity")).isEqualByComparingTo("6");

    // Duplicate dedupe key is a no-op (same payload) ...
    String dup =
        okBody(
            perform(
                post("/billing/usage/report"),
                adminToken,
                usagePayload(subId, "api_calls", "6", null, "dedupe-1")));
    assertThat(JsonPath.<Boolean>read(dup, "$.data.duplicate")).isTrue();
    assertThat(count("SELECT COUNT(*) FROM billing_usage WHERE subscription_id = " + subId))
        .isEqualTo(1);
    // ... and a different payload with the same key is rejected.
    assertStandardError(
        perform(
            post("/billing/usage/report"),
            adminToken,
            usagePayload(subId, "api_calls", "7", null, "dedupe-1")),
        400);
    assertThat(count("SELECT COUNT(*) FROM billing_usage WHERE subscription_id = " + subId))
        .isEqualTo(1);

    // Used = 6 + 5 = 11 > included 10 => OVERAGE policy REJECT rejects the next report.
    MvcResult rejected =
        perform(
            post("/billing/usage/report"),
            adminToken,
            usagePayload(subId, "api_calls", "5", null, "dedupe-2"));
    assertStandardError(rejected, 400);
    assertThat(messageOf(rejected)).contains("REJECT");
    assertThat(count("SELECT COUNT(*) FROM billing_usage WHERE subscription_id = " + subId))
        .isEqualTo(1);
    String subBody = okBody(perform(get("/billing/subscriptions/{id}", subId), adminToken, null));
    assertThat(dec(subBody, "$.data.quotas[0].usedQuota")).isEqualByComparingTo("6");

    // Unknown metric is rejected.
    assertStandardError(
        perform(
            post("/billing/usage/report"),
            adminToken,
            usagePayload(subId, "no_such_metric", "1", null, null)),
        400);
    // Occurrence outside the subscription validity window is rejected.
    assertStandardError(
        perform(
            post("/billing/usage/report"),
            adminToken,
            usagePayloadAt(subId, "api_calls", "1", LocalDateTime.now().minusDays(10), null)),
        400);

    okBody(perform(post("/billing/subscriptions/{id}/cancel", subId), adminToken, null));

    // OVERAGE policy accepts over-quota usage and tracks overage_quantity.
    String overPlan =
        createPlan(
            "S12B-OVER",
            "超额计费",
            "MONTH",
            "30.0000",
            "OVERAGE",
            List.of(quota("api_calls", "API 调用", "10", "0.7500")));
    String overSub = createSubscription(overPlan, LocalDateTime.now(), false);
    String over1 =
        okBody(
            perform(
                post("/billing/usage/report"),
                adminToken,
                usagePayload(overSub, "api_calls", "12", null, "over-1")));
    assertThat(JsonPath.<Boolean>read(over1, "$.data.duplicate")).isFalse();
    String over2 =
        okBody(
            perform(
                post("/billing/usage/report"),
                adminToken,
                usagePayload(overSub, "api_calls", "3", null, "over-2")));
    assertThat(JsonPath.<Boolean>read(over2, "$.data.duplicate")).isFalse();
    String overSubBody =
        okBody(perform(get("/billing/subscriptions/{id}", overSub), adminToken, null));
    assertThat(dec(overSubBody, "$.data.quotas[0].usedQuota")).isEqualByComparingTo("15");
    assertThat(dec(overSubBody, "$.data.quotas[0].overageQuantity")).isEqualByComparingTo("5");
    String usagePage =
        okBody(
            perform(
                get("/billing/usage")
                    .param("subscriptionId", overSub)
                    .param("metricCode", "api_calls"),
                adminToken,
                null));
    assertThat(numberAt(usagePage, "$.data.total")).isEqualTo(2);

    // USAGE_REPORTED ledger event exists and business_action audit rows are written.
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_event WHERE event_type = 'USAGE_REPORTED' "
                    + "AND biz_key = 'USAGE_REPORTED:over-1'"))
        .isEqualTo(1);
    waitUntil(() -> auditCount("billing", "usage-report") >= 1, "usage audit rows");
  }

  // ------------------------------------------------------------------ C. bill cycle + decimal +
  // invoice + signed download

  @Test
  void billCycleDecimalInvoiceAndSignedDownload() throws Exception {
    String planId =
        createPlan(
            "S12B-METERED",
            "计量套餐",
            "MONTH",
            "99.9900",
            "OVERAGE",
            List.of(
                quota("api_calls", "API 调用", "10", "0.3333"),
                quota("storage_gb", "存储 GB", "5", "1.2345")));
    // Start slightly over one month ago so the previous cycle is complete.
    LocalDateTime start =
        LocalDateTime.now()
            .minusMonths(1)
            .minusSeconds(10)
            .truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    String subId = createSubscription(planId, start, false);

    String u1 =
        okBody(
            perform(
                post("/billing/usage/report"),
                adminToken,
                usagePayloadAt(subId, "api_calls", "25", start.plusDays(2), "bill-u1")));
    assertThat(JsonPath.<Boolean>read(u1, "$.data.duplicate")).isFalse();
    okBody(
        perform(
            post("/billing/usage/report"),
            adminToken,
            usagePayloadAt(subId, "api_calls", "5", start.plusDays(3), "bill-u2")));
    okBody(
        perform(
            post("/billing/usage/report"),
            adminToken,
            usagePayloadAt(subId, "storage_gb", "8", start.plusDays(4), "bill-u3")));

    // Bill cycle job: ensure jobs and trigger the real billing.bill.cycle handler.
    String jobsBody = okBody(perform(post("/billing/jobs/ensure"), adminToken, null));
    String billJobId = null;
    for (Map<String, Object> job : JsonPath.<List<Map<String, Object>>>read(jobsBody, "$.data")) {
      if ("billing.bill.cycle".equals(job.get("invokeTarget"))) {
        billJobId = String.valueOf(job.get("jobId"));
      }
    }
    assertThat(billJobId).isNotNull();
    MvcResult jobResult = perform(post("/ops/jobs/{id}/execute", billJobId), adminToken, null);
    String jobBody = okBody(jobResult);
    assertThat(JsonPath.<Integer>read(jobBody, "$.data.success")).isEqualTo(1);

    // The bill for the completed period exists exactly once; re-running is idempotent.
    String bills =
        okBody(perform(get("/billing/bills").param("subscriptionId", subId), adminToken, null));
    assertThat(numberAt(bills, "$.data.total")).isEqualTo(1);
    String billId = JsonPath.read(bills, "$.data.list[0].id").toString();
    okBody(perform(post("/ops/jobs/{id}/execute", billJobId), adminToken, null));
    assertThat(count("SELECT COUNT(*) FROM billing_bill WHERE subscription_id = " + subId))
        .isEqualTo(1);

    // Decimal-exact amounts: 99.9900 + (30-10)*0.3333 + (8-5)*1.2345 = 99.9900 + 6.6660 + 3.7035
    String bill = okBody(perform(get("/billing/bills/{id}", billId), adminToken, null));
    assertThat(dec(bill, "$.data.subtotal")).isEqualByComparingTo("110.3595");
    assertThat(dec(bill, "$.data.totalAmount")).isEqualByComparingTo("110.3595");
    assertThat(dec(bill, "$.data.paidAmount")).isEqualByComparingTo("0");
    assertThat(JsonPath.<String>read(bill, "$.data.status")).isEqualTo("ISSUED");
    List<Map<String, Object>> items = JsonPath.read(bill, "$.data.items");
    assertThat(items).hasSize(3);
    assertThat(new BigDecimal(String.valueOf(items.get(0).get("amount"))))
        .isEqualByComparingTo("99.9900");
    assertThat(new BigDecimal(String.valueOf(items.get(1).get("amount"))))
        .isEqualByComparingTo("6.6660");
    assertThat(new BigDecimal(String.valueOf(items.get(1).get("quantity"))))
        .isEqualByComparingTo("20");
    assertThat(new BigDecimal(String.valueOf(items.get(2).get("amount"))))
        .isEqualByComparingTo("3.7035");
    assertThat(new BigDecimal(String.valueOf(items.get(2).get("quantity"))))
        .isEqualByComparingTo("3");
    // DB type precision: DECIMAL(18,4) values come back with scale 4.
    Map<String, Object> row =
        jdbcTemplate.queryForMap(
            "SELECT total_amount, paid_amount FROM billing_bill WHERE id = ?",
            Long.parseLong(billId));
    assertThat(row.get("total_amount").toString()).isEqualTo("110.3595");
    assertThat(row.get("paid_amount").toString()).isEqualTo("0.0000");

    // Manual generation for the same period returns the same bill (period uniqueness).
    String regen =
        okBody(
            perform(
                post("/billing/bills/generate"),
                adminToken,
                Map.of("subscriptionId", subId, "periodStart", ISO.format(start))));
    assertThat(JsonPath.<String>read(regen, "$.data.billNo"))
        .isEqualTo(JsonPath.read(bill, "$.data.billNo"));
    // Wrong period alignment is rejected.
    assertStandardError(
        perform(
            post("/billing/bills/generate"),
            adminToken,
            Map.of("subscriptionId", subId, "periodStart", ISO.format(start.plusDays(1)))),
        400);

    // ---- invoice flow
    String invoiceBody =
        okBody(perform(post("/billing/invoices/apply"), adminToken, invoicePayload(billId)));
    String invoiceId = JsonPath.read(invoiceBody, "$.data.id").toString();
    assertThat(JsonPath.<String>read(invoiceBody, "$.data.status")).isEqualTo("APPLIED");
    assertThat(dec(invoiceBody, "$.data.amount")).isEqualByComparingTo("110.3595");
    assertStandardError(
        perform(post("/billing/invoices/apply"), adminToken, invoicePayload(billId)), 400);
    assertStandardError(
        perform(get("/billing/invoices/{id}/download-url", invoiceId), adminToken, null), 400);

    String issued =
        okBody(perform(post("/billing/invoices/{id}/issue", invoiceId), adminToken, null));
    assertThat(JsonPath.<String>read(issued, "$.data.status")).isEqualTo("ISSUED");
    assertThat(numberAt(issued, "$.data.fileSize")).isGreaterThan(100L);
    assertStandardError(
        perform(
            post("/billing/invoices/{id}/reject", invoiceId),
            adminToken,
            Map.of("remark", "too late")),
        400);
    assertStandardError(
        perform(post("/billing/invoices/{id}/issue", invoiceId), adminToken, null), 400);

    String signed =
        okBody(perform(get("/billing/invoices/{id}/download-url", invoiceId), adminToken, null));
    String url = JsonPath.read(signed, "$.data.url");
    assertThat(url).startsWith("/api/billing/public/invoice-download?");
    assertThat(JsonPath.<Integer>read(signed, "$.data.expiresInSeconds")).isEqualTo(300);
    String relative = url.substring("/api".length());
    MvcResult download = mockMvc.perform(get(relative)).andReturn();
    assertThat(download.getResponse().getStatus()).isEqualTo(200);
    byte[] pdf = download.getResponse().getContentAsByteArray();
    assertThat(new String(pdf, 0, 8, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-1.4");
    assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).contains("ELECTRONIC INVOICE");
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_invoice WHERE id = "
                    + invoiceId
                    + " AND file_key IS NOT NULL"))
        .isEqualTo(1);

    // Tampered signed URL is rejected; expired signed URL is rejected.
    MvcResult tampered =
        mockMvc.perform(get(relative.replace("signature=", "signature=0"))).andReturn();
    assertThat(tampered.getResponse().getStatus()).isEqualTo(403);
    String expiredUrl = relative.replaceAll("expires=\\d+", "expires=1");
    MvcResult expired = mockMvc.perform(get(expiredUrl)).andReturn();
    assertThat(expired.getResponse().getStatus()).isEqualTo(403);

    // Bill signed download works as well.
    String billUrlBody =
        okBody(perform(get("/billing/bills/{id}/download-url", billId), adminToken, null));
    String billUrl = JsonPath.read(billUrlBody, "$.data.url");
    MvcResult billDownload = mockMvc.perform(get(billUrl.substring("/api".length()))).andReturn();
    assertThat(billDownload.getResponse().getStatus()).isEqualTo(200);
    assertThat(billDownload.getResponse().getContentAsString(StandardCharsets.UTF_8))
        .contains("BILL ")
        .contains("TOTAL=110.3595");

    // APPLIED -> REJECTED and APPLIED -> CANCELLED paths on a second bill.
    String invPlan = createPlan("S12B-INV", "发票套餐", "MONTH", "1.0000", "REJECT", List.of());
    okBody(perform(post("/billing/subscriptions/{id}/cancel", subId), adminToken, null));
    String sub2 = createSubscription(invPlan, start, false);
    String bill2Body =
        okBody(
            perform(
                post("/billing/bills/generate"),
                adminToken,
                Map.of("subscriptionId", sub2, "periodStart", ISO.format(start))));
    String bill2Id = JsonPath.read(bill2Body, "$.data.id").toString();
    assertThat(dec(bill2Body, "$.data.totalAmount")).isEqualByComparingTo("1.0000");

    String invoice2 =
        okBody(perform(post("/billing/invoices/apply"), adminToken, invoicePayload(bill2Id)));
    String invoice2Id = JsonPath.read(invoice2, "$.data.id").toString();
    String rejected =
        okBody(
            perform(
                post("/billing/invoices/{id}/reject", invoice2Id),
                adminToken,
                Map.of("remark", "抬头有误")));
    assertThat(JsonPath.<String>read(rejected, "$.data.status")).isEqualTo("REJECTED");
    assertStandardError(
        perform(post("/billing/invoices/{id}/reject", invoice2Id), adminToken, null), 400);
    assertStandardError(
        perform(post("/billing/invoices/{id}/issue", invoice2Id), adminToken, null), 400);

    String invoice3 =
        okBody(perform(post("/billing/invoices/apply"), adminToken, invoicePayload(bill2Id)));
    String invoice3Id = JsonPath.read(invoice3, "$.data.id").toString();
    String cancelled =
        okBody(
            perform(
                post("/billing/invoices/{id}/cancel", invoice3Id),
                adminToken,
                Map.of("remark", "用户撤销")));
    assertThat(JsonPath.<String>read(cancelled, "$.data.status")).isEqualTo("CANCELLED");
    assertStandardError(
        perform(post("/billing/invoices/{id}/issue", invoice3Id), adminToken, null), 400);
  }

  // ------------------------------------------------------------------ D. payment callback
  // idempotency + signature + replay + refund

  @Test
  void paymentCallbackIdempotencySignatureReplayAndRefund() throws Exception {
    String planId = createPlan("S12B-PAY", "支付套餐", "MONTH", "10.0000", "REJECT", List.of());
    LocalDateTime start =
        LocalDateTime.now()
            .minusMonths(1)
            .minusSeconds(10)
            .truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    String subId = createSubscription(planId, start, false);
    String bill =
        okBody(
            perform(
                post("/billing/bills/generate"),
                adminToken,
                Map.of("subscriptionId", subId, "periodStart", ISO.format(start))));
    String billId = JsonPath.read(bill, "$.data.id").toString();
    assertThat(dec(bill, "$.data.totalAmount")).isEqualByComparingTo("10.0000");

    // Idempotent payment creation.
    String created =
        okBody(
            perform(
                post("/billing/payments"),
                adminToken,
                Map.of("billId", billId, "idempotencyKey", "pay-key-1")));
    String paymentId = JsonPath.read(created, "$.data.id").toString();
    String paymentNo = JsonPath.read(created, "$.data.paymentNo");
    assertThat(JsonPath.<String>read(created, "$.data.status")).isEqualTo("PENDING");
    assertThat(dec(created, "$.data.amount")).isEqualByComparingTo("10.0000");
    String createdAgain =
        okBody(
            perform(
                post("/billing/payments"),
                adminToken,
                Map.of("billId", billId, "idempotencyKey", "pay-key-1")));
    assertThat(JsonPath.<String>read(createdAgain, "$.data.paymentNo")).isEqualTo(paymentNo);
    assertThat(count("SELECT COUNT(*) FROM billing_payment WHERE bill_id = " + billId))
        .isEqualTo(1);
    assertStandardError(
        perform(
            post("/billing/payments"),
            adminToken,
            Map.of("billId", billId, "idempotencyKey", "pay-key-1", "amount", "9.0000")),
        400);

    long now = java.time.Instant.now().getEpochSecond();
    String nonce = "N-" + UUID.randomUUID();
    String raw = callbackBody(paymentNo, "CB-1", "TXN-" + UUID.randomUUID(), "10.0000", "SUCCESS");
    String signature =
        BillingCrypto.sign(billingProperties.getCallbackSecret(), String.valueOf(now), nonce, raw);
    MvcResult first = paymentCallback(raw, signature, String.valueOf(now), nonce);
    String firstBody = okBody(first);
    assertThat(JsonPath.<Boolean>read(firstBody, "$.data.accepted")).isTrue();
    assertThat(JsonPath.<Boolean>read(firstBody, "$.data.duplicate")).isFalse();

    Map<String, Object> paymentRow =
        jdbcTemplate.queryForMap(
            "SELECT status, provider_txn_id, paid_at FROM billing_payment WHERE id = ?",
            Long.parseLong(paymentId));
    assertThat(paymentRow.get("status")).isEqualTo("SUCCESS");
    assertThat(paymentRow.get("provider_txn_id")).isNotNull();
    Map<String, Object> billRow =
        jdbcTemplate.queryForMap(
            "SELECT status, paid_amount FROM billing_bill WHERE id = ?", Long.parseLong(billId));
    assertThat(billRow.get("status")).isEqualTo("PAID");
    assertThat(billRow.get("paid_amount").toString()).isEqualTo("10.0000");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT last_paid_at FROM billing_subscription WHERE id = ?",
                Object.class,
                Long.parseLong(subId)))
        .isNotNull();
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE payment_no = '"
                    + paymentNo
                    + "'"))
        .isEqualTo(1);
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_event WHERE biz_key = 'PAYMENT_SUCCEEDED:"
                    + paymentNo
                    + "'"))
        .isEqualTo(1);
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_event WHERE biz_key = 'BILL_PAID:"
                    + JsonPath.read(bill, "$.data.billNo")
                    + "'"))
        .isEqualTo(1);

    // Exact duplicate (same headers/payload) -> only duplicate_count increments, no double ledger.
    String dupBody = okBody(paymentCallback(raw, signature, String.valueOf(now), nonce));
    assertThat(JsonPath.<Boolean>read(dupBody, "$.data.duplicate")).isTrue();
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE payment_no = '"
                    + paymentNo
                    + "'"))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT duplicate_count FROM billing_payment_callback_log WHERE payment_no = ?",
                Integer.class,
                paymentNo))
        .isEqualTo(1);
    assertThat(count("SELECT COUNT(*) FROM billing_payment WHERE bill_id = " + billId))
        .isEqualTo(1);
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_event WHERE biz_key = 'PAYMENT_SUCCEEDED:"
                    + paymentNo
                    + "'"))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT paid_amount FROM billing_bill WHERE id = ?",
                String.class,
                Long.parseLong(billId)))
        .isEqualTo("10.0000");

    // Same callbackId with a fresh nonce/timestamp is still idempotent.
    long now2 = now + 1;
    String nonce2 = "N-" + UUID.randomUUID();
    String sig2 =
        BillingCrypto.sign(
            billingProperties.getCallbackSecret(), String.valueOf(now2), nonce2, raw);
    String dup2Body = okBody(paymentCallback(raw, sig2, String.valueOf(now2), nonce2));
    assertThat(JsonPath.<Boolean>read(dup2Body, "$.data.duplicate")).isTrue();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT duplicate_count FROM billing_payment_callback_log WHERE payment_no = ?",
                Integer.class,
                paymentNo))
        .isEqualTo(2);
    // A new callbackId for an already PAID bill is processed once, idempotently (no second credit).
    String rawNew = callbackBody(paymentNo, "CB-ALREADY-PAID", "TXN-X", "10.0000", "SUCCESS");
    String nonce3 = "N-" + UUID.randomUUID();
    String sig3 =
        BillingCrypto.sign(
            billingProperties.getCallbackSecret(), String.valueOf(now2), nonce3, rawNew);
    String alreadyPaid = okBody(paymentCallback(rawNew, sig3, String.valueOf(now2), nonce3));
    assertThat(JsonPath.<Boolean>read(alreadyPaid, "$.data.duplicate")).isTrue();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT paid_amount FROM billing_bill WHERE id = ?",
                String.class,
                Long.parseLong(billId)))
        .isEqualTo("10.0000");

    // Forged signature is rejected 403 and logged as INVALID; funds untouched.
    String forgedRaw = callbackBody(paymentNo, "CB-FORGED", "TXN-F", "10.0000", "SUCCESS");
    MvcResult forged = paymentCallback(forgedRaw, "deadbeef", String.valueOf(now), "N-forged");
    assertStandardError(forged, 403);
    assertThat(messageOf(forged)).contains("签名");
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE callback_id = 'CB-FORGED' "
                    + "AND verify_result = 'INVALID' AND process_status = 'REJECTED'"))
        .isEqualTo(1);

    // Expired timestamp (validly signed with the real secret) is rejected 403.
    long old = now - 3600;
    String expiredRaw = callbackBody(paymentNo, "CB-EXPIRED", "TXN-E", "10.0000", "SUCCESS");
    String expiredSig =
        BillingCrypto.sign(
            billingProperties.getCallbackSecret(), String.valueOf(old), "N-expired", expiredRaw);
    MvcResult expired = paymentCallback(expiredRaw, expiredSig, String.valueOf(old), "N-expired");
    assertStandardError(expired, 403);
    assertThat(messageOf(expired)).contains("过期");
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE callback_id = 'CB-EXPIRED' "
                    + "AND verify_result = 'EXPIRED'"))
        .isEqualTo(1);

    // Replaying an already-used nonce with a different callbackId is rejected as replay.
    String replayRaw = callbackBody(paymentNo, "CB-REPLAY", "TXN-R", "10.0000", "SUCCESS");
    String replaySig =
        BillingCrypto.sign(
            billingProperties.getCallbackSecret(), String.valueOf(now), nonce, replayRaw);
    MvcResult replay = paymentCallback(replayRaw, replaySig, String.valueOf(now), nonce);
    assertStandardError(replay, 403);
    assertThat(messageOf(replay)).contains("重放");
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE callback_id = 'CB-REPLAY' "
                    + "AND verify_result = 'REPLAY'"))
        .isEqualTo(1);

    // Amount mismatch is rejected, logged FAILED, no ledger entry.
    String mismatchRaw = callbackBody(paymentNo, "CB-MISMATCH", "TXN-M", "9.9999", "SUCCESS");
    String nonceM = "N-" + UUID.randomUUID();
    String mismatchSig =
        BillingCrypto.sign(
            billingProperties.getCallbackSecret(), String.valueOf(now2), nonceM, mismatchRaw);
    MvcResult mismatch = paymentCallback(mismatchRaw, mismatchSig, String.valueOf(now2), nonceM);
    assertStandardError(mismatch, 400);
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_payment_callback_log WHERE callback_id = 'CB-MISMATCH' "
                    + "AND process_status = 'FAILED'"))
        .isEqualTo(1);
    assertThat(
            count(
                "SELECT COUNT(*) FROM billing_event WHERE biz_key = 'PAYMENT_SUCCEEDED:"
                    + paymentNo
                    + "'"))
        .isEqualTo(1);

    // Payment on PAID bill is rejected; refund restores bill state and writes a ledger event.
    assertStandardError(
        perform(
            post("/billing/payments"),
            adminToken,
            Map.of("billId", billId, "idempotencyKey", "pay-key-2")),
        400);
    String refunded =
        okBody(
            perform(
                post("/billing/payments/{id}/refund", paymentId),
                adminToken,
                Map.of("remark", "S12B refund")));
    assertThat(JsonPath.<String>read(refunded, "$.data.status")).isEqualTo("REFUNDED");
    Map<String, Object> afterRefund =
        jdbcTemplate.queryForMap(
            "SELECT status, paid_amount FROM billing_bill WHERE id = ?", Long.parseLong(billId));
    assertThat(afterRefund.get("status")).isEqualTo("ISSUED");
    assertThat(afterRefund.get("paid_amount").toString()).isEqualTo("0.0000");
    assertThat(count("SELECT COUNT(*) FROM billing_event WHERE event_type = 'PAYMENT_REFUNDED'"))
        .isEqualTo(1);
    assertStandardError(
        perform(post("/billing/payments/{id}/refund", paymentId), adminToken, null), 400);

    String events =
        okBody(
            perform(
                get("/billing/events").param("eventType", "PAYMENT_SUCCEEDED"), adminToken, null));
    assertThat(numberAt(events, "$.data.total")).isGreaterThanOrEqualTo(1);
    assertThat(dec(events, "$.data.list[0].amount")).isEqualByComparingTo("10.0000");

    waitUntil(() -> auditCount("billing", "payment-refund") >= 1, "refund audit row");
  }

  // ------------------------------------------------------------------ E. cross-tenant + permission
  // boundaries

  @Test
  void crossTenantAndPermissionBoundaries() throws Exception {
    String planId =
        createPlan(
            "S12B-TEN",
            "租户隔离套餐",
            "MONTH",
            "50.0000",
            "REJECT",
            List.of(quota("api_calls", "API 调用", "10", "0.5000")));
    jdbcTemplate.update(
        "INSERT INTO billing_plan (id, tenant_id, plan_code, plan_name, billing_cycle, price, currency, "
            + "overage_policy, status, plan_version, created_by, updated_by) VALUES "
            + "(99001, 2, 'OTHER-PLAN', '其他租户套餐', 'MONTH', 1.0000, 'CNY', 'REJECT', 'ENABLED', 1, 1, 1)");
    jdbcTemplate.update(
        "INSERT INTO billing_bill (id, tenant_id, bill_no, subscription_id, plan_id, plan_name, period_start, "
            + "period_end, currency, subtotal, total_amount, paid_amount, status, generated_at, due_at, "
            + "created_by, updated_by) VALUES (99002, 2, 'BILL-OTHER', 99003, 99001, '其他租户套餐', "
            + "CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3), 'CNY', 1.0000, 1.0000, 0.0000, 'ISSUED', "
            + "CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3), 1, 1)");
    jdbcTemplate.update(
        "INSERT INTO billing_payment (id, tenant_id, payment_no, bill_id, subscription_id, amount, currency, "
            + "channel, status, idempotency_key, created_by, updated_by) VALUES "
            + "(99003, 2, 'PAY-OTHER', 99002, 99003, 1.0000, 'CNY', 'MOCK', 'SUCCESS', 'other-key', 1, 1)");

    // Tenant 1 admin cannot read/update/delete tenant 2 billing rows: all 404.
    assertStandardError(perform(get("/billing/plans/{id}", "99001"), adminToken, null), 404);
    assertStandardError(
        perform(
            put("/billing/plans/{id}", "99001"),
            adminToken,
            planPayload("OTHER-PLAN", "x", "MONTH", "1.0000", "REJECT", List.of())),
        404);
    assertStandardError(perform(delete("/billing/plans/{id}", "99001"), adminToken, null), 404);
    assertStandardError(perform(get("/billing/bills/{id}", "99002"), adminToken, null), 404);
    assertStandardError(
        perform(get("/billing/bills/{id}/download-url", "99002"), adminToken, null), 404);
    assertStandardError(
        perform(post("/billing/payments/{id}/refund", "99003"), adminToken, null), 404);

    String list =
        okBody(perform(get("/billing/plans").param("keyword", "OTHER-PLAN"), adminToken, null));
    assertThat(numberAt(list, "$.data.total")).isEqualTo(0);
    String bills =
        okBody(perform(get("/billing/bills").param("keyword", "BILL-OTHER"), adminToken, null));
    assertThat(numberAt(bills, "$.data.total")).isEqualTo(0);

    // Another tenant's bill id is rejected for bill generation too (subscription lookup is
    // tenant-scoped).
    assertStandardError(
        perform(post("/billing/bills/generate"), adminToken, Map.of("subscriptionId", 99003)), 404);

    // Permission boundary: a reader role only holding billing:plan:list.
    String roleId = createRole("S12B_READER", "计费只读", "4", List.of(permId("billing:plan:list")));
    createUser("s12b_reader", "1", List.of(roleId), "s12b_reader@example.com");
    String readerToken = loginAccess("s12b_reader", PASSWORD);
    okBody(perform(get("/billing/plans"), readerToken, null));
    assertStandardError(
        perform(
            post("/billing/plans"),
            readerToken,
            planPayload("S12B-NO", "无权限", "MONTH", "1.0000", "REJECT", List.of())),
        403);
    assertStandardError(perform(get("/billing/bills"), readerToken, null), 403);
    assertStandardError(perform(get("/billing/events"), readerToken, null), 403);
    assertStandardError(perform(get("/billing/subscriptions"), readerToken, null), 403);
    // Billing data still exists for the owning tenant.
    okBody(perform(get("/billing/plans/{id}", planId), adminToken, null));
  }

  // ------------------------------------------------------------------ helpers: API calls

  private String createPlan(
      String code,
      String name,
      String cycle,
      String price,
      String policy,
      List<Map<String, Object>> quotas)
      throws Exception {
    String body =
        okBody(
            perform(
                post("/billing/plans"),
                adminToken,
                planPayload(code, name, cycle, price, policy, quotas)));
    return JsonPath.read(body, "$.data.id").toString();
  }

  private Map<String, Object> planPayload(
      String code,
      String name,
      String cycle,
      String price,
      String policy,
      List<Map<String, Object>> quotas) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("planCode", code);
    map.put("planName", name);
    map.put("description", "Stage 12-2 test plan " + code);
    map.put("billingCycle", cycle);
    map.put("price", price);
    map.put("currency", "CNY");
    map.put("overagePolicy", policy);
    map.put("status", "ENABLED");
    map.put("quotas", quotas);
    return map;
  }

  private Map<String, Object> quota(String code, String name, String included, String unit) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("metricCode", code);
    map.put("metricName", name);
    map.put("includedQuota", included);
    map.put("overageUnitPrice", unit);
    return map;
  }

  private Map<String, Object> subPayload(Object planId, LocalDateTime startAt, boolean autoRenew) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("planId", planId);
    map.put("startAt", ISO.format(startAt));
    map.put("autoRenew", autoRenew);
    map.put("remark", "S12B subscription");
    return map;
  }

  private String createSubscription(Object planId, LocalDateTime startAt, boolean autoRenew)
      throws Exception {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("planId", planId);
    map.put("startAt", ISO.format(startAt));
    map.put("autoRenew", autoRenew);
    String body = okBody(perform(post("/billing/subscriptions"), adminToken, map));
    return JsonPath.read(body, "$.data.id").toString();
  }

  private Map<String, Object> usagePayload(
      Object subscriptionId,
      String metric,
      String quantity,
      LocalDateTime occurredAt,
      String dedupeKey) {
    return usagePayloadAt(subscriptionId, metric, quantity, occurredAt, dedupeKey);
  }

  private Map<String, Object> usagePayloadAt(
      Object subscriptionId,
      String metric,
      String quantity,
      LocalDateTime occurredAt,
      String dedupeKey) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("subscriptionId", subscriptionId);
    map.put("metricCode", metric);
    map.put("quantity", quantity);
    map.put("source", "API");
    map.put("occurredAt", ISO.format(occurredAt == null ? LocalDateTime.now() : occurredAt));
    if (dedupeKey != null) {
      map.put("dedupeKey", dedupeKey);
    }
    return map;
  }

  private Map<String, Object> invoicePayload(String billId) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("billId", billId);
    map.put("title", "S12B 测试企业");
    map.put("taxNo", "91310000TEST12B");
    map.put("email", "billing@example.com");
    return map;
  }

  private String callbackBody(
      String paymentNo, String callbackId, String providerTxnId, String amount, String status) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("paymentNo", paymentNo);
    map.put("callbackId", callbackId);
    map.put("providerTxnId", providerTxnId);
    map.put("amount", new BigDecimal(amount));
    map.put("currency", "CNY");
    map.put("status", status);
    return jsonMapper.writeValueAsString(map);
  }

  private MvcResult paymentCallback(String raw, String signature, String timestamp, String nonce)
      throws Exception {
    MockHttpServletRequestBuilder builder =
        post("/billing/public/payment-callback")
            .contentType(MediaType.APPLICATION_JSON)
            .content(raw)
            .header("X-Billing-Signature", signature)
            .header("X-Billing-Timestamp", timestamp)
            .header("X-Billing-Nonce", nonce);
    return mockMvc.perform(builder).andReturn();
  }

  // ------------------------------------------------------------------ helpers: assertions + DB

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
  }

  private String messageOf(MvcResult result) throws Exception {
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    return String.valueOf(body.get("message"));
  }

  private BigDecimal dec(String body, String path) {
    Object value = JsonPath.read(body, path);
    return value == null ? null : new BigDecimal(String.valueOf(value));
  }

  private LocalDateTime dt(String body, String path) {
    Object value = JsonPath.read(body, path);
    return LocalDateTime.parse(String.valueOf(value).replace(' ', 'T'));
  }

  private long numberAt(String body, String path) {
    Object value = JsonPath.read(body, path);
    if (value == null) return 0;
    if (value instanceof Number number) return number.longValue();
    return Long.parseLong(String.valueOf(value));
  }

  private long count(String sql) {
    Long value = jdbcTemplate.queryForObject(sql, Long.class);
    return value == null ? 0 : value;
  }

  private long auditCount(String module, String action) {
    return count(
        "SELECT COUNT(*) FROM sys_audit_log WHERE module = '"
            + module
            + "' AND action = '"
            + action
            + "' AND success = 1");
  }

  private void waitUntil(BooleanSupplier condition, String description) throws Exception {
    long deadline = System.currentTimeMillis() + 8000;
    while (System.currentTimeMillis() < deadline) {
      if (condition.getAsBoolean()) {
        return;
      }
      Thread.sleep(100);
    }
    assertThat(condition.getAsBoolean()).as("timed out waiting for " + description).isTrue();
  }

  // ------------------------------------------------------------------ helpers: auth/users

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
    payload.put("dataScope", dataScope);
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

  // ------------------------------------------------------------------ cleanup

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
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's12b_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's12b_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S12B_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S12B_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S12B_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_notification WHERE receiver_id IN (SELECT id FROM sys_user WHERE username LIKE 's12b_%')");
  }
}
