package com.enterprise.platform.search.service;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lenient parser for role-id JSON arrays stored on spaces/documents (e.g. {@code [1, 3]}). */
final class RoleSet {

  private static final Pattern NUMBER = Pattern.compile("\\d+");

  private RoleSet() {}

  static Set<Long> parse(String json) {
    Set<Long> out = new LinkedHashSet<>();
    if (json == null || json.isBlank()) return out;
    Matcher matcher = NUMBER.matcher(json);
    while (matcher.find()) {
      try {
        out.add(Long.parseLong(matcher.group()));
      } catch (NumberFormatException ignored) {
        // ignore malformed numbers
      }
    }
    return out;
  }
}
