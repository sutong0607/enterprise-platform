package com.enterprise.platform.search.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Unified search settings; Elasticsearch is optional and off by default (MySQL FULLTEXT). */
@ConfigurationProperties("platform.search")
public class SearchProperties {

  /** Maximum number of hits per search request (1-50). */
  private int defaultLimit = 20;

  private int maxLimit = 50;

  /** Truncate very large knowledge documents before indexing. */
  private int maxContentLength = 60000;

  private boolean esEnabled = false;

  private String esUrl = "";

  private String esIndex = "enterprise_search";

  /** Optional Elasticsearch API key; when blank no Authorization header is sent. */
  private String esApiKey = "";

  public int getDefaultLimit() {
    return defaultLimit;
  }

  public void setDefaultLimit(int defaultLimit) {
    this.defaultLimit = defaultLimit;
  }

  public int getMaxLimit() {
    return maxLimit;
  }

  public void setMaxLimit(int maxLimit) {
    this.maxLimit = maxLimit;
  }

  public int getMaxContentLength() {
    return maxContentLength;
  }

  public void setMaxContentLength(int maxContentLength) {
    this.maxContentLength = maxContentLength;
  }

  public boolean isEsEnabled() {
    return esEnabled;
  }

  public void setEsEnabled(boolean esEnabled) {
    this.esEnabled = esEnabled;
  }

  public String getEsUrl() {
    return esUrl;
  }

  public void setEsUrl(String esUrl) {
    this.esUrl = esUrl;
  }

  public String getEsIndex() {
    return esIndex;
  }

  public void setEsIndex(String esIndex) {
    this.esIndex = esIndex;
  }

  public String getEsApiKey() {
    return esApiKey;
  }

  public void setEsApiKey(String esApiKey) {
    this.esApiKey = esApiKey;
  }
}
