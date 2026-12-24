package com.enterprise.platform.report.service;

/** Short-lived report result cache abstraction (Redis in real environments, memory for tests). */
public interface ReportCache {

  String get(String key);

  void put(String key, String value, int ttlSeconds);

  String provider();
}
