package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 11 report integration tests (H2 + MockMvc + real Spring beans): parameterised dataset
 * execution, SQL injection rejection, tenant-filter injection, per-role row/column policies,
 * timeout/row-limit guard, dashboard preview/publish/share/role visibility/cache, subscription
 * notification snapshots, Excel/PDF export and permission/tenant isolation.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage11ReportIntegrationTests {

  private static final String PASSWORD = "Stage11@123";

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;

  private String adminToken;

  @BeforeEach
  void setUp() throws Exception {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
    adminToken = loginAccess("admin", "Admin@123456");
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
  }

  // ------------------------------------------------------------------ 1 dataset CRUD + params

  @Test
  void datasetCrudParameterisedRunAndTenantIsolation() throws Exception {
    seedCustomer(2001, 1, "S11-C-001", "S11 甲", 1, 1, "重点");
    seedCustomer(2002, 1, "S11-C-002", "S11 乙", 2, 1, null);
    seedCustomer(2003, 1, "S11-C-003", "S11 丙", 1, 1, null);
    seedCustomer(2004, 2, "S11-C-004", "S11 丁", 1, 1, null);
    seedCustomer(2005, 1, "OTHER-001", "其他客户", 1, 1, null);

    List<Map<String, Object>> params =
        List.of(
            param("ownerId", "负责人", "NUMBER", "1", false),
            param("namePattern", "名称模式", "STRING", "S11%", false),
            param("minNo", "起始编号", "STRING", null, true));
    List<Map<String, Object>> fields =
        List.of(
            field("customer_no", "客户编号", "STRING"),
            field("customer_name", "客户名称", "STRING"),
            field("owner_id", "负责人", "NUMBER"));
    String sql =
        "SELECT c.customer_no AS customer_no, c.customer_name AS customer_name, c.owner_id AS owner_id"
            + " FROM crm_customer c WHERE c.deleted = 0 AND c.owner_id = :ownerId"
            + " AND c.customer_name LIKE :namePattern AND c.customer_no >= :minNo"
            + " ORDER BY c.customer_no";
    String id = createDataset("S11 客户数据", sql, params, fields, null, null, 0);

    // defaults applied: ownerId=1, namePattern='S11%', explicit minNo, tenant filter excludes
    // tenant 2
    MvcResult runDefault =
        perform(
            post("/report/datasets/{id}/test-run", id),
            adminToken,
            Map.of("params", Map.of("minNo", "S11-C-000")));
    String defaultBody = okBody(runDefault);
    assertThat(numberAt(defaultBody, "$.data.rowCount")).isEqualTo(2);
    assertThat(numberAt(defaultBody, "$.data.maxRows")).isEqualTo(1000);
    assertThat(numberAt(defaultBody, "$.data.durationMs")).isGreaterThanOrEqualTo(0);
    assertThat(JsonPath.<Boolean>read(defaultBody, "$.data.truncated")).isFalse();
    assertThat(JsonPath.<Boolean>read(defaultBody, "$.data.cached")).isFalse();
    assertThat((String) JsonPath.read(defaultBody, "$.data.dataSource")).isEqualTo("primary");
    assertThat(JsonPath.<List<String>>read(defaultBody, "$.data.columns[*].label"))
        .containsExactly("客户编号", "客户名称", "负责人");
    assertThat(JsonPath.<List<String>>read(defaultBody, "$.data.columns[*].name"))
        .containsExactly("customer_no", "customer_name", "owner_id");
    assertThat((String) JsonPath.read(defaultBody, "$.data.columns[2].type")).isEqualTo("NUMBER");
    assertThat(JsonPath.<List<String>>read(defaultBody, "$.data.rows[*].customer_no"))
        .containsExactly("S11-C-001", "S11-C-003");

    // explicit parameter overrides default
    String bodyOwner2 =
        okBody(
            perform(
                post("/report/datasets/{id}/test-run", id),
                adminToken,
                Map.of("params", Map.of("minNo", "S11-C-000", "ownerId", "2"))));
    assertThat(numberAt(bodyOwner2, "$.data.rowCount")).isEqualTo(1);
    assertThat((String) JsonPath.read(bodyOwner2, "$.data.rows[0].customer_name"))
        .isEqualTo("S11 乙");
    String bodyPattern =
        okBody(
            perform(
                post("/report/datasets/{id}/test-run", id),
                adminToken,
                Map.of("params", Map.of("minNo", "S11-C-000", "namePattern", "OTHER%"))));
    assertThat(numberAt(bodyPattern, "$.data.rowCount")).isZero();

    // required parameter missing -> 400
    MvcResult missing =
        perform(post("/report/datasets/{id}/test-run", id), adminToken, Map.of("params", Map.of()));
    assertStandardError(missing, 400);
    assertThat(messageOf(missing)).contains("缺少必填参数");

    // wrong type -> 400
    MvcResult wrongType =
        perform(
            post("/report/datasets/{id}/test-run", id),
            adminToken,
            Map.of("params", Map.of("minNo", "S11-C-000", "ownerId", "abc")));
    assertStandardError(wrongType, 400);
    assertThat(messageOf(wrongType)).contains("类型不匹配");

    // unknown parameter -> 400
    MvcResult unknown =
        perform(
            post("/report/datasets/{id}/test-run", id),
            adminToken,
            Map.of("params", Map.of("minNo", "S11-C-000", "notDeclared", "1")));
    assertStandardError(unknown, 400);
    assertThat(messageOf(unknown)).contains("未知参数");

    // list/detail contain definitions + audit
    String list =
        okBody(perform(get("/report/datasets").param("keyword", "客户数据"), adminToken, null));
    assertThat(numberAt(list, "$.data.total")).isEqualTo(1);
    assertThat(numberAt(list, "$.data.list[0].params.length()")).isEqualTo(3);
    String detail = okBody(perform(get("/report/datasets/{id}", id), adminToken, null));
    assertThat((String) JsonPath.read(detail, "$.data.dataset.datasetName")).isEqualTo("S11 客户数据");
    assertThat(JsonPath.<List<?>>read(detail, "$.data.rules")).isEmpty();
    long auditCreate =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'report' AND action = 'dataset-create'",
            Long.class);
    assertThat(auditCreate).isGreaterThanOrEqualTo(1);

    // update
    String updated =
        okBody(
            perform(
                put("/report/datasets/{id}", id),
                adminToken,
                dataset("S11 客户数据 v2", sql, params, fields, null, null, 0)));
    assertThat((String) JsonPath.read(updated, "$.data.datasetName")).isEqualTo("S11 客户数据 v2");
    long auditUpdate =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'report' AND action = 'dataset-update'",
            Long.class);
    assertThat(auditUpdate).isGreaterThanOrEqualTo(1);

    // tenant ownership: dataset moved to tenant 2 becomes 404 for tenant 1 admin
    jdbcTemplate.update("UPDATE report_dataset SET tenant_id = 2 WHERE id = ?", Long.parseLong(id));
    MvcResult crossTenant = perform(get("/report/datasets/{id}", id), adminToken, null);
    assertStandardError(crossTenant, 404);
    assertStandardError(
        perform(post("/report/datasets/{id}/test-run", id), adminToken, Map.of()), 404);
    jdbcTemplate.update("UPDATE report_dataset SET tenant_id = 1 WHERE id = ?", Long.parseLong(id));

    // delete
    String temp =
        createDataset(
            "S11 临时数据集",
            "SELECT c.customer_no AS customer_no FROM crm_customer c",
            null,
            null,
            5,
            5,
            0);
    okBody(perform(delete("/report/datasets/{id}", temp), adminToken, null));
    assertStandardError(perform(get("/report/datasets/{id}", temp), adminToken, null), 404);
  }

  // ------------------------------------------------------------------ 2 SQL injection guard

  @Test
  void sqlGuardRejectsInjectionDdlMultiStatementAndSubqueries() throws Exception {
    seedCustomer(2101, 1, "S11-G-001", "S11 守卫甲", 1, 1, null);
    seedCustomer(2102, 1, "S11-G-002", "S11 守卫乙", 1, 1, null);
    seedCustomer(2103, 2, "S11-G-003", "S11 守卫丙", 1, 1, null);
    List<Map<String, Object>> owner = List.of(param("ownerId", "负责人", "NUMBER", "1", false));

    rejectSql("SELECT * FROM crm_customer; DROP TABLE crm_customer", "分号");
    rejectSql("SELECT * FROM crm_customer; DELETE FROM crm_customer", "分号");
    rejectSql("SELECT * FROM crm_customer -- comment", "注释");
    rejectSql("SELECT * FROM crm_customer /* comment */", "注释");
    rejectSql("DELETE FROM crm_customer", "禁止");
    rejectSql("UPDATE crm_customer SET customer_name = 'x'", "禁止");
    rejectSql("SELECT * FROM crm_customer UNION SELECT * FROM crm_customer", "禁止");
    rejectSql("SELECT * FROM crm_customer WHERE id IN (SELECT id FROM crm_customer)", "平铺 SELECT");
    rejectSql("SELECT * FROM sys_user", "禁止");
    rejectSql("SELECT * FROM sys_tenant", "禁止");
    rejectSql("SELECT * FROM evil_table", "白名单");
    rejectSql("SELECT * FROM crm_customer WHERE customer_name = '${name}'", "字符串拼接");
    rejectSql("SELECT SLEEP(10)", "禁止的关键字");
    rejectSql("SELECT * FROM crm_customer WHERE customer_name = :notDeclared", "未定义参数");

    // reserved parameter name cannot be declared
    MvcResult reserved =
        perform(
            post("/report/datasets"),
            adminToken,
            dataset(
                "S11 保留名",
                "SELECT c.id AS id FROM crm_customer c WHERE c.tenant_id = :tenantId",
                List.of(param("tenantId", "租户", "NUMBER", "1", false)),
                null,
                null,
                null,
                0));
    assertStandardError(reserved, 400);
    assertThat(messageOf(reserved)).contains("系统保留名");

    // tenant predicate is injected: an OR 1=1 in the template cannot cross tenants
    String orId =
        createDataset(
            "S11 OR 注入",
            "SELECT c.customer_no AS customer_no, c.tenant_id AS tenant_id FROM crm_customer c WHERE c.deleted = 0 OR 1 = 1 ORDER BY c.customer_no",
            null,
            List.of(field("customer_no", "编号", "STRING")),
            10,
            100,
            0);
    String orRun =
        okBody(perform(post("/report/datasets/{id}/test-run", orId), adminToken, Map.of()));
    assertThat(numberAt(orRun, "$.data.rowCount")).isEqualTo(2);
    assertThat(JsonPath.<List<String>>read(orRun, "$.data.rows[*].customer_no"))
        .containsExactly("S11-G-001", "S11-G-002");

    // parameter value is bound, never concatenated
    String boundId =
        createDataset(
            "S11 绑定参数",
            "SELECT c.customer_no AS customer_no FROM crm_customer c WHERE c.deleted = 0 AND c.customer_name = :name",
            List.of(param("name", "客户名", "STRING", null, true)),
            List.of(field("customer_no", "编号", "STRING")),
            10,
            100,
            0);
    String injected =
        okBody(
            perform(
                post("/report/datasets/{id}/test-run", boundId),
                adminToken,
                Map.of("params", Map.of("name", "x' OR '1'='1"))));
    assertThat(numberAt(injected, "$.data.rowCount")).isZero();
    String exact =
        okBody(
            perform(
                post("/report/datasets/{id}/test-run", boundId),
                adminToken,
                Map.of("params", Map.of("name", "S11 守卫甲"))));
    assertThat(numberAt(exact, "$.data.rowCount")).isEqualTo(1);

    // a dataset without a FROM table is rejected explicitly
    rejectSql("SELECT 1 AS one", "FROM");
  }

  // ------------------------------------------------------------------ 3 row/column rules

  @Test
  void rowAndColumnRulesProduceDifferentResultsByRole() throws Exception {
    String deptA = createDept("S11 销售 A", "1");
    String deptB = createDept("S11 销售 B", "1");
    String deptBChild = createDept("S11 销售 B 子部门", deptB);
    long pExecute = permId("rpt:dataset:execute");
    String roleA = createRole("S11_SALES_A", "S11 销售A", "4", List.of(pExecute));
    String roleB = createRole("S11_SALES_B", "S11 销售B", "4", List.of(pExecute));
    String roleC = createRole("S11_NORULE", "S11 无行规则", "4", List.of(pExecute));
    String userA = createUser("s11_sales_a", deptA, List.of(roleA), "s11_sales_a@example.com");
    String userB = createUser("s11_sales_b", deptB, List.of(roleB), "s11_sales_b@example.com");
    createUser("s11_norule", deptA, List.of(roleC), "s11_norule@example.com");
    String tokenA = loginAccess("s11_sales_a", PASSWORD);
    String tokenB = loginAccess("s11_sales_b", PASSWORD);
    String tokenC = loginAccess("s11_norule", PASSWORD);

    seedCustomer(2201, 1, "S11R-001", "客户一", 1, 1, "secret-admin");
    seedCustomer(
        2202, 1, "S11R-002", "客户二", Long.parseLong(userA), Long.parseLong(deptA), "secret-a1");
    seedCustomer(
        2203, 1, "S11R-003", "客户三", Long.parseLong(userA), Long.parseLong(deptA), "secret-a2");
    seedCustomer(
        2204, 1, "S11R-004", "客户四", Long.parseLong(userB), Long.parseLong(deptB), "secret-b1");
    seedCustomer(2205, 1, "S11R-005", "客户五", 1, Long.parseLong(deptBChild), "secret-child");
    seedCustomer(2206, 1, "S11R-006", "客户六", Long.parseLong(userA), 1, "secret-a3");
    seedCustomer(2207, 2, "S11R-007", "租户二客户", 1, 1, "secret-t2");

    List<Map<String, Object>> fields =
        List.of(
            field("customer_no", "客户编号", "STRING"),
            field("customer_name", "客户名称", "STRING"),
            field("owner_id", "负责人", "NUMBER"),
            field("dept_id", "部门", "NUMBER"),
            field("remark", "备注", "STRING"));
    String sql =
        "SELECT c.customer_no AS customer_no, c.customer_name AS customer_name, c.owner_id AS owner_id,"
            + " c.dept_id AS dept_id, c.remark AS remark FROM crm_customer c WHERE c.deleted = 0 ORDER BY c.customer_no";
    String id = createDataset("S11 客户范围", sql, null, fields, null, null, 0);

    // no rules: everyone with execute permission sees all tenant-1 rows (6), tenant 2 excluded
    String noRules =
        okBody(perform(post("/report/datasets/{id}/test-run", id), adminToken, Map.of()));
    assertThat(numberAt(noRules, "$.data.rowCount")).isEqualTo(6);
    assertThat(JsonPath.<List<Map<String, Object>>>read(noRules, "$.data.rows[*].remark"))
        .isNotEmpty();

    List<Map<String, Object>> rules = new ArrayList<>();
    rules.add(rule("1", "ALL", null, null, List.of("remark")));
    rules.add(rule(roleA, "SELF", "c.owner_id", null, List.of("remark")));
    rules.add(rule(roleB, "DEPT", "c.dept_id", null, List.of()));
    String saved =
        okBody(perform(put("/report/datasets/{id}/rules", id), adminToken, Map.of("rules", rules)));
    assertThat(JsonPath.<List<?>>read(saved, "$.data")).hasSize(3);
    assertThat((String) JsonPath.read(saved, "$.data[1].roleName")).isEqualTo("S11 销售A");
    assertThat(JsonPath.<List<String>>read(saved, "$.data[1].hiddenColumns"))
        .containsExactly("remark");
    long auditRule =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'report' AND action = 'dataset-rules-save'",
            Long.class);
    assertThat(auditRule).isGreaterThanOrEqualTo(1);

    // admin role ALL + hidden remark: all 6 tenant-1 rows, remark column removed
    String adminRun =
        okBody(perform(post("/report/datasets/{id}/test-run", id), adminToken, Map.of()));
    assertThat(numberAt(adminRun, "$.data.rowCount")).isEqualTo(6);
    assertThat(JsonPath.<List<String>>read(adminRun, "$.data.columns[*].name"))
        .doesNotContain("remark");
    assertThat((Map<String, Object>) JsonPath.read(adminRun, "$.data.rows[0]"))
        .doesNotContainKey("remark");

    // SELF rule: owner = current user (3 rows), remark hidden
    String runA = okBody(perform(post("/report/datasets/{id}/test-run", id), tokenA, Map.of()));
    assertThat(numberAt(runA, "$.data.rowCount")).isEqualTo(3);
    assertThat(JsonPath.<List<String>>read(runA, "$.data.rows[*].customer_no"))
        .containsExactly("S11R-002", "S11R-003", "S11R-006");
    assertThat(JsonPath.<List<String>>read(runA, "$.data.columns[*].name"))
        .doesNotContain("remark");

    // DEPT rule: own department + descendant departments (2 rows), remark visible
    String runB = okBody(perform(post("/report/datasets/{id}/test-run", id), tokenB, Map.of()));
    assertThat(numberAt(runB, "$.data.rowCount")).isEqualTo(2);
    assertThat(JsonPath.<List<String>>read(runB, "$.data.rows[*].customer_no"))
        .containsExactly("S11R-004", "S11R-005");
    assertThat(JsonPath.<List<String>>read(runB, "$.data.columns[*].name")).contains("remark");

    // user whose roles match no rule is denied
    MvcResult denied = perform(post("/report/datasets/{id}/test-run", id), tokenC, Map.of());
    assertStandardError(denied, 403);
    assertThat(messageOf(denied)).contains("行级权限");

    // CUSTOM rule: expression with currentUserId + userDeptIds; hidden columns merge
    List<Map<String, Object>> customRules = new ArrayList<>();
    customRules.add(rule("1", "ALL", null, null, List.of()));
    customRules.add(
        rule(
            roleB,
            "CUSTOM",
            null,
            "c.owner_id = :currentUserId OR c.dept_id IN (:userDeptIds)",
            List.of("remark")));
    okBody(
        perform(put("/report/datasets/{id}/rules", id), adminToken, Map.of("rules", customRules)));
    String customRun =
        okBody(perform(post("/report/datasets/{id}/test-run", id), tokenB, Map.of()));
    assertThat(numberAt(customRun, "$.data.rowCount")).isEqualTo(2);
    assertThat(JsonPath.<List<String>>read(customRun, "$.data.columns[*].name"))
        .doesNotContain("remark");
    String adminNoHide =
        okBody(perform(post("/report/datasets/{id}/test-run", id), adminToken, Map.of()));
    assertThat(JsonPath.<List<String>>read(adminNoHide, "$.data.columns[*].name"))
        .contains("remark");

    // invalid rules are rejected without wiping the saved ones
    assertStandardError(
        perform(
            put("/report/datasets/{id}/rules", id),
            adminToken,
            Map.of("rules", List.of(rule("999999", "ALL", null, null, List.of())))),
        400);
    assertStandardError(
        perform(
            put("/report/datasets/{id}/rules", id),
            adminToken,
            Map.of("rules", List.of(rule(roleA, "SELF", null, null, List.of())))),
        400);
    assertStandardError(
        perform(
            put("/report/datasets/{id}/rules", id),
            adminToken,
            Map.of(
                "rules",
                List.of(rule(roleA, "CUSTOM", null, "1 = 1; DROP TABLE crm_customer", List.of())))),
        400);
    String stillSaved = okBody(perform(get("/report/datasets/{id}/rules", id), adminToken, null));
    assertThat(JsonPath.<List<?>>read(stillSaved, "$.data")).hasSize(2);

    // empty rule list restores the default (all rows allowed)
    okBody(perform(put("/report/datasets/{id}/rules", id), adminToken, Map.of("rules", List.of())));
    String resetRun = okBody(perform(post("/report/datasets/{id}/test-run", id), tokenC, Map.of()));
    assertThat(numberAt(resetRun, "$.data.rowCount")).isEqualTo(6);
  }

  // ------------------------------------------------------------------ 4 timeout / row limit

  @Test
  void timeoutAndRowLimitProtection() throws Exception {
    seedCustomersBulk(500, 2300);
    String heavySql =
        "SELECT COUNT(*) AS total FROM crm_customer a, crm_customer b, crm_customer c, crm_customer d";
    String heavyId = createDataset("S11 慢查询", heavySql, null, null, 1, 100, 0);
    long started = System.currentTimeMillis();
    MvcResult timeout =
        perform(post("/report/datasets/{id}/test-run", heavyId), adminToken, Map.of());
    long elapsed = System.currentTimeMillis() - started;
    assertStandardError(timeout, 400);
    assertThat(messageOf(timeout)).contains("超时");
    assertThat(elapsed).isLessThan(8000);

    String manyId =
        createDataset(
            "S11 行数上限",
            "SELECT c.customer_no AS customer_no, c.customer_name AS customer_name FROM crm_customer c ORDER BY c.customer_no",
            null,
            List.of(field("customer_no", "编号", "STRING")),
            10,
            3,
            0);
    String limited =
        okBody(perform(post("/report/datasets/{id}/test-run", manyId), adminToken, Map.of()));
    assertThat(numberAt(limited, "$.data.rowCount")).isEqualTo(3);
    assertThat(numberAt(limited, "$.data.maxRows")).isEqualTo(3);
    assertThat(JsonPath.<Boolean>read(limited, "$.data.truncated")).isTrue();
    assertThat(JsonPath.<List<Map<String, Object>>>read(limited, "$.data.rows")).hasSize(3);

    // limits are validated at save time
    assertStandardError(
        perform(
            post("/report/datasets"),
            adminToken,
            dataset(
                "S11 超时越界",
                "SELECT c.customer_no AS customer_no FROM crm_customer c",
                null,
                null,
                0,
                100,
                0)),
        400);
    assertStandardError(
        perform(
            post("/report/datasets"),
            adminToken,
            dataset(
                "S11 行上限越界",
                "SELECT c.customer_no AS customer_no FROM crm_customer c",
                null,
                null,
                5,
                99999,
                0)),
        400);
    assertStandardError(
        perform(
            post("/report/datasets"),
            adminToken,
            dataset(
                "S11 超时越界2",
                "SELECT c.customer_no AS customer_no FROM crm_customer c",
                null,
                null,
                61,
                100,
                0)),
        400);
  }

  // ------------------------------------------------------------------ 5 dashboard
  // design/preview/share

  @Test
  void dashboardDesignerPreviewPublishVisibilityShareAndCache() throws Exception {
    seedCustomer(2401, 1, "S11D-001", "看板客户甲", 1, 1, null);
    seedCustomer(2402, 1, "S11D-002", "看板客户乙", 1, 1, null);
    seedCustomer(2403, 1, "S11D-003", "看板客户丙", 2, 1, null);

    String detailId =
        createDataset(
            "S11 看板明细数据",
            "SELECT c.customer_no AS customer_no, c.customer_name AS customer_name, c.owner_id AS owner_id FROM crm_customer c WHERE c.deleted = 0 AND c.owner_id = :ownerId ORDER BY c.customer_no",
            List.of(param("ownerId", "负责人", "NUMBER", "1", false)),
            List.of(
                field("customer_no", "客户编号", "STRING"),
                field("customer_name", "客户名称", "STRING"),
                field("owner_id", "负责人", "NUMBER")),
            null,
            null,
            0);
    String aggId =
        createDataset(
            "S11 看板指标数据",
            "SELECT COUNT(*) AS total, SUM(c.owner_id) AS owner_sum FROM crm_customer c WHERE c.deleted = 0 AND c.owner_id = :ownerId",
            List.of(param("ownerId", "负责人", "NUMBER", "1", false)),
            List.of(field("total", "客户总数", "NUMBER"), field("owner_sum", "负责人合计", "NUMBER")),
            null,
            null,
            0);

    List<Map<String, Object>> widgets = new ArrayList<>();
    widgets.add(
        widgetBody(
            "客户数",
            "METRIC",
            aggId,
            0,
            0,
            3,
            2,
            Map.of("ownerId", "1"),
            Map.of("valueField", "total")));
    widgets.add(
        widgetBody(
            "客户趋势",
            "LINE",
            detailId,
            3,
            0,
            9,
            4,
            Map.of("ownerId", "1"),
            Map.of("xField", "customer_no", "yFields", List.of("owner_id"))));
    widgets.add(
        widgetBody(
            "负责人分布",
            "BAR",
            detailId,
            0,
            4,
            6,
            4,
            Map.of("ownerId", "1"),
            Map.of("xField", "customer_no", "yFields", List.of("owner_id"))));
    widgets.add(
        widgetBody(
            "客户占比",
            "PIE",
            detailId,
            6,
            4,
            6,
            4,
            Map.of("ownerId", "1"),
            Map.of("nameField", "customer_name", "valueField", "owner_id")));
    widgets.add(
        widgetBody("客户明细", "TABLE", detailId, 0, 8, 12, 4, Map.of("ownerId", "1"), Map.of()));

    Map<String, Object> dashboard =
        dashboardBody("S11 销售看板", "Stage 11 看板", 12, List.of(1L), 30, 0, widgets);
    String created = okBody(perform(post("/report/dashboards"), adminToken, dashboard));
    String id = JsonPath.read(created, "$.data.id");
    assertThat((String) JsonPath.read(created, "$.data.status")).isEqualTo("DRAFT");
    assertThat(JsonPath.<List<?>>read(created, "$.data.widgets")).hasSize(5);
    assertThat((String) JsonPath.read(created, "$.data.widgets[0].datasetName"))
        .isEqualTo("S11 看板指标数据");
    assertThat(JsonPath.<List<String>>read(created, "$.data.widgets[*].widgetType"))
        .containsExactly("METRIC", "LINE", "BAR", "PIE", "TABLE");

    String list =
        okBody(perform(get("/report/dashboards").param("keyword", "S11 销售看板"), adminToken, null));
    assertThat(numberAt(list, "$.data.total")).isEqualTo(1);
    assertThat(numberAt(list, "$.data.list[0].widgetCount")).isEqualTo(5);

    // designer ad-hoc preview of unsaved widgets
    String adhoc =
        okBody(
            perform(
                post("/report/dashboards/preview"),
                adminToken,
                Map.of(
                    "widgets",
                    List.of(
                        widgetBody(
                            "草稿指标",
                            "METRIC",
                            aggId,
                            0,
                            0,
                            3,
                            2,
                            Map.of("ownerId", "1"),
                            Map.of("valueField", "total"))),
                    "gridCols",
                    12,
                    "cacheSeconds",
                    0)));
    assertThat(JsonPath.<List<?>>read(adhoc, "$.data.results")).hasSize(1);
    assertThat(numberAt(adhoc, "$.data.results[0].data.rows[0].total")).isEqualTo(2);

    // saved designer preview: 5 results with data
    String preview = okBody(perform(post("/report/dashboards/{id}/preview", id), adminToken, null));
    assertThat(JsonPath.<List<?>>read(preview, "$.data.results")).hasSize(5);
    assertThat(numberAt(preview, "$.data.results[0].data.rows[0].total")).isEqualTo(2);
    assertThat((String) JsonPath.read(preview, "$.data.results[1].data.rows[0].customer_no"))
        .isEqualTo("S11D-001");
    assertThat((String) JsonPath.read(preview, "$.data.results[1].data.dataSource"))
        .isEqualTo("primary");
    assertThat(JsonPath.<Boolean>read(preview, "$.data.results[1].data.cached")).isFalse();
    for (Object result : JsonPath.<List<?>>read(preview, "$.data.results")) {
      @SuppressWarnings("unchecked")
      Map<String, Object> map = (Map<String, Object>) result;
      assertThat(map.get("error")).isNull();
    }

    // available list only shows published dashboards
    assertThat(
            JsonPath.<List<?>>read(
                okBody(perform(get("/report/dashboards/available"), adminToken, null)), "$.data"))
        .isEmpty();
    String published =
        okBody(perform(post("/report/dashboards/{id}/publish", id), adminToken, null));
    assertThat((String) JsonPath.read(published, "$.data.status")).isEqualTo("PUBLISHED");
    assertThat((String) JsonPath.read(published, "$.data.publishedAt")).isNotBlank();
    assertThat(
            JsonPath.<List<?>>read(
                okBody(perform(get("/report/dashboards/available"), adminToken, null)), "$.data"))
        .hasSize(1);
    long auditPublish =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'report' AND action = 'dashboard-publish'",
            Long.class);
    assertThat(auditPublish).isGreaterThanOrEqualTo(1);

    // copy to clipboard is client-side; server returns a share link path
    // viewer role with only rpt:dashboard:view cannot see the dashboard while visible roles = [1]
    String viewerRole =
        createRole("S11_VIEWER", "S11 看板浏览", "4", List.of(permId("rpt:dashboard:view")));
    String viewerUser =
        createUser("s11_viewer", "1", List.of(viewerRole), "s11_viewer@example.com");
    String viewerToken = loginAccess("s11_viewer", PASSWORD);
    assertThat(
            JsonPath.<List<?>>read(
                okBody(perform(get("/report/dashboards/available"), viewerToken, null)), "$.data"))
        .isEmpty();
    MvcResult viewerDenied = perform(post("/report/dashboards/{id}/view", id), viewerToken, null);
    assertStandardError(viewerDenied, 403);
    assertThat(messageOf(viewerDenied)).contains("无权查看");

    // add viewer role to visible roles (omit widgets to keep them)
    okBody(
        perform(
            put("/report/dashboards/{id}", id),
            adminToken,
            Map.of(
                "dashboardName",
                "S11 销售看板",
                "description",
                "Stage 11 看板",
                "gridCols",
                12,
                "visibleRoleIds",
                List.of("1", viewerRole),
                "refreshSeconds",
                30,
                "cacheSeconds",
                0)));
    assertThat(
            JsonPath.<List<?>>read(
                okBody(perform(get("/report/dashboards/available"), viewerToken, null)), "$.data"))
        .hasSize(1);
    String viewerView =
        okBody(perform(post("/report/dashboards/{id}/view", id), viewerToken, null));
    assertThat(JsonPath.<List<?>>read(viewerView, "$.data.results")).hasSize(5);
    assertThat(numberAt(viewerView, "$.data.results[0].data.rows[0].total")).isEqualTo(2);
    // viewer has no dataset execute permission, yet the dashboard preview works via internal query
    // path
    assertStandardError(
        perform(post("/report/datasets/{id}/test-run", detailId), viewerToken, Map.of()), 403);

    // cache: with cacheSeconds = 60 the 2nd identical preview is served from the short-lived cache
    okBody(
        perform(
            put("/report/dashboards/{id}", id),
            adminToken,
            Map.of(
                "dashboardName",
                "S11 销售看板",
                "gridCols",
                12,
                "visibleRoleIds",
                List.of("1"),
                "refreshSeconds",
                30,
                "cacheSeconds",
                60)));
    String firstCache =
        okBody(perform(post("/report/dashboards/{id}/preview", id), adminToken, null));
    assertThat(JsonPath.<Boolean>read(firstCache, "$.data.results[0].data.cached")).isFalse();
    String secondCache =
        okBody(perform(post("/report/dashboards/{id}/preview", id), adminToken, null));
    assertThat(JsonPath.<Boolean>read(secondCache, "$.data.results[0].data.cached")).isTrue();
    assertThat(numberAt(secondCache, "$.data.results[0].data.rows[0].total")).isEqualTo(2);
    assertThat(numberAt(secondCache, "$.data.results[0].data.rowCount")).isEqualTo(1);

    // share link bypasses role visibility (viewer is no longer in visible roles) but keeps
    // login+permission
    String share =
        okBody(
            perform(
                post("/report/dashboards/{id}/share", id),
                adminToken,
                Map.of("enabled", true, "regenerate", true)));
    String token = JsonPath.read(share, "$.data.shareToken");
    assertThat((String) JsonPath.read(share, "$.data.sharePath"))
        .contains("/report/dashboard/view?share=" + token);
    assertThat(JsonPath.<Boolean>read(share, "$.data.enabled")).isTrue();
    assertThat(
            JsonPath.<List<?>>read(
                okBody(perform(get("/report/dashboards/available"), viewerToken, null)), "$.data"))
        .isEmpty();
    String shared = okBody(perform(get("/report/share/{token}", token), viewerToken, null));
    assertThat(JsonPath.<List<?>>read(shared, "$.data.results")).hasSize(5);
    // disable => 404
    okBody(
        perform(
            post("/report/dashboards/{id}/share", id),
            adminToken,
            Map.of("enabled", false, "regenerate", false)));
    assertStandardError(perform(get("/report/share/{token}", token), viewerToken, null), 404);
    // re-enable with regenerate → new token; unpublish hides shared preview
    String share2 =
        okBody(
            perform(
                post("/report/dashboards/{id}/share", id),
                adminToken,
                Map.of("enabled", true, "regenerate", true)));
    String token2 = JsonPath.read(share2, "$.data.shareToken");
    assertThat(token2).isNotEqualTo(token);
    okBody(perform(post("/report/dashboards/{id}/unpublish", id), adminToken, null));
    assertStandardError(perform(get("/report/share/{token}", token2), viewerToken, null), 404);
    assertStandardError(perform(post("/report/dashboards/{id}/view", id), viewerToken, null), 403);
    okBody(perform(post("/report/dashboards/{id}/publish", id), adminToken, null));
    okBody(perform(get("/report/share/{token}", token2), viewerToken, null));

    // invalid widget definitions are rejected
    assertStandardError(
        perform(
            post("/report/dashboards"),
            adminToken,
            dashboardBody(
                "S11 非法看板",
                null,
                12,
                List.of(1L),
                0,
                0,
                List.of(widgetBody("坏", "BOGUS", detailId, 0, 0, 3, 3, Map.of(), Map.of())))),
        400);
    assertStandardError(
        perform(
            post("/report/dashboards"),
            adminToken,
            dashboardBody(
                "S11 越界看板",
                null,
                12,
                List.of(1L),
                0,
                0,
                List.of(widgetBody("越界", "LINE", detailId, 10, 0, 4, 3, Map.of(), Map.of())))),
        400);
    assertStandardError(
        perform(
            post("/report/dashboards"),
            adminToken,
            dashboardBody(
                "S11 未知数据集",
                null,
                12,
                List.of(1L),
                0,
                0,
                List.of(widgetBody("未知", "LINE", "987654321", 0, 0, 4, 3, Map.of(), Map.of())))),
        404);

    // no report permission at all -> 403 on management endpoints
    String noPermRole = createRole("S11_DP_NOPERM", "S11 无看板权限", "4", List.of());
    createUser("s11_dp_noperm", "1", List.of(noPermRole), "s11_dp_noperm@example.com");
    String noPermToken = loginAccess("s11_dp_noperm", PASSWORD);
    assertStandardError(perform(get("/report/dashboards"), noPermToken, null), 403);
    assertStandardError(
        perform(
            post("/report/dashboards"),
            noPermToken,
            dashboardBody("x", null, 12, List.of(), 0, 0, List.of())),
        403);

    // tenant ownership: moved dashboard is 404 for tenant 1
    jdbcTemplate.update(
        "UPDATE report_dashboard SET tenant_id = 2 WHERE id = ?", Long.parseLong(id));
    assertStandardError(perform(get("/report/dashboards/{id}", id), adminToken, null), 404);
    jdbcTemplate.update(
        "UPDATE report_dashboard SET tenant_id = 1 WHERE id = ?", Long.parseLong(id));

    // delete dashboard (widgets disappear)
    okBody(perform(delete("/report/dashboards/{id}", id), adminToken, null));
    assertStandardError(perform(get("/report/dashboards/{id}", id), adminToken, null), 404);
    Long widgetsLeft =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM report_widget WHERE dashboard_id = ? AND deleted = 0",
            Long.class,
            Long.parseLong(id));
    assertThat(widgetsLeft).isZero();
  }

  // ------------------------------------------------------------------ 6 subscription +
  // notification

  @Test
  void subscriptionRunNotifiesAndRecordsSnapshot() throws Exception {
    seedCustomer(2501, 1, "S11S-001", "订阅客户甲", 1, 1, null);
    seedCustomer(2502, 1, "S11S-002", "订阅客户乙", 1, 1, null);
    String datasetId =
        createDataset(
            "S11 订阅数据",
            "SELECT c.customer_no AS customer_no, c.customer_name AS customer_name FROM crm_customer c WHERE c.deleted = 0 AND c.owner_id = :ownerId ORDER BY c.customer_no",
            List.of(param("ownerId", "负责人", "NUMBER", "1", false)),
            List.of(
                field("customer_no", "客户编号", "STRING"), field("customer_name", "客户名称", "STRING")),
            null,
            null,
            0);
    String dashId =
        JsonPath.read(
            okBody(
                perform(
                    post("/report/dashboards"),
                    adminToken,
                    dashboardBody(
                        "S11 订阅看板",
                        "订阅测试",
                        12,
                        List.of(1L),
                        0,
                        0,
                        List.of(
                            widgetBody(
                                "订阅明细",
                                "TABLE",
                                datasetId,
                                0,
                                0,
                                12,
                                4,
                                Map.of("ownerId", "1"),
                                Map.of()))))),
            "$.data.id");
    okBody(perform(post("/report/dashboards/{id}/publish", dashId), adminToken, null));

    String recvRole = createRole("S11_RECV_ROLE", "S11 订阅接收角色", "4", List.of());
    String recv1 = createUser("s11_recv1", "1", List.of(), "s11_recv1@example.com");
    String recv2 = createUser("s11_recv2", "1", List.of(recvRole), "s11_recv2@example.com");

    List<Map<String, Object>> recipients =
        List.of(
            Map.of("type", "USER", "value", recv1),
            Map.of("type", "ROLE", "value", recvRole),
            Map.of("type", "EMAIL", "value", "s11_external@example.com"));
    Map<String, Object> payload =
        subscriptionBody(
            "S11 每日看板",
            "DASHBOARD",
            dashId,
            "*/5 * * * * *",
            recipients,
            List.of("SITE", "EMAIL"),
            null,
            true);
    String created = okBody(perform(post("/report/subscriptions"), adminToken, payload));
    String subId = JsonPath.read(created, "$.data.id");
    String jobId = JsonPath.read(created, "$.data.jobId");
    assertThat((String) JsonPath.read(created, "$.data.targetName")).isEqualTo("S11 订阅看板");
    assertThat((String) JsonPath.read(created, "$.data.nextRunAt")).isNotBlank();
    assertThat(JsonPath.<Boolean>read(created, "$.data.enabled")).isTrue();

    Map<String, Object> jobRow =
        jdbcTemplate.queryForMap(
            "SELECT invoke_target, job_group, cron_expression, status FROM sys_job WHERE id = ?",
            Long.parseLong(jobId));
    assertThat(jobRow.get("INVOKE_TARGET")).isEqualTo("report.subscription");
    assertThat(jobRow.get("JOB_GROUP")).isEqualTo("REPORT_SUBSCRIPTION");
    assertThat(jobRow.get("CRON_EXPRESSION")).isEqualTo("*/5 * * * * *");
    assertThat(((Number) jobRow.get("STATUS")).intValue()).isEqualTo(1);
    long auditSub =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'report' AND action = 'subscription-create'",
            Long.class);
    assertThat(auditSub).isGreaterThanOrEqualTo(1);

    String runBody =
        okBody(perform(post("/report/subscriptions/{id}/run", subId), adminToken, null));
    assertThat((String) JsonPath.read(runBody, "$.data.status")).isEqualTo("SUCCESS");
    assertThat(numberAt(runBody, "$.data.notifiedCount")).isEqualTo(3);
    assertThat(numberAt(runBody, "$.data.recipientCount")).isEqualTo(3);
    String snapshotId = JsonPath.read(runBody, "$.data.snapshotId");
    assertThat(snapshotId).isNotBlank();

    Map<String, Object> snapshot =
        jdbcTemplate.queryForMap(
            "SELECT trigger_type, status, recipient_count, notified_count, snapshot_json, summary FROM report_snapshot WHERE id = ?",
            Long.parseLong(snapshotId));
    assertThat(snapshot.get("TRIGGER_TYPE")).isEqualTo("MANUAL");
    assertThat(snapshot.get("STATUS")).isEqualTo("SUCCESS");
    assertThat(((Number) snapshot.get("RECIPIENT_COUNT")).intValue()).isEqualTo(3);
    assertThat(((Number) snapshot.get("NOTIFIED_COUNT")).intValue()).isEqualTo(3);
    String snapshotJson = String.valueOf(snapshot.get("SNAPSHOT_JSON"));
    assertThat(snapshotJson)
        .contains("\"widgets\"")
        .contains("S11 订阅看板")
        .contains("S11S-001")
        .contains("\"dataSource\":\"primary\"");

    // Stage 7 notification center: SITE rows for recv1 + recv2 (EMAIL channel is mock-log only)
    List<Map<String, Object>> notifications =
        jdbcTemplate.queryForList(
            "SELECT receiver_id, channel, title, content, link_url, notification_type, is_read FROM sys_notification WHERE title LIKE '报表订阅%' ORDER BY receiver_id");
    assertThat(notifications).hasSize(2);
    for (Map<String, Object> row : notifications) {
      assertThat(row.get("CHANNEL")).isEqualTo("SITE");
      assertThat(row.get("NOTIFICATION_TYPE")).isEqualTo("SYSTEM");
      assertThat(String.valueOf(row.get("CONTENT")))
          .contains("看板《S11 订阅看板》")
          .contains("/report/dashboard/view?id=" + dashId);
      assertThat(String.valueOf(row.get("LINK_URL")))
          .isEqualTo("/report/dashboard/view?id=" + dashId);
      assertThat(((Number) row.get("IS_READ")).intValue()).isZero();
    }
    assertThat(
            notifications.stream().map(n -> ((Number) n.get("RECEIVER_ID")).longValue()).toList())
        .containsExactlyInAnyOrder(Long.parseLong(recv1), Long.parseLong(recv2));

    // run history
    String runs = okBody(perform(get("/report/subscriptions/{id}/runs", subId), adminToken, null));
    assertThat(numberAt(runs, "$.data.total")).isEqualTo(1);
    assertThat((String) JsonPath.read(runs, "$.data.list[0].status")).isEqualTo("SUCCESS");
    assertThat((String) JsonPath.read(runs, "$.data.list[0].triggerType")).isEqualTo("MANUAL");
    assertThat(numberAt(runs, "$.data.list[0].notifiedCount")).isEqualTo(3);
    assertThat((String) JsonPath.read(runs, "$.data.list[0].summary")).contains("看板《S11 订阅看板》");

    // update: cron/status/recipients are synced to sys_job
    String updated =
        okBody(
            perform(
                put("/report/subscriptions/{id}", subId),
                adminToken,
                subscriptionBody(
                    "S11 每日看板 v2",
                    "DASHBOARD",
                    dashId,
                    "0 0 9 * * *",
                    List.of(Map.of("type", "USER", "value", recv1)),
                    List.of("SITE"),
                    null,
                    false)));
    assertThat(JsonPath.<Boolean>read(updated, "$.data.enabled")).isFalse();
    Object nextRunAt = JsonPath.read(updated, "$.data.nextRunAt");
    assertThat(nextRunAt).isNull();
    Map<String, Object> jobAfter =
        jdbcTemplate.queryForMap(
            "SELECT cron_expression, status, next_run_at FROM sys_job WHERE id = ?",
            Long.parseLong(jobId));
    assertThat(jobAfter.get("CRON_EXPRESSION")).isEqualTo("0 0 9 * * *");
    assertThat(((Number) jobAfter.get("STATUS")).intValue()).isZero();
    assertThat(jobAfter.get("NEXT_RUN_AT")).isNull();

    // dataset-target subscription with bound params
    Map<String, Object> dsSub =
        subscriptionBody(
            "S11 每日数据",
            "DATASET",
            datasetId,
            "0 0 9 * * *",
            List.of(Map.of("type", "USER", "value", recv1)),
            List.of("SITE"),
            Map.of("ownerId", "1"),
            true);
    String dsSubId =
        JsonPath.read(
            okBody(perform(post("/report/subscriptions"), adminToken, dsSub)), "$.data.id");
    String dsRun =
        okBody(perform(post("/report/subscriptions/{id}/run", dsSubId), adminToken, null));
    assertThat((String) JsonPath.read(dsRun, "$.data.status")).isEqualTo("SUCCESS");
    assertThat(numberAt(dsRun, "$.data.notifiedCount")).isEqualTo(1);
    String dsSnapshotJson =
        jdbcTemplate.queryForObject(
            "SELECT snapshot_json FROM report_snapshot WHERE id = ?",
            String.class,
            Long.parseLong(JsonPath.read(dsRun, "$.data.snapshotId")));
    assertThat(dsSnapshotJson)
        .contains("\"targetType\":\"DATASET\"")
        .contains("S11 订阅数据")
        .contains("S11S-002");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_notification WHERE title LIKE '报表订阅%'", Long.class))
        .isEqualTo(3);

    // validation errors
    assertStandardError(
        perform(
            post("/report/subscriptions"),
            adminToken,
            subscriptionBody(
                "S11 坏 cron",
                "DASHBOARD",
                dashId,
                "bad cron",
                List.of(Map.of("type", "USER", "value", recv1)),
                List.of("SITE"),
                null,
                true)),
        400);
    assertStandardError(
        perform(
            post("/report/subscriptions"),
            adminToken,
            subscriptionBody(
                "S11 坏目标",
                "BOGUS",
                dashId,
                "0 0 9 * * *",
                List.of(Map.of("type", "USER", "value", recv1)),
                List.of("SITE"),
                null,
                true)),
        400);
    assertStandardError(
        perform(
            post("/report/subscriptions"),
            adminToken,
            subscriptionBody(
                "S11 坏用户",
                "DASHBOARD",
                dashId,
                "0 0 9 * * *",
                List.of(Map.of("type", "USER", "value", "999999")),
                List.of("SITE"),
                null,
                true)),
        400);
    assertStandardError(
        perform(
            post("/report/subscriptions"),
            adminToken,
            subscriptionBody(
                "S11 坏邮箱",
                "DASHBOARD",
                dashId,
                "0 0 9 * * *",
                List.of(Map.of("type", "EMAIL", "value", "not-an-email")),
                List.of("SITE"),
                null,
                true)),
        400);
    assertStandardError(
        perform(
            post("/report/subscriptions"),
            adminToken,
            subscriptionBody(
                "S11 坏通道",
                "DASHBOARD",
                dashId,
                "0 0 9 * * *",
                List.of(Map.of("type", "USER", "value", recv1)),
                List.of("SMS"),
                null,
                true)),
        400);
    assertStandardError(
        perform(
            post("/report/subscriptions"),
            adminToken,
            subscriptionBody(
                "S11 无接收人",
                "DASHBOARD",
                dashId,
                "0 0 9 * * *",
                List.of(),
                List.of("SITE"),
                null,
                true)),
        400);

    // referenced dashboard cannot be deleted while a subscription points at it
    assertStandardError(perform(delete("/report/dashboards/{id}", dashId), adminToken, null), 400);
    // delete subscription 1 → sys_job removed; dashboard can now be deleted if no other
    // subscription references it
    okBody(perform(delete("/report/subscriptions/{id}", subId), adminToken, null));
    assertStandardError(perform(get("/report/subscriptions/{id}", subId), adminToken, null), 404);
    Long liveJobs =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_job WHERE id = ? AND deleted = 0",
            Long.class,
            Long.parseLong(jobId));
    assertThat(liveJobs).isZero();
    okBody(perform(delete("/report/subscriptions/{id}", dsSubId), adminToken, null));
    okBody(perform(delete("/report/dashboards/{id}", dashId), adminToken, null));
  }

  // ------------------------------------------------------------------ 7 export

  @Test
  void excelAndPdfExportsAreCorrect() throws Exception {
    seedCustomer(2601, 1, "S11X-001", "导出客户甲", 1, 1, null);
    seedCustomer(2602, 1, "S11X-002", "导出客户乙", 1, 1, null);
    seedCustomer(2603, 1, "S11X-003", "导出客户丙", 2, 1, null);
    String datasetId =
        createDataset(
            "S11 导出数据",
            "SELECT c.customer_no AS customer_no, c.customer_name AS customer_name, c.owner_id AS owner_id FROM crm_customer c WHERE c.deleted = 0 AND c.owner_id = :ownerId ORDER BY c.customer_no",
            List.of(param("ownerId", "负责人", "NUMBER", "1", false)),
            List.of(
                field("customer_no", "客户编号", "STRING"),
                field("customer_name", "客户名称", "STRING"),
                field("owner_id", "负责人", "NUMBER")),
            null,
            null,
            0);
    String aggId =
        createDataset(
            "S11 导出指标",
            "SELECT COUNT(*) AS total FROM crm_customer c WHERE c.deleted = 0 AND c.owner_id = :ownerId",
            List.of(param("ownerId", "负责人", "NUMBER", "1", false)),
            List.of(field("total", "客户总数", "NUMBER")),
            null,
            null,
            0);

    MvcResult excelResult =
        perform(
            post("/report/export/excel"),
            adminToken,
            Map.of(
                "targetType", "DATASET", "targetId", datasetId, "params", Map.of("ownerId", "1")));
    assertThat(excelResult.getResponse().getStatus()).isEqualTo(200);
    assertThat(excelResult.getResponse().getContentType()).contains("spreadsheetml");
    assertThat(excelResult.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
        .contains("dataset-" + datasetId + ".xlsx");
    byte[] xlsx = excelResult.getResponse().getContentAsByteArray();
    try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
      Sheet data = workbook.getSheet("data");
      assertThat(data).isNotNull();
      Row header = data.getRow(0);
      assertThat(header.getCell(0).getStringCellValue()).isEqualTo("客户编号");
      assertThat(header.getCell(1).getStringCellValue()).isEqualTo("客户名称");
      assertThat(header.getCell(2).getStringCellValue()).isEqualTo("负责人");
      assertThat(data.getLastRowNum()).isEqualTo(2);
      assertThat(data.getRow(1).getCell(0).getStringCellValue()).isEqualTo("S11X-001");
      assertThat(data.getRow(1).getCell(1).getStringCellValue()).isEqualTo("导出客户甲");
      assertThat(data.getRow(1).getCell(2).getNumericCellValue()).isEqualTo(1.0);
      Sheet meta = workbook.getSheet("meta");
      assertThat(meta).isNotNull();
      assertThat(metaCell(meta, "dataSource")).isEqualTo("primary");
      assertThat(metaCell(meta, "rowCount")).isEqualTo("2");
    }

    MvcResult pdfResult =
        perform(
            post("/report/export/pdf"),
            adminToken,
            Map.of(
                "targetType", "DATASET", "targetId", datasetId, "params", Map.of("ownerId", "1")));
    assertThat(pdfResult.getResponse().getStatus()).isEqualTo(200);
    assertThat(pdfResult.getResponse().getContentType()).isEqualTo("application/pdf");
    assertThat(pdfResult.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION)).contains(".pdf");
    String pdfText =
        new String(pdfResult.getResponse().getContentAsByteArray(), StandardCharsets.ISO_8859_1);
    assertThat(pdfText).startsWith("%PDF-1.4");
    assertThat(pdfText).endsWith("%%EOF\n");
    assertThat(pdfText)
        .contains("/Type /Page")
        .contains("/Filter /DCTDecode")
        .contains("/MediaBox [0 0 595 842]");
    assertThat(pdfResult.getResponse().getContentAsByteArray().length).isGreaterThan(10_000);

    // dashboard export: excel sheets per widget + meta; pdf valid
    String dashId =
        JsonPath.read(
            okBody(
                perform(
                    post("/report/dashboards"),
                    adminToken,
                    dashboardBody(
                        "S11 导出看板",
                        "导出测试",
                        12,
                        List.of(),
                        0,
                        0,
                        List.of(
                            widgetBody(
                                "客户总数",
                                "METRIC",
                                aggId,
                                0,
                                0,
                                3,
                                2,
                                Map.of("ownerId", "1"),
                                Map.of("valueField", "total")),
                            widgetBody(
                                "客户明细",
                                "TABLE",
                                datasetId,
                                0,
                                2,
                                12,
                                4,
                                Map.of("ownerId", "1"),
                                Map.of()))))),
            "$.data.id");
    okBody(perform(post("/report/dashboards/{id}/publish", dashId), adminToken, null));

    MvcResult dashExcel =
        perform(
            post("/report/export/excel"),
            adminToken,
            Map.of("targetType", "DASHBOARD", "targetId", dashId));
    assertThat(dashExcel.getResponse().getStatus()).isEqualTo(200);
    try (XSSFWorkbook workbook =
        new XSSFWorkbook(
            new ByteArrayInputStream(dashExcel.getResponse().getContentAsByteArray()))) {
      assertThat(workbook.getSheet("客户总数")).isNotNull();
      assertThat(workbook.getSheet("客户明细")).isNotNull();
      assertThat(workbook.getSheet("meta")).isNotNull();
      Sheet detail = workbook.getSheet("客户明细");
      boolean foundHeader = false;
      for (int r = 0; r <= detail.getLastRowNum(); r++) {
        Row row = detail.getRow(r);
        if (row != null
            && row.getCell(0) != null
            && "客户编号".equals(row.getCell(0).getStringCellValue())) {
          foundHeader = true;
          assertThat(row.getCell(1).getStringCellValue()).isEqualTo("客户名称");
          Row next = detail.getRow(r + 1);
          assertThat(next.getCell(0).getStringCellValue()).isEqualTo("S11X-001");
          break;
        }
      }
      assertThat(foundHeader).isTrue();
    }
    MvcResult dashPdf =
        perform(
            post("/report/export/pdf"),
            adminToken,
            Map.of("targetType", "DASHBOARD", "targetId", dashId));
    assertThat(dashPdf.getResponse().getStatus()).isEqualTo(200);
    String dashPdfText =
        new String(dashPdf.getResponse().getContentAsByteArray(), StandardCharsets.ISO_8859_1);
    assertThat(dashPdfText).startsWith("%PDF-1.4").contains("%%EOF");
    int pageCount = dashPdfText.split("/MediaBox", -1).length - 1;
    assertThat(pageCount).isGreaterThanOrEqualTo(1);

    // export permissions: excel-only role can export datasets but not PDF
    String exportRole =
        createRole("S11_EXPORT_ONLY", "S11 仅导出Excel", "4", List.of(permId("rpt:export:excel")));
    createUser("s11_export_only", "1", List.of(exportRole), "s11_export_only@example.com");
    String exportToken = loginAccess("s11_export_only", PASSWORD);
    MvcResult allowed =
        perform(
            post("/report/export/excel"),
            exportToken,
            Map.of("targetType", "DATASET", "targetId", datasetId));
    assertThat(allowed.getResponse().getStatus()).isEqualTo(200);
    assertStandardError(
        perform(
            post("/report/export/pdf"),
            exportToken,
            Map.of("targetType", "DATASET", "targetId", datasetId)),
        403);
    assertThat(
            perform(
                    post("/report/export/excel"),
                    exportToken,
                    Map.of("targetType", "DASHBOARD", "targetId", dashId))
                .getResponse()
                .getStatus())
        .isEqualTo(200);
  }

  // ------------------------------------------------------------------ 8 permissions / isolation

  @Test
  void permissionsAreEnforcedOnReportEndpoints() throws Exception {
    seedCustomer(2701, 1, "S11P-001", "权限客户", 1, 1, null);
    String datasetId =
        createDataset(
            "S11 权限数据",
            "SELECT c.customer_no AS customer_no FROM crm_customer c WHERE c.deleted = 0",
            null,
            List.of(field("customer_no", "编号", "STRING")),
            null,
            null,
            0);

    String noPermRole = createRole("S11_NOPERM", "S11 无权限", "4", List.of());
    createUser("s11_noperm", "1", List.of(noPermRole), "s11_noperm@example.com");
    String noPermToken = loginAccess("s11_noperm", PASSWORD);
    assertStandardError(perform(get("/report/datasets"), noPermToken, null), 403);
    assertStandardError(perform(get("/report/dashboards"), noPermToken, null), 403);
    assertStandardError(perform(get("/report/subscriptions"), noPermToken, null), 403);
    assertStandardError(perform(get("/report/options"), noPermToken, null), 403);
    assertStandardError(
        perform(post("/report/datasets/{id}/test-run", datasetId), noPermToken, Map.of()), 403);
    assertStandardError(
        perform(
            post("/report/export/excel"),
            noPermToken,
            Map.of("targetType", "DATASET", "targetId", datasetId)),
        403);

    String listRole =
        createRole("S11_LIST_ONLY", "S11 仅数据集查看", "4", List.of(permId("rpt:dataset:list")));
    createUser("s11_list_only", "1", List.of(listRole), "s11_list_only@example.com");
    String listToken = loginAccess("s11_list_only", PASSWORD);
    assertThat(perform(get("/report/datasets"), listToken, null).getResponse().getStatus())
        .isEqualTo(200);
    assertThat(
            perform(get("/report/datasets/{id}", datasetId), listToken, null)
                .getResponse()
                .getStatus())
        .isEqualTo(200);
    assertThat(perform(get("/report/options"), listToken, null).getResponse().getStatus())
        .isEqualTo(200);
    assertStandardError(
        perform(
            post("/report/datasets"),
            listToken,
            dataset(
                "S11 越权创建",
                "SELECT c.customer_no AS customer_no FROM crm_customer c",
                null,
                null,
                null,
                null,
                0)),
        403);
    assertStandardError(
        perform(post("/report/datasets/{id}/test-run", datasetId), listToken, Map.of()), 403);
    assertStandardError(
        perform(
            put("/report/datasets/{id}/rules", datasetId), listToken, Map.of("rules", List.of())),
        403);
    assertStandardError(perform(get("/report/dashboards"), listToken, null), 403);

    // tenant 2 dataset is invisible
    jdbcTemplate.update(
        "INSERT INTO report_dataset (id, tenant_id, dataset_name, sql_template, timeout_seconds, max_rows, cache_seconds, deleted, version) VALUES (990001, 2, 'S11 租户二数据集', 'SELECT c.customer_no AS customer_no FROM crm_customer c', 15, 100, 0, 0, 0)");
    assertStandardError(perform(get("/report/datasets/{id}", "990001"), adminToken, null), 404);
    String list = okBody(perform(get("/report/datasets").param("size", "100"), adminToken, null));
    assertThat(JsonPath.<List<String>>read(list, "$.data.list[*].datasetName"))
        .doesNotContain("S11 租户二数据集");

    // options expose the active datasource + selectors
    String options = okBody(perform(get("/report/options"), adminToken, null));
    assertThat((String) JsonPath.read(options, "$.data.dataSource.active")).isEqualTo("primary");
    assertThat(JsonPath.<Boolean>read(options, "$.data.dataSource.configured")).isFalse();
    assertThat(JsonPath.<List<?>>read(options, "$.data.roles")).isNotEmpty();
    assertThat(JsonPath.<List<?>>read(options, "$.data.users")).isNotEmpty();
    assertThat(JsonPath.<List<String>>read(options, "$.data.datasets[*].id")).contains(datasetId);

    // audit entries exist for dataset create / delete
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'report'", Long.class))
        .isGreaterThanOrEqualTo(1);
  }

  // ------------------------------------------------------------------ helpers

  private Map<String, Object> param(
      String name, String label, String type, String defaultValue, boolean required) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("name", name);
    map.put("label", label);
    map.put("type", type);
    map.put("defaultValue", defaultValue);
    map.put("required", required);
    return map;
  }

  private Map<String, Object> field(String name, String label, String type) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("name", name);
    map.put("label", label);
    map.put("type", type);
    return map;
  }

  private Map<String, Object> dataset(
      String name,
      String sql,
      List<Map<String, Object>> params,
      List<Map<String, Object>> fields,
      Integer timeoutSeconds,
      Integer maxRows,
      Integer cacheSeconds) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("datasetName", name);
    map.put("description", "Stage 11 test dataset");
    map.put("sqlTemplate", sql);
    map.put("params", params == null ? List.of() : params);
    map.put("fields", fields == null ? List.of() : fields);
    if (timeoutSeconds != null) map.put("timeoutSeconds", timeoutSeconds);
    if (maxRows != null) map.put("maxRows", maxRows);
    if (cacheSeconds != null) map.put("cacheSeconds", cacheSeconds);
    return map;
  }

  private String createDataset(
      String name,
      String sql,
      List<Map<String, Object>> params,
      List<Map<String, Object>> fields,
      Integer timeoutSeconds,
      Integer maxRows,
      Integer cacheSeconds)
      throws Exception {
    String body =
        okBody(
            perform(
                post("/report/datasets"),
                adminToken,
                dataset(name, sql, params, fields, timeoutSeconds, maxRows, cacheSeconds)));
    return JsonPath.read(body, "$.data.id");
  }

  private Map<String, Object> widgetBody(
      String title,
      String type,
      String datasetId,
      int x,
      int y,
      int w,
      int h,
      Map<String, Object> params,
      Map<String, Object> fieldMap) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("title", title);
    map.put("widgetType", type);
    map.put("datasetId", datasetId);
    map.put("params", params);
    map.put("fieldMap", fieldMap);
    map.put("options", Map.of());
    map.put("x", x);
    map.put("y", y);
    map.put("w", w);
    map.put("h", h);
    return map;
  }

  private Map<String, Object> dashboardBody(
      String name,
      String description,
      int gridCols,
      List<?> visibleRoleIds,
      Integer refreshSeconds,
      Integer cacheSeconds,
      List<Map<String, Object>> widgets) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("dashboardName", name);
    map.put("description", description);
    map.put("gridCols", gridCols);
    map.put("visibleRoleIds", visibleRoleIds);
    map.put("refreshSeconds", refreshSeconds);
    map.put("cacheSeconds", cacheSeconds);
    map.put("widgets", widgets);
    return map;
  }

  private Map<String, Object> rule(
      String roleId,
      String ruleType,
      String rowColumn,
      String filterExpr,
      List<String> hiddenColumns) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("roleId", roleId);
    map.put("ruleType", ruleType);
    if (rowColumn != null) map.put("rowColumn", rowColumn);
    if (filterExpr != null) map.put("filterExpr", filterExpr);
    map.put("hiddenColumns", hiddenColumns);
    return map;
  }

  private Map<String, Object> subscriptionBody(
      String name,
      String targetType,
      String targetId,
      String cron,
      List<Map<String, Object>> recipients,
      List<String> channels,
      Map<String, Object> params,
      Boolean enabled) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("subscriptionName", name);
    map.put("targetType", targetType);
    map.put("targetId", targetId);
    map.put("cronExpression", cron);
    map.put("recipients", recipients);
    map.put("channels", channels);
    if (params != null) map.put("params", params);
    map.put("enabled", enabled);
    return map;
  }

  private void rejectSql(String sql, String expectedMessagePart) throws Exception {
    MvcResult result =
        perform(
            post("/report/datasets"),
            adminToken,
            dataset("S11 非法 SQL", sql, null, null, null, null, 0));
    assertStandardError(result, 400);
    assertThat(messageOf(result)).as("SQL: " + sql).contains(expectedMessagePart);
  }

  private void seedCustomer(
      long id,
      long tenantId,
      String customerNo,
      String name,
      long ownerId,
      long deptId,
      String remark) {
    jdbcTemplate.update(
        "INSERT INTO crm_customer (id, tenant_id, customer_no, customer_name, owner_id, dept_id, status, remark) VALUES (?,?,?,?,?,?,1,?)",
        id,
        tenantId,
        customerNo,
        name,
        ownerId,
        deptId,
        remark);
  }

  private void seedCustomersBulk(int count, int startId) {
    List<Object[]> args = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      args.add(new Object[] {(long) (startId + i), "S11B-" + String.format("%05d", i), "批量客户" + i});
    }
    jdbcTemplate.batchUpdate(
        "INSERT INTO crm_customer (id, tenant_id, customer_no, customer_name, owner_id, dept_id, status) VALUES (?, 1, ?, ?, 1, 1, 1)",
        args);
  }

  private String metaCell(Sheet meta, String key) {
    for (int r = 0; r <= meta.getLastRowNum(); r++) {
      Row row = meta.getRow(r);
      if (row != null
          && row.getCell(0) != null
          && key.equals(row.getCell(0).getStringCellValue())) {
        return row.getCell(1) == null ? null : new DataFormatter().formatCellValue(row.getCell(1));
      }
    }
    return null;
  }

  private long permId(String code) {
    Long id =
        jdbcTemplate.queryForObject(
            "SELECT id FROM sys_permission WHERE permission_code = ?", Long.class, code);
    assertThat(id).as("permission " + code).isNotNull();
    return id;
  }

  private String createDept(String name, String parentId) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("parentId", parentId);
    payload.put("deptName", name);
    payload.put("sortNo", 10);
    payload.put("status", 1);
    String body = okBody(perform(post("/system/depts"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private String createRole(String code, String name, String dataScope, List<Long> permissionIds)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
    if (dataScope != null) payload.put("dataScope", dataScope);
    String body = okBody(perform(post("/system/roles"), adminToken, payload));
    String id = JsonPath.read(body, "$.data.id");
    if (!permissionIds.isEmpty()) {
      okBody(
          perform(
              put("/system/roles/{id}/permissions", id),
              adminToken,
              Map.of("permissionIds", permissionIds)));
    }
    return id;
  }

  private String createUser(String username, Object deptId, List<String> roleIds, String email)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", PASSWORD);
    payload.put("nickname", username);
    payload.put("deptId", deptId);
    payload.put("email", email);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private String loginAccess(String username, String password) throws Exception {
    String uuid = UUID.randomUUID().toString();
    authStore.storeCaptcha(uuid, "AB12", Duration.ofMinutes(2));
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", password);
    payload.put("uuid", uuid);
    payload.put("code", "ab12");
    MvcResult result = perform(post("/auth/login"), null, payload);
    if (result.getResponse().getStatus() != 200) {
      throw new AssertionError(
          "login failed: "
              + result.getResponse().getStatus()
              + " "
              + result.getResponse().getContentAsString());
    }
    return JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
  }

  private MvcResult perform(
      AbstractMockHttpServletRequestBuilder<?> builder, String accessToken, Object payload)
      throws Exception {
    if (accessToken != null) {
      builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
    if (payload != null) {
      builder
          .contentType(MediaType.APPLICATION_JSON)
          .content(jsonMapper.writeValueAsString(payload));
    }
    return mockMvc.perform(builder).andReturn();
  }

  private String okBody(MvcResult result) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(200);
    String raw = result.getResponse().getContentAsString();
    @SuppressWarnings("unchecked")
    Map<String, Object> body = jsonMapper.readValue(raw, Map.class);
    assertThat(body.get("code")).isEqualTo(0);
    return raw;
  }

  private void assertStandardError(MvcResult result, int expectedStatus) throws Exception {
    assertThat(result.getResponse().getStatus())
        .as(result.getResponse().getContentAsString())
        .isEqualTo(expectedStatus);
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    assertThat(body).containsKeys("code", "message", "data", "traceId");
  }

  private String messageOf(MvcResult result) throws Exception {
    @SuppressWarnings("unchecked")
    Map<String, Object> body =
        jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    return String.valueOf(body.get("message"));
  }

  private long numberAt(String body, String path) {
    Object value = JsonPath.read(body, path);
    if (value == null) return 0;
    if (value instanceof BigDecimal decimal) return decimal.longValue();
    return ((Number) value).longValue();
  }

  // ------------------------------------------------------------------ cleanup

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM report_snapshot");
    jdbcTemplate.update("DELETE FROM report_subscription");
    jdbcTemplate.update("DELETE FROM report_widget");
    jdbcTemplate.update("DELETE FROM report_dashboard");
    jdbcTemplate.update("DELETE FROM report_access_rule");
    jdbcTemplate.update("DELETE FROM report_dataset");
    jdbcTemplate.update("DELETE FROM sys_notification WHERE title LIKE '报表订阅%'");
    jdbcTemplate.update(
        "DELETE FROM sys_job_log WHERE job_id IN (SELECT id FROM sys_job WHERE job_group = 'REPORT_SUBSCRIPTION')");
    jdbcTemplate.update("DELETE FROM sys_job WHERE job_group = 'REPORT_SUBSCRIPTION'");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's11_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's11_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S11_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S11_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_dept WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S11_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S11_%'");
    jdbcTemplate.update("DELETE FROM sys_dept WHERE dept_name LIKE 'S11 %'");
    jdbcTemplate.update("DELETE FROM crm_customer");
    jdbcTemplate.update("DELETE FROM sys_audit_log WHERE module = 'report'");
  }
}
