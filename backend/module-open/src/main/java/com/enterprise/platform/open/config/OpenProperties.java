package com.enterprise.platform.open.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Open-platform security/tuning settings. Secrets are injected from environment in production. */
@ConfigurationProperties("platform.open")
public class OpenProperties {

  /** Master key for AES-GCM app/webhook secret encryption (override via OPEN_MASTER_KEY). */
  private String masterKey = "stage12a-local-open-master-key-change-me";

  /** Allowed clock skew for X-Timestamp, seconds. */
  private long timestampToleranceSeconds = 300;

  /** Anti-replay nonce retention, seconds (must exceed the timestamp tolerance). */
  private long nonceTtlSeconds = 600;

  /** OAuth authorization-code lifetime, seconds. */
  private long authCodeTtlSeconds = 300;

  /** OAuth access-token lifetime, seconds. */
  private long accessTokenTtlSeconds = 3600;

  /** Webhook HTTP timeout, seconds. */
  private int webhookTimeoutSeconds = 5;

  private int webhookMaxAttempts = 3;

  /** Base retry delay; attempt N waits N * delay seconds. */
  private long webhookRetryDelaySeconds = 30;

  private long webhookRetryIntervalMs = 30000;

  private int webhookRetryBatchSize = 50;

  public String getMasterKey() {
    return masterKey;
  }

  public void setMasterKey(String masterKey) {
    this.masterKey = masterKey;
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

  public long getAuthCodeTtlSeconds() {
    return authCodeTtlSeconds;
  }

  public void setAuthCodeTtlSeconds(long authCodeTtlSeconds) {
    this.authCodeTtlSeconds = authCodeTtlSeconds;
  }

  public long getAccessTokenTtlSeconds() {
    return accessTokenTtlSeconds;
  }

  public void setAccessTokenTtlSeconds(long accessTokenTtlSeconds) {
    this.accessTokenTtlSeconds = accessTokenTtlSeconds;
  }

  public int getWebhookTimeoutSeconds() {
    return webhookTimeoutSeconds;
  }

  public void setWebhookTimeoutSeconds(int webhookTimeoutSeconds) {
    this.webhookTimeoutSeconds = webhookTimeoutSeconds;
  }

  public int getWebhookMaxAttempts() {
    return webhookMaxAttempts;
  }

  public void setWebhookMaxAttempts(int webhookMaxAttempts) {
    this.webhookMaxAttempts = webhookMaxAttempts;
  }

  public long getWebhookRetryDelaySeconds() {
    return webhookRetryDelaySeconds;
  }

  public void setWebhookRetryDelaySeconds(long webhookRetryDelaySeconds) {
    this.webhookRetryDelaySeconds = webhookRetryDelaySeconds;
  }

  public long getWebhookRetryIntervalMs() {
    return webhookRetryIntervalMs;
  }

  public void setWebhookRetryIntervalMs(long webhookRetryIntervalMs) {
    this.webhookRetryIntervalMs = webhookRetryIntervalMs;
  }

  public int getWebhookRetryBatchSize() {
    return webhookRetryBatchSize;
  }

  public void setWebhookRetryBatchSize(int webhookRetryBatchSize) {
    this.webhookRetryBatchSize = webhookRetryBatchSize;
  }
}
