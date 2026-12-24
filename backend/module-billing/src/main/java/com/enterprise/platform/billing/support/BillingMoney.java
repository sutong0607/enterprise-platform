package com.enterprise.platform.billing.support;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money arithmetic for billing. All values are DECIMAL(18,4); computations round HALF_UP to 4
 * decimals only at the line boundary, so line amounts are exact and summable without float error.
 */
public final class BillingMoney {

  public static final int SCALE = 4;
  public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

  private BillingMoney() {}

  public static BigDecimal amount(BigDecimal value) {
    if (value == null) {
      return BigDecimal.ZERO.setScale(SCALE);
    }
    return value.setScale(SCALE, ROUNDING);
  }

  public static BigDecimal multiply(BigDecimal quantity, BigDecimal unitPrice) {
    BigDecimal q = quantity == null ? BigDecimal.ZERO : quantity;
    BigDecimal p = unitPrice == null ? BigDecimal.ZERO : unitPrice;
    return q.multiply(p).setScale(SCALE, ROUNDING);
  }

  public static BigDecimal add(BigDecimal left, BigDecimal right) {
    BigDecimal l = left == null ? BigDecimal.ZERO : left;
    BigDecimal r = right == null ? BigDecimal.ZERO : right;
    return l.add(r).setScale(SCALE, ROUNDING);
  }

  public static BigDecimal subtract(BigDecimal left, BigDecimal right) {
    BigDecimal l = left == null ? BigDecimal.ZERO : left;
    BigDecimal r = right == null ? BigDecimal.ZERO : right;
    return l.subtract(r).setScale(SCALE, ROUNDING);
  }

  /**
   * Normalizes an incoming request amount; rejects more than 4 decimal places to keep precision.
   */
  public static BigDecimal parse(BigDecimal value, String field) {
    if (value == null) {
      throw new IllegalArgumentException(field + "不能为空");
    }
    if (value.scale() > SCALE && value.stripTrailingZeros().scale() > SCALE) {
      throw new IllegalArgumentException(field + "最多支持 4 位小数");
    }
    return value.setScale(SCALE, ROUNDING);
  }
}
