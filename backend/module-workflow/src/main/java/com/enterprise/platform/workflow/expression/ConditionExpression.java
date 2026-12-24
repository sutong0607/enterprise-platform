package com.enterprise.platform.workflow.expression;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Safe, self-built condition DSL used by condition gateways.
 *
 * <p>Grammar (no function calls, no reflection, no method invocation):
 *
 * <pre>
 * or      := and (("||" | "or") and)*
 * and     := compare (("&&" | "and") compare)*
 * compare := additive (("==" | "!=" | "&gt;" | "&gt;=" | "&lt;" | "&lt;=") additive)?
 * additive:= multiply (("+" | "-") multiply)*
 * multiply:= unary (("*" | "/" | "%") unary)*
 * unary   := ("!" | "not" | "-" | "+") unary | primary
 * primary := NUMBER | STRING | true | false | null | VAR | "(" or ")"
 * VAR     := "$" IDENT ("." IDENT)*
 * </pre>
 *
 * <p>Variables are looked up in the provided evaluation context map. Missing keys evaluate to
 * {@code null}. Logical operators require boolean operands; comparisons require two numbers or two
 * strings; equality supports null.
 */
public final class ConditionExpression {

  private ConditionExpression() {}

  /** Throws {@link ExpressionException} when the expression is syntactically invalid. */
  public static void validate(String expression) {
    parse(expression);
  }

  /** Evaluates the expression; returns the boolean result (must be a boolean value). */
  public static boolean evaluate(String expression, Map<String, Object> context) {
    Expr expr = parse(expression);
    Object value = expr.eval(context == null ? Map.of() : context);
    if (value instanceof Boolean bool) {
      return bool;
    }
    throw new ExpressionException("条件表达式结果必须是布尔值（true/false），实际：" + value);
  }

  // ------------------------------------------------------------------ tokenizer

  private enum Kind {
    NUMBER,
    STRING,
    BOOL,
    NULL,
    VAR,
    OP,
    LPAREN,
    RPAREN,
    EOF
  }

  private record Token(Kind kind, String text) {}

  private static List<Token> tokenize(String source) {
    List<Token> tokens = new ArrayList<>();
    int i = 0;
    int n = source.length();
    while (i < n) {
      char c = source.charAt(i);
      if (Character.isWhitespace(c)) {
        i++;
        continue;
      }
      if (Character.isDigit(c)
          || (c == '.' && i + 1 < n && Character.isDigit(source.charAt(i + 1)))) {
        int start = i;
        while (i < n && Character.isDigit(source.charAt(i))) i++;
        if (i < n && source.charAt(i) == '.') {
          i++;
          while (i < n && Character.isDigit(source.charAt(i))) i++;
        }
        tokens.add(new Token(Kind.NUMBER, source.substring(start, i)));
        continue;
      }
      if (c == '\'' || c == '"') {
        char quote = c;
        StringBuilder sb = new StringBuilder();
        i++;
        boolean closed = false;
        while (i < n) {
          char ch = source.charAt(i++);
          if (ch == quote) {
            closed = true;
            break;
          }
          if (ch == '\\' && i < n) {
            char esc = source.charAt(i++);
            switch (esc) {
              case 'n' -> sb.append('\n');
              case 't' -> sb.append('\t');
              case 'r' -> sb.append('\r');
              case '\\' -> sb.append('\\');
              case '\'' -> sb.append('\'');
              case '"' -> sb.append('"');
              default -> sb.append(esc);
            }
          } else {
            sb.append(ch);
          }
        }
        if (!closed) {
          throw new ExpressionException("字符串缺少结束引号");
        }
        tokens.add(new Token(Kind.STRING, sb.toString()));
        continue;
      }
      if (c == '$') {
        i++;
        int start = i;
        if (i >= n || !isIdentStart(source.charAt(i))) {
          throw new ExpressionException("$ 后必须紧跟变量名");
        }
        while (i < n && (isIdentPart(source.charAt(i)) || source.charAt(i) == '.')) i++;
        if (i < n - 1 && source.charAt(i) == '.' && !isIdentStart(source.charAt(i + 1))) {
          throw new ExpressionException("变量路径格式错误");
        }
        String path = source.substring(start, i);
        if (path.endsWith(".") || path.contains("..")) {
          throw new ExpressionException("变量路径格式错误：" + path);
        }
        tokens.add(new Token(Kind.VAR, path));
        continue;
      }
      if (isIdentStart(c)) {
        int start = i;
        while (i < n && isIdentPart(source.charAt(i))) i++;
        String word = source.substring(start, i);
        switch (word) {
          case "true" -> tokens.add(new Token(Kind.BOOL, "true"));
          case "false" -> tokens.add(new Token(Kind.BOOL, "false"));
          case "null" -> tokens.add(new Token(Kind.NULL, "null"));
          case "and" -> tokens.add(new Token(Kind.OP, "&&"));
          case "or" -> tokens.add(new Token(Kind.OP, "||"));
          case "not" -> tokens.add(new Token(Kind.OP, "!"));
          default ->
              throw new ExpressionException(
                  "不支持的标识符：" + word + "（变量必须以 $ 开头，仅支持 true/false/null/and/or/not）");
        }
        continue;
      }
      if (c == '(') {
        tokens.add(new Token(Kind.LPAREN, "("));
        i++;
        continue;
      }
      if (c == ')') {
        tokens.add(new Token(Kind.RPAREN, ")"));
        i++;
        continue;
      }
      if (i + 1 < n) {
        String two = source.substring(i, i + 2);
        if (two.equals("==")
            || two.equals("!=")
            || two.equals(">=")
            || two.equals("<=")
            || two.equals("&&")
            || two.equals("||")) {
          tokens.add(new Token(Kind.OP, two));
          i += 2;
          continue;
        }
      }
      if ("<>!+-*/%".indexOf(c) >= 0) {
        tokens.add(new Token(Kind.OP, String.valueOf(c)));
        i++;
        continue;
      }
      if (c == '&' || c == '|') {
        throw new ExpressionException("逻辑运算符请使用 && / ||");
      }
      throw new ExpressionException("无法识别的字符：" + c);
    }
    tokens.add(new Token(Kind.EOF, ""));
    return tokens;
  }

