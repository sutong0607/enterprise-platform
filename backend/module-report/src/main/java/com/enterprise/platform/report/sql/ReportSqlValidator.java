package com.enterprise.platform.report.sql;

import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.report.config.ReportProperties;
import com.enterprise.platform.report.service.ReportTablePolicy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.JdbcNamedParameter;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import org.springframework.stereotype.Component;

/**
 * Dataset SQL safety gate.
 *
 * <p>Only a single flat read-only SELECT is accepted: no DDL/DML, no comments, no multi statements,
 * no sub-queries/UNION/CTE, no dangerous functions and no session variables. Every referenced table
 * must pass the configurable prefix whitelist (and tenant_id policy). At execution time a {@code
 * alias.tenant_id = :tenantId} predicate is injected for every table and all caller values are
 * bound as named JDBC parameters (never concatenated).
 */
@Component
public class ReportSqlValidator {

  private static final Set<String> FORBIDDEN_TOKENS =
      Set.of(
          "INSERT",
          "UPDATE",
          "DELETE",
          "DROP",
          "ALTER",
          "CREATE",
          "TRUNCATE",
          "MERGE",
          "REPLACE",
          "RENAME",
          "GRANT",
          "REVOKE",
          "CALL",
          "EXEC",
          "EXECUTE",
          "PREPARE",
          "DEALLOCATE",
          "HANDLER",
          "LOCK",
          "UNLOCK",
          "SHUTDOWN",
          "KILL",
          "LOAD",
          "INTO",
          "OUTFILE",
          "DUMPFILE",
          "INFILE",
          "UNION",
          "INTERSECT",
          "EXCEPT",
          "WITH",
          "FOR",
          "PROCEDURE",
          "ANALYSE",
          "SLEEP",
          "BENCHMARK",
          "LOAD_FILE",
          "GET_LOCK",
          "RELEASE_LOCK",
          "RELEASE_ALL_LOCKS",
          "IS_FREE_LOCK",
          "IS_USED_LOCK",
          "MASTER_POS_WAIT",
          "WAIT_FOR_EXECUTED_GTID_SET",
          "PASSWORD");

  private static final Pattern NAMED_PARAM = Pattern.compile(":([A-Za-z_][A-Za-z0-9_]*)");
  private static final Pattern TABLE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
  private static final Pattern COLUMN_REF =
      Pattern.compile("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)?");
  private static final Pattern SIMPLE_IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
  private static final Set<String> RESERVED_PARAMS =
      Set.of("tenantId", "currentUserId", "userDeptIds");
  private static final Set<String> FILTER_ONLY_PARAMS =
      Set.of("currentUserId", "userDeptIds", "tenantId");

  private final ReportTablePolicy tablePolicy;
  private final ReportProperties properties;

  public ReportSqlValidator(ReportTablePolicy tablePolicy, ReportProperties properties) {
    this.tablePolicy = tablePolicy;
    this.properties = properties;
  }

  public record TemplateInfo(Set<String> namedParams, List<String> tables) {}

  public record PreparedSql(String sql, Set<String> namedParams, List<String> tables) {}

  // ------------------------------------------------------------------ validation

  /** Validates a dataset SQL template and returns its named parameters and referenced tables. */
  public TemplateInfo validateTemplate(String template) {
    if (template == null || template.isBlank()) {
      fail("SQL 模板不能为空");
    }
    if (template.length() > 20000) {
      fail("SQL 模板不能超过 20000 个字符");
    }
    if (template.contains("${")) {
      fail("不允许在 SQL 中使用 ${} 字符串拼接，请改用 :参数名 占位符绑定");
    }
    String sanitized = sanitize(template);
    scanKeywords(sanitized, true);
    PlainSelect select = parsePlainSelect(template, sanitized);
    Set<String> params = namedParams(sanitized);
    List<String> tables = new ArrayList<>();
    inspectTables(select, tables);
    return new TemplateInfo(params, tables);
  }

