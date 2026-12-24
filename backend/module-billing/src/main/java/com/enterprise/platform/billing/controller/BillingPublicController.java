package com.enterprise.platform.billing.controller;

import com.enterprise.platform.billing.dto.BillingDtos.CallbackResult;
import com.enterprise.platform.billing.service.BillingBillService;
import com.enterprise.platform.billing.service.BillingCallbackService;
import com.enterprise.platform.billing.service.BillingInvoiceService;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.file.service.FileUrlSigner;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unauthenticated billing endpoints permitted in SecurityConfig:
 *
 * <ul>
 *   <li>POST /billing/public/payment-callback — authenticated by the HMAC callback signature
 *       (timestamp + nonce + raw body), never by a bearer token;
 *   <li>GET /billing/public/invoice-download and /bill-download — authenticated by the short-lived
 *       FileUrlSigner HMAC signature embedded in the URL.
 * </ul>
 */
@RestController
@RequestMapping("/billing/public")
@Tag(
    name = "Billing Public",
    description = "Signed provider callback and signed artifact downloads")
public class BillingPublicController {

  private final BillingCallbackService callbackService;
  private final BillingInvoiceService invoiceService;
  private final BillingBillService billService;
  private final FileUrlSigner signer;

  public BillingPublicController(
      BillingCallbackService callbackService,
      BillingInvoiceService invoiceService,
      BillingBillService billService,
      FileUrlSigner signer) {
    this.callbackService = callbackService;
    this.invoiceService = invoiceService;
    this.billService = billService;
    this.signer = signer;
  }

  @PostMapping("/payment-callback")
  @Operation(summary = "Provider payment callback (HMAC signature + timestamp + nonce, idempotent)")
  public Result<CallbackResult> paymentCallback(
      @RequestBody String rawBody,
      @RequestHeader(value = "X-Billing-Signature", required = false) String signature,
      @RequestHeader(value = "X-Billing-Timestamp", required = false) String timestamp,
      @RequestHeader(value = "X-Billing-Nonce", required = false) String nonce) {
    return Result.success(callbackService.handle(rawBody, signature, timestamp, nonce));
  }

  @GetMapping("/invoice-download")
  @Operation(summary = "Signed invoice PDF download")
  public void invoiceDownload(
      @RequestParam long tenantId,
      @RequestParam long fileId,
      @RequestParam long expires,
      @RequestParam(required = false) String variant,
      @RequestParam(required = false) String signature,
      HttpServletResponse response)
      throws IOException {
    checkSigned(tenantId, fileId, "invoice", expires, signature, variant);
    byte[] pdf = invoiceService.readArtifact(tenantId, fileId);
    write(response, pdf, "application/pdf", "invoice-" + fileId + ".pdf");
  }

  @GetMapping("/bill-download")
  @Operation(summary = "Signed bill text download")
  public void billDownload(
      @RequestParam long tenantId,
      @RequestParam long fileId,
      @RequestParam long expires,
      @RequestParam(required = false) String variant,
      @RequestParam(required = false) String signature,
      HttpServletResponse response)
      throws IOException {
    checkSigned(tenantId, fileId, "bill", expires, signature, variant);
    byte[] text = billService.readBillArtifact(tenantId, fileId);
    write(response, text, "text/plain; charset=utf-8", "bill-" + fileId + ".txt");
  }

  private void checkSigned(
      long tenantId,
      long fileId,
      String expectedVariant,
      long expires,
      String signature,
      String variant) {
    if (expires < Instant.now().getEpochSecond()) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "下载链接已过期，请重新获取");
    }
    if (!expectedVariant.equals(variant)
        || !signer.verify(tenantId, fileId, variant, null, null, expires, signature)) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "下载链接无效");
    }
  }

  private void write(
      HttpServletResponse response, byte[] content, String contentType, String filename)
      throws IOException {
    response.setContentType(contentType);
    response.setContentLengthLong(content.length);
    response.setHeader(
        HttpHeaders.CONTENT_DISPOSITION,
        ContentDisposition.attachment()
            .filename(filename, StandardCharsets.UTF_8)
            .build()
            .toString());
    response.getOutputStream().write(content);
    response.flushBuffer();
  }
}