  private static boolean isIdentStart(char c) {
    return Character.isLetter(c) || c == '_';
  }

  private static boolean isIdentPart(char c) {
    return Character.isLetterOrDigit(c) || c == '_';
  }

  // ------------------------------------------------------------------ parser + AST

  private static Expr parse(String expression) {
    if (expression == null || expression.isBlank()) {
      throw new ExpressionException("条件表达式不能为空");
    }
    if (expression.length() > 500) {
      throw new ExpressionException("条件表达式长度不能超过 500");
    }
    Parser parser = new Parser(tokenize(expression));
    Expr expr = parser.parseOr();
    if (parser.peek().kind != Kind.EOF) {
      throw new ExpressionException("表达式末尾存在无法解析的内容：" + parser.peek().text);
    }
    return expr;
  }

  private static final class Parser {
    private final List<Token> tokens;
    private int pos;

    private Parser(List<Token> tokens) {
      this.tokens = tokens;
    }

    Token peek() {
      return tokens.get(pos);
    }

    Token next() {
      return tokens.get(pos++);
    }

    boolean matchOp(String op) {
      Token token = peek();
      if (token.kind == Kind.OP && token.text.equals(op)) {
        pos++;
        return true;
      }
      return false;
    }

    Expr parseOr() {
      Expr left = parseAnd();
      while (matchOp("||")) {
        left = new Binary("||", left, parseAnd());
      }
      return left;
    }

    Expr parseAnd() {
      Expr left = parseCompare();
      while (matchOp("&&")) {
        left = new Binary("&&", left, parseCompare());
      }
      return left;
    }

    Expr parseCompare() {
      Expr left = parseAdditive();
      Token token = peek();
      if (token.kind == Kind.OP
          && (token.text.equals("==")
              || token.text.equals("!=")
              || token.text.equals(">")
              || token.text.equals(">=")
              || token.text.equals("<")
              || token.text.equals("<="))) {
        pos++;
        return new Binary(token.text, left, parseAdditive());
      }
      return left;
    }

    Expr parseAdditive() {
      Expr left = parseMultiplicative();
      while (true) {
        if (matchOp("+")) left = new Binary("+", left, parseMultiplicative());
        else if (matchOp("-")) left = new Binary("-", left, parseMultiplicative());
        else break;
      }
      return left;
    }

    Expr parseMultiplicative() {
      Expr left = parseUnary();
      while (true) {
        if (matchOp("*")) left = new Binary("*", left, parseUnary());
        else if (matchOp("/")) left = new Binary("/", left, parseUnary());
        else if (matchOp("%")) left = new Binary("%", left, parseUnary());
        else break;
      }
      return left;
    }

    Expr parseUnary() {
      if (matchOp("!")) return new Unary("!", parseUnary());
      if (matchOp("-")) return new Unary("-", parseUnary());
      if (matchOp("+")) return new Unary("+", parseUnary());
      return parsePrimary();
    }