  /**
   * Builds the executable SQL: injects tenant predicates for every referenced table and appends the
   * combined row-level filter expression (if any). The caller binds all named parameters.
   */
  public PreparedSql prepare(String template, String rowFilter) {
    String sanitized = sanitize(template);
    scanKeywords(sanitized, true);
    PlainSelect select = parsePlainSelect(template, sanitized);
    List<String> tables = new ArrayList<>();
    List<Expression> whereConditions = new ArrayList<>();
    applyTenantFilters(select, tables, whereConditions);
    Expression where = select.getWhere();
    for (Expression condition : whereConditions) {
      where = and(where, condition);
    }
    if (rowFilter != null && !rowFilter.isBlank()) {
      validateFilterExpression(rowFilter, null);
      Expression filter = parseCondition(rowFilter, "行级权限过滤条件");
      where = and(where, new ParenthesedExpressionList<>(filter));
    }
    select.setWhere(where);
    return new PreparedSql(select.toString(), namedParams(sanitized), tables);
  }

  /** Validates a CUSTOM row filter expression at rule-save time. */
  public void validateFilterExpression(String expression, Set<String> declaredParams) {
    if (expression == null || expression.isBlank()) {
      fail("行过滤条件不能为空");
    }
    if (expression.length() > 1000) {
      fail("行过滤条件不能超过 1000 个字符");
    }
    if (expression.contains("${")) {
      fail("行过滤条件不允许使用 ${} 拼接");
    }
    String sanitized = sanitize(expression);
    scanKeywords(sanitized, false);
    Matcher matcher = NAMED_PARAM.matcher(sanitized);
    while (matcher.find()) {
      String name = matcher.group(1);
      boolean allowed = FILTER_ONLY_PARAMS.contains(name);
      if (!allowed && declaredParams != null && declaredParams.contains(name)) {
        allowed = true;
      }
      if (!allowed) {
        fail("行过滤条件使用了不可用的占位符：" + name);
      }
    }
    parseCondition(expression, "行过滤条件");
  }

  public void requireColumnRef(String value, String label) {
    if (value == null || !COLUMN_REF.matcher(value.trim()).matches()) {
      fail(label + "必须是列名或 别名.列名 形式：" + value);
    }
  }

  public void requireSimpleIdentifier(String value, String label) {
    if (value == null || !SIMPLE_IDENT.matcher(value.trim()).matches()) {
      fail(label + "只能包含字母、数字和下划线，且不能以数字开头：" + value);
    }
  }

  private void scanKeywords(String sanitized, boolean requireSelect) {
    Matcher matcher = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*").matcher(sanitized);
    String first = null;
    int selectCount = 0;
    Set<String> seen = new LinkedHashSet<>();
    while (matcher.find()) {
      String token = matcher.group().toUpperCase(Locale.ROOT);
      if (first == null) {
        first = token;
      }
      seen.add(token);
      if ("SELECT".equals(token)) {
        selectCount++;
      }
      if (FORBIDDEN_TOKENS.contains(token)) {
        fail("SQL 仅允许只读 SELECT，禁止的关键字/函数：" + matcher.group());
      }
    }
    if (requireSelect) {
      if (first == null || !"SELECT".equals(first)) {
        fail("SQL 必须是以 SELECT 开头的只读查询");
      }
      if (selectCount != 1) {
        fail("SQL 只允许一条平铺 SELECT，不支持子查询/UNION/WITH");
      }
    } else if (selectCount > 0) {
      fail("行过滤条件中不允许出现 SELECT 子查询");
    }
  }

