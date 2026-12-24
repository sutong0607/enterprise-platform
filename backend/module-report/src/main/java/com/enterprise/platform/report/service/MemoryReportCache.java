package com.enterprise.platform.report.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Process-local TTL cache used by the H2 test profile (no Redis dependency in unit tests). */
@Component
@ConditionalOnProperty(name = "platform.report.cache-provider", havingValue = "memory")
public class MemoryReportCache implements ReportCache {

  private static final int MAX_ENTRIES = 1000;

  private final Map<String, Entry> entries = new ConcurrentHashMap<>();

  private record Entry(String value, long expiresAtMillis) {}

  @Override
  public String get(String key) {
    Entry entry = entries.get(key);
    if (entry == null) {
      return null;
    }
    if (entry.expiresAtMillis() <= System.currentTimeMillis()) {
      entries.remove(key, entry);
      return null;
    }
    return entry.value();
  }

  @Override
  public void put(String key, String value, int ttlSeconds) {
    if (entries.size() > MAX_ENTRIES) {
      entries.clear();
    }
    entries.put(
        key, new Entry(value, System.currentTimeMillis() + Math.max(ttlSeconds, 1) * 1000L));
  }

  @Override
  public String provider() {
    return "memory";
  }
}