    Expr parsePrimary() {
      Token token = next();
      switch (token.kind) {
        case NUMBER -> {
          try {
            return new Literal(Double.parseDouble(token.text));
          } catch (NumberFormatException ex) {
            throw new ExpressionException("数字格式错误：" + token.text);
          }
        }
        case STRING -> {
          return new Literal(token.text);
        }
        case BOOL -> {
          return new Literal(Boolean.parseBoolean(token.text));
        }
        case NULL -> {
          return new Literal(null);
        }
        case VAR -> {
          return new Variable(token.text);
        }
        case LPAREN -> {
          Expr inner = parseOr();
          Token closing = next();
          if (closing.kind != Kind.RPAREN) {
            throw new ExpressionException("缺少右括号");
          }
          return inner;
        }
        default -> throw new ExpressionException("表达式语法错误，意外的符号：" + token.text);
      }
    }
  }

  private sealed interface Expr permits Literal, Variable, Unary, Binary {
    Object eval(Map<String, Object> context);
  }

  private record Literal(Object value) implements Expr {
    @Override
    public Object eval(Map<String, Object> context) {
      return value;
    }
  }

  private record Variable(String path) implements Expr {
    @Override
    public Object eval(Map<String, Object> context) {
      String[] parts = path.split("\\.");
      Object value = context.get(parts[0]);
      for (int i = 1; i < parts.length && value != null; i++) {
        if (value instanceof Map<?, ?> map) {
          value = map.get(parts[i]);
        } else {
          return null;
        }
      }
      return value;
    }
  }

  private record Unary(String op, Expr operand) implements Expr {
    @Override
    public Object eval(Map<String, Object> context) {
      Object value = operand.eval(context);
      switch (op) {
        case "!" -> {
          if (value instanceof Boolean bool) return !bool;
          throw new ExpressionException("! 需要布尔值，实际：" + value);
        }
        case "-" -> {
          return -number(value, "一元 -");
        }
        case "+" -> {
          return number(value, "一元 +");
        }
        default -> throw new ExpressionException("未知的一元运算符：" + op);
      }
    }
  }

  private record Binary(String op, Expr left, Expr right) implements Expr {
    @Override
    public Object eval(Map<String, Object> context) {
      Object l = left.eval(context);
      Object r = right.eval(context);
      switch (op) {
        case "&&" -> {
          return bool(l, "&&") && bool(r, "&&");
        }
        case "||" -> {
          return bool(l, "||") || bool(r, "||");
        }
        case "==" -> {
          return equal(l, r);
        }
        case "!=" -> {
          return !equal(l, r);
        }
        case ">" -> {
          return compare(l, r) > 0;
        }
        case ">=" -> {
          return compare(l, r) >= 0;
        }
        case "<" -> {
          return compare(l, r) < 0;
        }
        case "<=" -> {
          return compare(l, r) <= 0;
        }
        case "+" -> {
          if (l instanceof String || r instanceof String) {
            return String.valueOf(l) + String.valueOf(r);
          }
          return number(l, "+") + number(r, "+");
        }
        case "-" -> {
          return number(l, "-") - number(r, "-");
        }
        case "*" -> {
          return number(l, "*") * number(r, "*");
        }
        case "/" -> {
          double divisor = number(r, "/");
          if (divisor == 0) throw new ExpressionException("除数不能为 0");
          return number(l, "/") / divisor;
        }
        case "%" -> {
          double divisor = number(r, "%");
          if (divisor == 0) throw new ExpressionException("除数不能为 0");
          return number(l, "%") % divisor;
        }
        default -> throw new ExpressionException("未知的运算符：" + op);
      }
    }
  }

  private static boolean bool(Object value, String op) {
    if (value instanceof Boolean b) return b;
    throw new ExpressionException(op + " 需要布尔值，实际：" + value);
  }

  private static double number(Object value, String op) {
    if (value instanceof Number n) return n.doubleValue();
    throw new ExpressionException(op + " 需要数字，实际：" + value);
  }

  private static boolean equal(Object l, Object r) {
    if (l == null || r == null) return l == r;
    if (l instanceof Number a && r instanceof Number b) return a.doubleValue() == b.doubleValue();
    return Objects.equals(l, r);
  }

  private static int compare(Object l, Object r) {
    if (l instanceof Number a && r instanceof Number b) {
      return Double.compare(a.doubleValue(), b.doubleValue());
    }
    if (l instanceof String a && r instanceof String b) {
      return a.compareTo(b);
    }
    throw new ExpressionException("无法比较：" + l + " 与 " + r);
  }

  /** Invalid expression or evaluation failure (converted to a 400 by callers). */
  public static class ExpressionException extends RuntimeException {
    public ExpressionException(String message) {
      super(message);
    }
  }
}