  private PlainSelect parsePlainSelect(String template, String sanitized) {
    Select select;
    try {
      var statement = CCJSqlParserUtil.parse(template);
      if (!(statement instanceof PlainSelect plain)) {
        fail("SQL 必须是单条 SELECT 查询");
        return null;
      }
      select = plain;
    } catch (BusinessException ex) {
      throw ex;
    } catch (Exception ex) {
      fail("SQL 解析失败：" + firstLine(ex.getMessage()));
      return null;
    }
    PlainSelect plain = (PlainSelect) select;
    if (plain.getWithItemsList() != null && !plain.getWithItemsList().isEmpty()) {
      fail("不支持 WITH/CTE 查询");
    }
    if (plain.getForClause() != null) {
      fail("不允许使用 FOR UPDATE / FOR SHARE 锁定查询");
    }
    if (plain.getFromItem() == null) {
      fail("SELECT 必须包含 FROM 数据表");
    }
    return plain;
  }

  private Expression parseCondition(String expression, String label) {
    try {
      Expression parsed = CCJSqlParserUtil.parseCondExpression(expression);
      if (parsed == null) {
        fail(label + "无法解析");
      }
      return parsed;
    } catch (BusinessException ex) {
      throw ex;
    } catch (Exception ex) {
      fail(label + "解析失败：" + firstLine(ex.getMessage()));
      return null;
    }
  }

  private void inspectTables(PlainSelect select, List<String> tables) {
    if (!(select.getFromItem() instanceof Table first)) {
      fail("FROM 只允许直接查询白名单内的物理表（不支持子查询/表函数）");
      return;
    }
    validateTable(first, tables);
    for (Join join : safeJoins(select)) {
      if (!(join.getRightItem() instanceof Table table)) {
        fail("JOIN 只允许直接连接白名单内的物理表（不支持子查询/表函数）");
        continue;
      }
      validateJoinType(join);
      validateTable(table, tables);
    }
    if (tables.size() > properties.maxTables()) {
      fail("单条报表 SQL 最多引用 " + properties.maxTables() + " 张表");
    }
  }

  private void validateJoinType(Join join) {
    if (join.isNatural()
        || join.isCross()
        || join.isRight()
        || join.isFull()
        || join.isStraight()
        || join.isSemi()
        || join.isApply()) {
      fail("仅支持 INNER JOIN / LEFT JOIN（不支持 RIGHT/FULL/CROSS/NATURAL JOIN）");
    }
    if (!join.isSimple() && !join.isInnerJoin() && !join.isLeft()) {
      fail("仅支持 INNER JOIN / LEFT JOIN");
    }
  }

  private void validateTable(Table table, List<String> tables) {
    if (table.getSchemaName() != null
        || table.getDatabaseName() != null
        || (table.getSchemaName() == null
            && table.getFullyQualifiedName() != null
            && table.getFullyQualifiedName().contains("."))) {
      fail("不允许跨库/带 schema 的表引用：" + table.getFullyQualifiedName());
    }
    String name = stripQuotes(table.getName());
    if (!TABLE_NAME.matcher(name).matches()) {
      fail("数据表名不合法：" + name);
    }
    String normal = name.toLowerCase(Locale.ROOT);
    tablePolicy.requireAllowed(normal);
    tables.add(normal);
  }

  private void applyTenantFilters(
      PlainSelect select, List<String> tables, List<Expression> whereConditions) {
    Table from = (Table) select.getFromItem();
    tables.add(stripQuotes(from.getName()).toLowerCase(Locale.ROOT));
    whereConditions.add(tenantCondition(qualifier(from)));
    for (Join join : safeJoins(select)) {
      Table table = (Table) join.getRightItem();
      tables.add(stripQuotes(table.getName()).toLowerCase(Locale.ROOT));
      tablePolicy.requireAllowed(stripQuotes(table.getName()).toLowerCase(Locale.ROOT));
      Expression condition = tenantCondition(qualifier(table));
      Collection<Expression> ons = join.getOnExpressions();
      if (ons != null && !ons.isEmpty()) {
        List<Expression> combined = new ArrayList<>();
        for (Expression on : ons) {
          combined.add(and(on, condition));
        }
        join.setOnExpressions(combined);
      } else {
        // Comma join / CROSS-free INNER JOIN without ON behaves as an inner join: WHERE is safe.
        whereConditions.add(condition);
      }
    }
  }

