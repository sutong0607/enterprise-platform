package com.enterprise.platform.common.api;

import java.util.List;

/** Unified pagination payload. */
public record PageResult<T>(List<T> list, long total, long page, long size) {

  public PageResult {
    list = list == null ? List.of() : list;
  }

  public static <T> PageResult<T> of(List<T> list, long total, long page, long size) {
    return new PageResult<>(list, total, page, size);
  }

  public static <T> PageResult<T> empty(long page, long size) {
    return new PageResult<>(List.of(), 0L, page, size);
  }
}
