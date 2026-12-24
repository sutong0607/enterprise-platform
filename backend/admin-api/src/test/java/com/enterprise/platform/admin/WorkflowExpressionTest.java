package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.enterprise.platform.workflow.expression.ConditionExpression;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Unit tests for the safe condition DSL used by workflow CONDITION gateways. */
class WorkflowExpressionTest {

  private Map<String, Object> ctx() {
    Map<String, Object> ctx = new HashMap<>();
    ctx.put("amount", 5000);
    ctx.put("days", 3);
    ctx.put("level", "VIP");
    ctx.put("urgent", true);
    Map<String, Object> form = new HashMap<>();
    form.put("type", "ANNUAL");
    form.put("dept", Map.of("code", "RD"));
    ctx.put("form", form);
    ctx.put("starterId", 1L);
    return ctx;
  }

  @Test
  void comparisonsAndLogicalOperators() {
    assertThat(ConditionExpression.evaluate("$amount >= 1000 && $days > 2", ctx())).isTrue();
    assertThat(ConditionExpression.evaluate("$amount < 1000 || $level == 'VIP'", ctx())).isTrue();
    assertThat(ConditionExpression.evaluate("!($days == 3) || $urgent", ctx())).isTrue();
    assertThat(ConditionExpression.evaluate("$amount > 10000 && $urgent", ctx())).isFalse();
  }

  @Test
  void nestedFormVariablesAndStringComparison() {
    assertThat(
            ConditionExpression.evaluate(
                "$form.type == 'ANNUAL' && $form.dept.code == 'RD'", ctx()))
        .isTrue();
    assertThat(ConditionExpression.evaluate("$starterId == 1 and $level != 'NORMAL'", ctx()))
        .isTrue();
  }

  @Test
  void arithmeticAndParentheses() {
    assertThat(ConditionExpression.evaluate("($amount + 500) / 2 == 2750", ctx())).isTrue();
    assertThat(ConditionExpression.evaluate("$amount % 1000 == 0 && -$days < 0", ctx())).isTrue();
    assertThat(ConditionExpression.evaluate("'a' + 'b' == 'ab'", ctx())).isTrue();
  }

  @Test
  void missingVariablesEvaluateToNullAndEqualitySupportsNull() {
    assertThat(ConditionExpression.evaluate("$missing == null", ctx())).isTrue();
    assertThat(ConditionExpression.evaluate("$missing != null", ctx())).isFalse();
    assertThat(ConditionExpression.evaluate("$form.absent == null", ctx())).isTrue();
  }

  @Test
  void invalidSyntaxIsRejectedWithHelpfulMessage() {
    assertThatThrownBy(() -> ConditionExpression.validate("$amount >>> 10"))
        .isInstanceOf(ConditionExpression.ExpressionException.class);
    assertThatThrownBy(() -> ConditionExpression.validate("($amount > 1"))
        .isInstanceOf(ConditionExpression.ExpressionException.class)
        .hasMessageContaining("右括号");
    assertThatThrownBy(() -> ConditionExpression.validate("T(java.lang.Runtime).getRuntime()"))
        .isInstanceOf(ConditionExpression.ExpressionException.class);
    assertThatThrownBy(() -> ConditionExpression.validate("amount > 10"))
        .isInstanceOf(ConditionExpression.ExpressionException.class)
        .hasMessageContaining("$");
    assertThatThrownBy(() -> ConditionExpression.validate(""))
        .isInstanceOf(ConditionExpression.ExpressionException.class);
  }

  @Test
  void typeErrorsAreRejectedAtEvaluation() {
    assertThatThrownBy(() -> ConditionExpression.evaluate("$amount > 'abc'", ctx()))
        .isInstanceOf(ConditionExpression.ExpressionException.class)
        .hasMessageContaining("无法比较");
    assertThatThrownBy(() -> ConditionExpression.evaluate("$amount && true", ctx()))
        .isInstanceOf(ConditionExpression.ExpressionException.class);
    assertThatThrownBy(() -> ConditionExpression.evaluate("$amount / 0 == 1", ctx()))
        .isInstanceOf(ConditionExpression.ExpressionException.class)
        .hasMessageContaining("除数");
  }

  @Test
  void collectionValuesCanBeComparedThroughNestedPath() {
    Map<String, Object> ctx = ctx();
    Map<String, Object> form = new HashMap<>();
    form.put("tags", List.of("A", "B"));
    ctx.put("form", form);
    assertThat(ConditionExpression.evaluate("$form.tags == null", ctx)).isFalse();
  }
}