  private Expression tenantCondition(String qualifier) {
    Column column = new Column(new Table(qualifier), "tenant_id");
    return new EqualsTo(column, new JdbcNamedParameter("tenantId"));
  }

  private String qualifier(Table table) {
    if (table.getAlias() != null) {
      String alias = stripQuotes(table.getAlias().getName());
      if (!SIMPLE_IDENT.matcher(alias).matches()) {
        fail("表别名不合法：" + alias);
      }
      return alias;
    }
    String name = stripQuotes(table.getName());
    if (!SIMPLE_IDENT.matcher(name).matches()) {
      fail("表名不合法：" + name);
    }
    return name;
  }

  private List<Join> safeJoins(PlainSelect select) {
    return select.getJoins() == null ? List.of() : select.getJoins();
  }

  private Set<String> namedParams(String sanitized) {
    Set<String> params = new LinkedHashSet<>();
    Matcher matcher = NAMED_PARAM.matcher(sanitized);
    while (matcher.find()) {
      String name = matcher.group(1);
      if (name.length() > 32) {
        fail("参数名过长：" + name);
      }
      params.add(name);
    }
    return params;
  }

  /** Removes string literals and quoted identifiers; rejects comments, semicolons and variables. */
  private String sanitize(String sql) {
    StringBuilder out = new StringBuilder(sql.length());
    int i = 0;
    int n = sql.length();
    while (i < n) {
      char c = sql.charAt(i);
      if (c == '\'' || c == '"') {
        char quote = c;
        out.append(' ');
        i++;
        boolean closed = false;
        while (i < n) {
          char ch = sql.charAt(i);
          if (ch == '\\' && i + 1 < n) {
            out.append("  ");
            i += 2;
            continue;
          }
          if (ch == quote) {
            if (i + 1 < n && sql.charAt(i + 1) == quote) {
              out.append("  ");
              i += 2;
              continue;
            }
            closed = true;
            out.append(' ');
            i++;
            break;
          }
          out.append(ch == '\n' ? '\n' : ' ');
          i++;
        }
        if (!closed) {
          fail("SQL 中存在未闭合的字符串字面量");
        }
        continue;
      }
      if (c == '`') {
        int end = sql.indexOf('`', i + 1);
        if (end < 0) {
          fail("SQL 中存在未闭合的反引号标识符");
        }
        String ident = sql.substring(i + 1, end);
        if (ident.isEmpty() || ident.contains("`")) {
          fail("反引号标识符不合法");
        }
        out.append('q');
        i = end + 1;
        continue;
      }
      out.append(c);
      i++;
    }
    String code = out.toString();
    if (code.contains(";")) {
      fail("SQL 只允许单条语句，禁止分号和多语句");
    }
    if (code.contains("--") || code.contains("/*") || code.contains("#")) {
      fail("SQL 不允许包含注释");
    }
    if (code.contains("@")) {
      fail("SQL 不允许使用会话变量或用户变量（@）");
    }
    if (code.indexOf('\0') >= 0) {
      fail("SQL 包含非法控制字符");
    }
    return code;
  }

  private String stripQuotes(String value) {
    if (value == null) {
      return "";
    }
    String v = value.trim();
    if (v.length() >= 2
        && ((v.startsWith("`") && v.endsWith("`")) || (v.startsWith("\"") && v.endsWith("\"")))) {
      return v.substring(1, v.length() - 1);
    }
    return v;
  }

  private Expression and(Expression left, Expression right) {
    if (left == null) {
      return right;
    }
    return new AndExpression(new ParenthesedExpressionList<>(left), right);
  }

  private String firstLine(String message) {
    if (message == null) {
      return "未知错误";
    }
    int idx = message.indexOf('\n');
    String line = idx >= 0 ? message.substring(0, idx) : message;
    return line.length() > 200 ? line.substring(0, 200) : line;
  }

  private void fail(String message) {
    throw new BusinessException(ErrorCode.PARAM_ERROR, message);
  }
}
