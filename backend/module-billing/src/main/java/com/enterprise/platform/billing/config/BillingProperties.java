package com.enterprise.platform.billing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Billing configuration: callback signing window, signed URLs and invoice storage. */
@ConfigurationProperties(prefix = "platform.billing")
public class BillingProperties {

  /** Shared secret for the provider-facing payment callback HMAC-SHA256 signature. */
  private String callbackSecret = "billing-local-callback-secret-0123456789abcdef";

  /** Allowed clock skew for callback timestamps, in seconds. */
  private long timestampToleranceSeconds = 300;

  /** Nonce replay window, in seconds. */
  private long nonceTtlSeconds = 600;

  /** TTL of signed invoice download URLs, in seconds. */
  private long invoiceUrlSeconds = 300;

  /** TTL of signed bill download URLs, in seconds. */
  private long billUrlSeconds = 300;

  /** Days between bill issue and due date. */
  private int billDueDays = 7;

  /** File bucket for invoice PDF artifacts. */
  private String invoiceBucket = "";

  /** File bucket for bill artifact downloads. */
  private String billBucket = "";

  public String getCallbackSecret() {
    return callbackSecret;
  }

  public void setCallbackSecret(String callbackSecret) {
    this.callbackSecret = callbackSecret;
  }

  public long getTimestampToleranceSeconds() {
    return timestampToleranceSeconds;
  }

  public void setTimestampToleranceSeconds(long timestampToleranceSeconds) {
    this.timestampToleranceSeconds = timestampToleranceSeconds;
  }

  public long getNonceTtlSeconds() {
    return nonceTtlSeconds;
  }

  public void setNonceTtlSeconds(long nonceTtlSeconds) {
    this.nonceTtlSeconds = nonceTtlSeconds;
  }

  public long getInvoiceUrlSeconds() {
    return invoiceUrlSeconds;
  }

  public void setInvoiceUrlSeconds(long invoiceUrlSeconds) {
    this.invoiceUrlSeconds = invoiceUrlSeconds;
  }

  public long getBillUrlSeconds() {
    return billUrlSeconds;
  }

  public void setBillUrlSeconds(long billUrlSeconds) {
    this.billUrlSeconds = billUrlSeconds;
  }

  public int getBillDueDays() {
    return billDueDays;
  }

  public void setBillDueDays(int billDueDays) {
    this.billDueDays = billDueDays;
  }

  public String getInvoiceBucket() {
    return invoiceBucket;
  }

  public void setInvoiceBucket(String invoiceBucket) {
    this.invoiceBucket = invoiceBucket;
  }

  public String getBillBucket() {
    return billBucket;
  }

  public void setBillBucket(String billBucket) {
    this.billBucket = billBucket;
  }
}
