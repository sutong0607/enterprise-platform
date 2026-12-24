package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.crm.service.CrmAsyncJobService;
import com.enterprise.platform.crm.service.CrmExcelSupport;
import com.enterprise.platform.iam.store.AuthStore;
import com.enterprise.platform.iam.store.InMemoryAuthStore;
import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 10 CRM integration tests (H2 + real MockMvc + Spring transactions + async jobs).
 *
 * <p>Covers customers CRUD/advanced filters/audit/tenant isolation; @DataScope differences on
 * customer and opportunity lists; assignment/transfer history and batch ops; contacts + follow-up
 * timeline side effects; opportunity board + stage transitions; async import/export progress, error
 * details and permissions; workflow/form approval linkage.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage10CrmIntegrationTests {

  private static final String PASSWORD = "Stage10@123";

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

  // ------------------------------------------------------------------ 1 CRUD/filters/audit

  @Test
  void customerCrudAdvancedFiltersAuditAndTenantIsolation() throws Exception {
    long auditBefore =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'crm' AND action = 'customer-create'",
            Long.class);

    String c1 =
        createCustomer(
            adminToken,
            customer(
                "S10 客户甲",
                "customerNo",
                "S10-C-001",
                "customerLevel",
                "A",
                "customerSource",
                "WEB",
                "industry",
                "软件",
                "status",
                1,
                "ownerId",
                1,
                "phone",
                "13800000001",
                "email",
                "alpha@example.com",
                "remark",
                "重点"));
    String c2 =
        createCustomer(
            adminToken,
            customer(
                "S10 客户乙",
                "customerNo",
                "S10-C-002",
                "customerLevel",
                "B",
                "customerSource",
                "REFERRAL",
                "industry",
                "硬件",
                "status",
                1,
                "ownerId",
                1));
    String c3 =
        createCustomer(
            adminToken,
            customer(
                "S10 客户丙",
                "customerNo",
                "S10-C-003",
                "customerLevel",
                "C",
                "customerSource",
                "WEB",
                "industry",
                "软件",
                "status",
                0,
                "ownerId",
                1));

    // duplicate customer_no (unique index covers whole table incl. deleted rows)
    MvcResult dup =
        perform(
            post("/crm/customers"), adminToken, customer("S10 重复编号", "customerNo", "S10-C-001"));
    assertStandardError(dup, 400);
    assertThat(messageOf(dup)).contains("客户编号已存在");

    MvcResult badLevel =
        perform(post("/crm/customers"), adminToken, customer("S10 非法级别", "customerLevel", "Z"));
    assertStandardError(badLevel, 400);
    assertThat(messageOf(badLevel)).contains("客户级别不合法");

    // filters
    assertThat(totalCustomers("keyword=客户甲")).isEqualTo(1);
    assertThat(totalCustomers("customerLevel=A")).isEqualTo(1);
    assertThat(totalCustomers("customerSource=WEB")).isEqualTo(2);
    assertThat(totalCustomers("status=1")).isEqualTo(2);
    assertThat(totalCustomers("industry=软")).isEqualTo(2);
    assertThat(totalCustomers("ownerId=1&customerLevel=B&keyword=客户甲")).isZero();
    assertThat(totalCustomers("keyword=客户&customerLevel=A&customerSource=WEB&status=1"))
        .isEqualTo(1);
    assertThat(totalCustomers("createdStart=2020-01-01&createdEnd=2099-12-31")).isEqualTo(3);
    assertThat(totalCustomers("createdEnd=2000-01-01")).isZero();

    // sorting + paging (customerName asc)
    String sorted =
        okBody(
            perform(
                get("/crm/customers")
                    .param("sortBy", "customerName")
                    .param("sortOrder", "asc")
                    .param("page", "1")
                    .param("size", "2")
                    .param("keyword", "S10 客户"),
                adminToken,
                null));
    assertThat(numberAt(sorted, "$.data.total")).isEqualTo(3);
    assertThat(JsonPath.<List<String>>read(sorted, "$.data.list[*].customerName")).hasSize(2);
    assertThat(numberAt(sorted, "$.data.page")).isEqualTo(1);
    assertThat(numberAt(sorted, "$.data.size")).isEqualTo(2);
    String sortedPage2 =
        okBody(
            perform(
                get("/crm/customers")
                    .param("sortBy", "customerName")
                    .param("sortOrder", "asc")
                    .param("page", "2")
                    .param("size", "2")
                    .param("keyword", "S10 客户"),
                adminToken,
                null));
    assertThat(JsonPath.<List<String>>read(sortedPage2, "$.data.list[*].customerName")).hasSize(1);

    MvcResult badSort =
        perform(get("/crm/customers").param("sortBy", "evil_column"), adminToken, null);
    assertStandardError(badSort, 400);
    assertThat(messageOf(badSort)).contains("不支持的排序字段");
    MvcResult badTime =
        perform(get("/crm/customers").param("createdStart", "not-a-time"), adminToken, null);
    assertStandardError(badTime, 400);
    assertThat(messageOf(badTime)).contains("时间格式");

    // detail enrichment
    String detail = okBody(perform(get("/crm/customers/{id}", c1), adminToken, null));
    assertThat((String) JsonPath.read(detail, "$.data.customer.ownerName")).isEqualTo("超级管理员");
    assertThat((String) JsonPath.read(detail, "$.data.customer.deptName")).isEqualTo("总部");
    assertThat((String) JsonPath.read(detail, "$.data.customer.customerLevel")).isEqualTo("A");
    assertThat(JsonPath.<List<?>>read(detail, "$.data.contacts")).isEmpty();
    assertThat(JsonPath.<List<?>>read(detail, "$.data.transfers")).isEmpty();

    // update (owner/dept must go through assign/transfer)
    Map<String, Object> changed =
        customer(
            "S10 客户乙改",
            "customerNo",
            "S10-C-002",
            "customerLevel",
            "A",
            "customerSource",
            "REFERRAL",
            "industry",
            "硬件",
            "status",
            1,
            "ownerId",
            1,
            "deptId",
            1);
    String updated = okBody(perform(put("/crm/customers/{id}", c2), adminToken, changed));
    assertThat((String) JsonPath.read(updated, "$.data.customerName")).isEqualTo("S10 客户乙改");
    assertThat((String) JsonPath.read(updated, "$.data.customerLevel")).isEqualTo("A");
    Map<String, Object> illegalOwner = customer("S10 客户乙改");
    illegalOwner.put("ownerId", 2);
    MvcResult ownerChange = perform(put("/crm/customers/{id}", c2), adminToken, illegalOwner);
    assertStandardError(ownerChange, 400);
    assertThat(messageOf(ownerChange)).contains("负责人变更请使用");

    // delete -> 404 + list shrinks
    okBody(perform(delete("/crm/customers/{id}", c3), adminToken, null));
    assertStandardError(perform(get("/crm/customers/{id}", c3), adminToken, null), 404);
    assertThat(totalCustomers("")).isEqualTo(2);

    // cross-tenant row is invisible and 404 by id
    long crossId = 910000000000150010L;
    jdbcTemplate.update(
        "INSERT INTO crm_customer (id, tenant_id, customer_no, customer_name, customer_type,"
            + " owner_id, dept_id, status, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
        crossId,
        2,
        "T2-S10-CROSS",
        "S10 跨租户客户",
        1,
        100L,
        100L,
        1,
        999L,
        999L);
    assertThat(totalCustomers("")).isEqualTo(2);
    assertStandardError(perform(get("/crm/customers/{id}", crossId), adminToken, null), 404);
    jdbcTemplate.update("DELETE FROM crm_customer WHERE id = ?", crossId);

    // async audit records: module=crm actions recorded
    awaitCount(
        "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'crm' AND action = 'customer-create'",
        auditBefore + 3,
        8000);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'crm' AND action = 'customer-update'",
                Long.class))
        .isGreaterThanOrEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE module = 'crm' AND action = 'customer-delete'",
                Long.class))
        .isGreaterThanOrEqualTo(1);
  }

  // ------------------------------------------------------------------ 2 data scope

  @Test
  void dataScopeDiffersForCustomerAndOpportunityLists() throws Exception {
    String deptA = createDept("S10 销售一部");
    String deptB = createDept("S10 销售二部");
    List<Long> crmPerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE module = 'crm' AND deleted = 0 ORDER BY id",
            Long.class);
    String selfRole = createRole("S10_SELF", "S10 本人", "4", crmPerms);
    String deptRole = createRole("S10_DEPT", "S10 本部门", "2", crmPerms);
    String ownerA = createUser("s10_owner_a", deptA, List.of());
    String ownerB = createUser("s10_owner_b", deptB, List.of());
    String selfA = createUser("s10_self_a", deptA, List.of(Long.parseLong(selfRole)));
    String deptUser = createUser("s10_dept_a", deptA, List.of(Long.parseLong(deptRole)));
    String deptToken = loginAccess("s10_dept_a", PASSWORD);
    String selfToken = loginAccess("s10_self_a", PASSWORD);

    String adminC1 =
        createCustomer(adminToken, customer("S10 范围甲", "ownerId", ownerA, "customerLevel", "A"));
    String adminC2 =
        createCustomer(adminToken, customer("S10 范围乙", "ownerId", ownerB, "customerLevel", "A"));
    String adminO1 = createOpportunity(adminToken, adminC1, "S10 范围商机甲", ownerA, "10000");
    String adminO2 = createOpportunity(adminToken, adminC2, "S10 范围商机乙", ownerB, "20000");

    // admin (ALL scope) sees everything
    assertThat(listTotal(adminToken, "/crm/customers", "keyword=S10 范围")).isEqualTo(2);
    assertThat(listTotal(adminToken, "/crm/opportunities", "keyword=S10 范围商机")).isEqualTo(2);

    // DEPT scope: only dept A rows
    assertThat(listTotal(deptToken, "/crm/customers", "keyword=S10 范围")).isEqualTo(1);
    String deptCustomers = listBody(deptToken, "/crm/customers", "keyword=S10 范围");
    assertThat((String) JsonPath.read(deptCustomers, "$.data.list[0].customerName"))
        .isEqualTo("S10 范围甲");
    assertThat(listTotal(deptToken, "/crm/opportunities", "keyword=S10 范围商机")).isEqualTo(1);
    String deptOpps = listBody(deptToken, "/crm/opportunities", "keyword=S10 范围商机");
    assertThat((String) JsonPath.read(deptOpps, "$.data.list[0].opportunityName"))
        .isEqualTo("S10 范围商机甲");
    assertStandardError(perform(get("/crm/customers/{id}", adminC2), deptToken, null), 404);
    assertStandardError(perform(get("/crm/opportunities/{id}", adminO2), deptToken, null), 404);

    // SELF scope: sees only rows they created; cannot touch admin's rows
    String ownCustomer = createCustomer(selfToken, customer("S10 本人客户", "customerLevel", "B"));
    String ownOpp = createOpportunity(selfToken, ownCustomer, "S10 本人商机", null, "5000");
    assertThat(listTotal(selfToken, "/crm/customers", "keyword=S10")).isEqualTo(1);
    assertThat(listTotal(selfToken, "/crm/opportunities", "keyword=S10")).isEqualTo(1);
    assertStandardError(perform(get("/crm/customers/{id}", adminC1), selfToken, null), 404);
    assertStandardError(perform(get("/crm/opportunities/{id}", adminO1), selfToken, null), 404);
    assertStandardError(
        perform(
            post("/crm/opportunities"), selfToken, opportunity(adminC1, "S10 越权商机", "1000", null)),
        404);

    // cross-tenant visibility for CRM list
    long crossId = 910000000000150020L;
    jdbcTemplate.update(
        "INSERT INTO crm_customer (id, tenant_id, customer_no, customer_name, customer_type,"
            + " owner_id, dept_id, status, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
        crossId,
        2,
        "T2-S10-SCOPE",
        "S10 跨租户范围",
        1,
        100L,
        100L,
        1,
        999L,
        999L);
    assertThat(listTotal(adminToken, "/crm/customers", "keyword=S10 范围")).isEqualTo(2);
    assertStandardError(perform(get("/crm/customers/{id}", crossId), adminToken, null), 404);
    jdbcTemplate.update("DELETE FROM crm_customer WHERE id = ?", crossId);

    // user without any CRM permission gets 403
    String noPermRole = createRole("S10_NOPERM", "S10 无权限", "1", List.of());
    createUser("s10_noperm", deptA, List.of(Long.parseLong(noPermRole)));
    String noPermToken = loginAccess("s10_noperm", PASSWORD);
    assertStandardError(perform(get("/crm/customers"), noPermToken, null), 403);
    assertStandardError(perform(post("/crm/customers"), noPermToken, customer("S10 无权限")), 403);
    assertThat(ownOpp).isNotBlank();
    assertThat(ownerB).isNotBlank();
  }

  // ------------------------------------------------------------------ 3 assign / transfer / batch

  @Test
  void assignmentTransferHistoryAndBatchOperations() throws Exception {
    String deptA = createDept("S10 分配一部");
    String deptB = createDept("S10 分配二部");
    String ownerA = createUser("s10_assign_a", deptA, List.of());
    String ownerB = createUser("s10_assign_b", deptB, List.of());

    String c1 = createCustomer(adminToken, customer("S10 分配客户", "ownerId", ownerA));
    String opp = createOpportunity(adminToken, c1, "S10 分配商机", ownerA, "30000");

    String assigned =
        okBody(
            perform(
                post("/crm/customers/{id}/assign", c1),
                adminToken,
                Map.of("ownerId", ownerB, "reason", "轮岗分配")));
    assertThat((String) JsonPath.read(assigned, "$.data.ownerId")).isEqualTo(ownerB);
    assertThat((String) JsonPath.read(assigned, "$.data.deptId")).isEqualTo(deptB);
    String oppAfter = okBody(perform(get("/crm/opportunities/{id}", opp), adminToken, null));
    assertThat((String) JsonPath.read(oppAfter, "$.data.opportunity.ownerId")).isEqualTo(ownerB);
    assertThat((String) JsonPath.read(oppAfter, "$.data.opportunity.deptId")).isEqualTo(deptB);

    String transferred =
        okBody(
            perform(
                post("/crm/customers/{id}/transfer", c1),
                adminToken,
                Map.of("ownerId", ownerA, "deptId", deptB, "reason", "跨部门转移")));
    assertThat((String) JsonPath.read(transferred, "$.data.ownerId")).isEqualTo(ownerA);
    assertThat((String) JsonPath.read(transferred, "$.data.deptId")).isEqualTo(deptB);

    String history = okBody(perform(get("/crm/customers/{id}/transfers", c1), adminToken, null));
    List<Map<String, Object>> transfers = JsonPath.read(history, "$.data");
    assertThat(transfers).hasSize(2);
    assertThat((String) transfers.get(0).get("transferType")).isEqualTo("TRANSFER");
    assertThat((String) transfers.get(0).get("reason")).isEqualTo("跨部门转移");
    assertThat((String) transfers.get(0).get("fromDeptId")).isEqualTo(deptB);
    assertThat((String) transfers.get(0).get("toDeptId")).isEqualTo(deptB);
    assertThat((String) transfers.get(0).get("toOwnerName")).isEqualTo("s10_assign_a");
    assertThat((String) transfers.get(1).get("transferType")).isEqualTo("ASSIGN");
    assertThat((String) transfers.get(1).get("fromOwnerId")).isEqualTo(ownerA);
    assertThat((String) transfers.get(1).get("toOwnerId")).isEqualTo(ownerB);

    // batch assign + batch delete
    String c2 = createCustomer(adminToken, customer("S10 批量客户一", "ownerId", ownerA));
    String c3 = createCustomer(adminToken, customer("S10 批量客户二", "ownerId", ownerA));
    Map<String, Object> batch = new LinkedHashMap<>();
    batch.put("ids", List.of(c2, c3));
    batch.put("ownerId", ownerB);
    batch.put("reason", "批量分配");
    String batchResult = okBody(perform(post("/crm/customers/batch-assign"), adminToken, batch));
    assertThat(numberAt(batchResult, "$.data.successCount")).isEqualTo(2);
    assertThat(JsonPath.<List<?>>read(batchResult, "$.data.failures")).isEmpty();
    String c2After = okBody(perform(get("/crm/customers/{id}", c2), adminToken, null));
    assertThat((String) JsonPath.read(c2After, "$.data.customer.ownerId")).isEqualTo(ownerB);

    String batchDelete =
        okBody(
            perform(
                post("/crm/customers/batch-delete"),
                adminToken,
                Map.of("ids", List.of(c2, c3, "999999999999"))));
    assertThat(numberAt(batchDelete, "$.data.successCount")).isEqualTo(2);
    assertThat(JsonPath.<List<Map<String, Object>>>read(batchDelete, "$.data.failures")).hasSize(1);
    assertThat(totalCustomers("keyword=S10 批量客户")).isZero();

    // validation + permissions
    MvcResult badOwner =
        perform(post("/crm/customers/{id}/assign", c1), adminToken, Map.of("ownerId", "999999999"));
    assertStandardError(badOwner, 400);
    assertThat(messageOf(badOwner)).contains("负责人不存在或未启用");

    List<Long> readPerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code = 'crm:customer:list'",
            Long.class);
    String readRole = createRole("S10_CUST_READ", "S10 客户只读", "1", readPerms);
    createUser("s10_cust_read", deptA, List.of(Long.parseLong(readRole)));
    String readToken = loginAccess("s10_cust_read", PASSWORD);
    assertThat(listTotal(readToken, "/crm/customers", "keyword=S10 分配")).isEqualTo(1);
    assertStandardError(
        perform(post("/crm/customers/{id}/assign", c1), readToken, Map.of("ownerId", ownerB)), 403);
    assertStandardError(
        perform(post("/crm/customers/batch-delete"), readToken, Map.of("ids", List.of(c1))), 403);
  }

  // ------------------------------------------------------------------ 4 contacts + timeline

  @Test
  void contactsFollowUpTimelineAndSideEffects() throws Exception {
    String c1 = createCustomer(adminToken, customer("S10 跟进客户"));
    String cOther = createCustomer(adminToken, customer("S10 其他客户"));

    Map<String, Object> contact1 =
        contact(c1, "张三", "1", "13800001111", "zhang@example.com", 1, "采购经理");
    String cid1 =
        readString(okBody(perform(post("/crm/contacts"), adminToken, contact1)), "$.data.id");
    Map<String, Object> contact2 =
        contact(c1, "李四", "0", "13800002222", "li@example.com", 1, "技术总监");
    String cid2 =
        readString(okBody(perform(post("/crm/contacts"), adminToken, contact2)), "$.data.id");
    // only one primary per customer
    String contacts =
        okBody(perform(get("/crm/contacts").param("customerId", c1), adminToken, null));
    List<Map<String, Object>> contactList = JsonPath.read(contacts, "$.data.list");
    assertThat(contactList).hasSize(2);
    assertThat(contactList.get(0).get("contactName")).isEqualTo("李四");
    assertThat(contactList.get(0).get("isPrimary")).isEqualTo(1);
    assertThat(contactList.get(1).get("isPrimary")).isEqualTo(0);

    okBody(perform(put("/crm/contacts/{id}", cid1), adminToken, contact1));
    contacts = okBody(perform(get("/crm/contacts").param("customerId", c1), adminToken, null));
    contactList = JsonPath.read(contacts, "$.data.list");
    assertThat(contactList.get(0).get("contactName")).isEqualTo("张三");
    assertThat(contactList.get(1).get("isPrimary")).isEqualTo(0);

    MvcResult switchCustomer =
        perform(
            put("/crm/contacts/{id}", cid1),
            adminToken,
            contact(cOther, "张三", "1", null, null, 0, null));
    assertStandardError(switchCustomer, 400);
    assertThat(messageOf(switchCustomer)).contains("不可切换到其他客户");

    // follow-ups + timeline (newest first)
    Map<String, Object> f1 = followUp(c1, "S10 F1 电话沟通", cid1, null, "2027-01-01 10:00:00");
    String fid1 = readString(okBody(perform(post("/crm/followups"), adminToken, f1)), "$.data.id");
    String fid2 =
        readString(
            okBody(
                perform(
                    post("/crm/followups"),
                    adminToken,
                    followUp(c1, "S10 F2 邮件沟通", null, null, null))),
            "$.data.id");
    String fid3 =
        readString(
            okBody(
                perform(
                    post("/crm/followups"),
                    adminToken,
                    followUp(c1, "S10 F3 上门拜访", null, null, null))),
            "$.data.id");
    assertThat(fid1).isNotBlank();
    assertThat(fid2).isNotBlank();
    assertThat(fid3).isNotBlank();

    String timeline =
        okBody(
            perform(
                get("/crm/followups/timeline")
                    .param("customerId", c1)
                    .param("page", "1")
                    .param("size", "2"),
                adminToken,
                null));
    assertThat(numberAt(timeline, "$.data.total")).isEqualTo(3);
    List<String> contents = JsonPath.read(timeline, "$.data.list[*].content");
    assertThat(contents).containsExactly("S10 F3 上门拜访", "S10 F2 邮件沟通");
    assertThat((String) JsonPath.read(timeline, "$.data.list[0].customerName"))
        .isEqualTo("S10 跟进客户");
    assertThat((String) JsonPath.read(timeline, "$.data.list[0].followUserName"))
        .isEqualTo("超级管理员");

    String filtered =
        okBody(
            perform(
                get("/crm/followups").param("customerId", c1).param("keyword", "F2"),
                adminToken,
                null));
    assertThat(numberAt(filtered, "$.data.total")).isEqualTo(1);

    String customerDetail = okBody(perform(get("/crm/customers/{id}", c1), adminToken, null));
    assertThat((Object) JsonPath.read(customerDetail, "$.data.customer.lastContactAt")).isNotNull();
    assertThat(JsonPath.<List<?>>read(customerDetail, "$.data.followUps")).hasSize(3);
    assertThat((String) JsonPath.read(customerDetail, "$.data.followUps[0].content"))
        .isEqualTo("S10 F3 上门拜访");

    // follow-up with opportunity updates next_follow_at
    String opp = createOpportunity(adminToken, c1, "S10 跟进商机", null, "12000");
    okBody(
        perform(
            post("/crm/followups"),
            adminToken,
            followUp(c1, "S10 F4 商机跟进", null, opp, "2027-03-01 09:30:00")));
    String oppDetail = okBody(perform(get("/crm/opportunities/{id}", opp), adminToken, null));
    assertThat((String) JsonPath.read(oppDetail, "$.data.opportunity.nextFollowAt"))
        .startsWith("2027-03-01 09:30:00");

    // validation: contact of another customer, blank content, bad follow type
    MvcResult wrongContact =
        perform(
            post("/crm/followups"), adminToken, followUp(c1, "S10 bad contact", "1", null, null));
    assertStandardError(wrongContact, 400);
    assertThat(messageOf(wrongContact)).contains("联系人不存在或不属于该客户");
    MvcResult blankContent =
        perform(post("/crm/followups"), adminToken, followUp(c1, "   ", null, null, null));
    assertStandardError(blankContent, 400);
    Map<String, Object> badType = followUp(c1, "S10 bad type", null, null, null);
    badType.put("followType", "CARRIER_PIGEON");
    MvcResult badTypeResult = perform(post("/crm/followups"), adminToken, badType);
    assertStandardError(badTypeResult, 400);
    assertThat(messageOf(badTypeResult)).contains("跟进方式不合法");

    // update + delete
    Map<String, Object> update = followUp(c1, "S10 F2 邮件沟通（更新）", null, null, null);
    update.put("result", "已确认需求");
    String updated = okBody(perform(put("/crm/followups/{id}", fid2), adminToken, update));
    assertThat((String) JsonPath.read(updated, "$.data.content")).isEqualTo("S10 F2 邮件沟通（更新）");
    assertThat((String) JsonPath.read(updated, "$.data.result")).isEqualTo("已确认需求");
    okBody(perform(delete("/crm/followups/{id}", fid1), adminToken, null));
    String afterDelete =
        okBody(perform(get("/crm/followups/timeline").param("customerId", c1), adminToken, null));
    assertThat(numberAt(afterDelete, "$.data.total")).isEqualTo(3);
  }

  // ------------------------------------------------------------------ 5 kanban + stage flow

  @Test
  void opportunityKanbanStageMoveFiltersAndPermissions() throws Exception {
    String c = createCustomer(adminToken, customer("S10 商机客户"));
    String o1 = createOpportunity(adminToken, c, "S10 商机一", null, "10000");
    String o2 = createOpportunity(adminToken, c, "S10 商机二", null, "20000");
    String o3 = createOpportunity(adminToken, c, "S10 商机三", null, "5000");

    String created = okBody(perform(get("/crm/opportunities/{id}", o1), adminToken, null));
    assertThat((String) JsonPath.read(created, "$.data.opportunity.stage")).isEqualTo("LEAD");
    assertThat(numberAt(created, "$.data.opportunity.winRate")).isEqualTo(10);
    assertThat((String) JsonPath.read(created, "$.data.opportunity.status")).isEqualTo("OPEN");
    assertThat((String) JsonPath.read(created, "$.data.opportunity.opportunityNo"))
        .startsWith("OPP-");

    String board = okBody(perform(get("/crm/opportunities/board"), adminToken, null));
    List<Map<String, Object>> stages = JsonPath.read(board, "$.data.stages");
    assertThat(stages).hasSize(6);
    Map<String, Map<String, Object>> byStage = new LinkedHashMap<>();
    for (Map<String, Object> stage : stages) byStage.put((String) stage.get("stage"), stage);
    assertThat(byStage.get("LEAD").get("count")).isEqualTo(3);
    assertThat(amountOf(byStage.get("LEAD").get("amountSum"))).isEqualByComparingTo("35000");
    assertThat(numberAt(board, "$.data.totalCount")).isEqualTo(3);
    assertThat(amountOf(JsonPath.read(board, "$.data.totalAmount"))).isEqualByComparingTo("35000");
    assertThat(JsonPath.<List<?>>read(board, "$.data.stages[0].items")).hasSize(3);

    // advance LEAD -> NEGOTIATION -> WON, log rows appended
    Map<String, Object> move = new LinkedHashMap<>();
    move.put("stage", "NEGOTIATION");
    move.put("remark", "进入商务谈判");
    String moved = okBody(perform(post("/crm/opportunities/{id}/stage", o1), adminToken, move));
    assertThat((String) JsonPath.read(moved, "$.data.stage")).isEqualTo("NEGOTIATION");
    assertThat((String) JsonPath.read(moved, "$.data.status")).isEqualTo("OPEN");
    assertThat(numberAt(moved, "$.data.winRate")).isEqualTo(70);

    String detail = okBody(perform(get("/crm/opportunities/{id}", o1), adminToken, null));
    assertThat(JsonPath.<List<?>>read(detail, "$.data.stageLogs")).hasSize(1);
    assertThat((String) JsonPath.read(detail, "$.data.stageLogs[0].fromStage")).isEqualTo("LEAD");
    assertThat((String) JsonPath.read(detail, "$.data.stageLogs[0].toStage"))
        .isEqualTo("NEGOTIATION");
    assertThat((String) JsonPath.read(detail, "$.data.stageLogs[0].remark")).isEqualTo("进入商务谈判");

    String won =
        okBody(
            perform(
                post("/crm/opportunities/{id}/stage", o1),
                adminToken,
                Map.of("stage", "WON", "remark", "签约赢单")));
    assertThat((String) JsonPath.read(won, "$.data.status")).isEqualTo("WON");
    assertThat(numberAt(won, "$.data.winRate")).isEqualTo(100);
    MvcResult afterTerminal =
        perform(post("/crm/opportunities/{id}/stage", o1), adminToken, Map.of("stage", "LOST"));
    assertStandardError(afterTerminal, 400);
    assertThat(messageOf(afterTerminal)).contains("已结束的商机");

    MvcResult createTerminal =
        perform(post("/crm/opportunities"), adminToken, opportunity(c, "S10 直接赢单", "100", "WON"));
    assertStandardError(createTerminal, 400);
    assertThat(messageOf(createTerminal)).contains("新建商机的阶段不能为终态");

    MvcResult changeStageByUpdate =
        perform(
            put("/crm/opportunities/{id}", o2),
            adminToken,
            opportunity(c, "S10 商机二", "20000", "PROPOSAL"));
    assertStandardError(changeStageByUpdate, 400);
    assertThat(messageOf(changeStageByUpdate)).contains("阶段流转接口");

    // amount / keyword / stage filters + sort
    assertThat(listTotal(adminToken, "/crm/opportunities", "amountMin=6000&amountMax=15000"))
        .isEqualTo(1);
    assertThat(listTotal(adminToken, "/crm/opportunities", "keyword=商机三")).isEqualTo(1);
    String sortedOpp =
        listBody(adminToken, "/crm/opportunities", "keyword=S10 商机&sortBy=amount&sortOrder=desc");
    assertThat(JsonPath.<List<String>>read(sortedOpp, "$.data.list[*].opportunityName"))
        .containsExactly("S10 商机二", "S10 商机一", "S10 商机三");

    // stage permission is distinct from update
    List<Long> listUpdatePerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code IN"
                + " ('crm:opportunity:list','crm:opportunity:update') AND deleted = 0",
            Long.class);
    String noStageRole = createRole("S10_OPP_UPD", "S10 商机可改", "1", listUpdatePerms);
    createUser("s10_opp_upd", 1L, List.of(Long.parseLong(noStageRole)));
    String noStageToken = loginAccess("s10_opp_upd", PASSWORD);
    assertThat(listTotal(noStageToken, "/crm/opportunities", "keyword=S10 商机")).isEqualTo(3);
    assertStandardError(
        perform(
            post("/crm/opportunities/{id}/stage", o2), noStageToken, Map.of("stage", "PROPOSAL")),
        403);

    okBody(perform(delete("/crm/opportunities/{id}", o3), adminToken, null));
    assertThat(listTotal(adminToken, "/crm/opportunities", "keyword=S10 商机")).isEqualTo(2);
  }

  // ------------------------------------------------------------------ 6 async import / export

  @Test
  void asyncImportExportProgressErrorDetailsAndPermissions() throws Exception {
    String existing = createCustomer(adminToken, customer("S10 现有客户", "customerNo", "S10-IMP-001"));

    List<String[]> rows = new ArrayList<>();
    rows.add(
        new String[] {
          "S10 导入有效一",
          "S10-IMP-002",
          "企业",
          "软件",
          "A",
          "官网",
          "13900000001",
          "valid1@example.com",
          "",
          "地址一",
          "",
          "备注一"
        });
    rows.add(new String[] {"", "S10-IMP-010", "企业", "", "", "", "", "", "", "", "", ""});
    rows.add(new String[] {"S10 重复编号", "S10-IMP-001", "企业", "", "", "", "", "", "", "", "", ""});
    rows.add(
        new String[] {
          "S10 非法邮箱", "S10-IMP-003", "个人", "", "", "", "", "not-an-email", "", "", "", ""
        });
    rows.add(new String[] {"S10 非法级别", "S10-IMP-004", "", "", "X", "", "", "", "", "", "", ""});
    rows.add(
        new String[] {"S10 非法负责人", "S10-IMP-005", "", "", "", "", "", "", "", "", "99999999", ""});
    rows.add(
        new String[] {
          "S10 导入有效二",
          "",
          "个人",
          "咨询",
          "B",
          "转介绍",
          "13900000002",
          "valid2@example.com",
          "",
          "",
          "",
          ""
        });
    byte[] importBytes = workbookBytes(CrmExcelSupport.CUSTOMER_IMPORT_HEADERS, rows);

    // template download
    MvcResult template = perform(get("/crm/customers/import/template"), adminToken, null);
    assertThat(template.getResponse().getStatus()).isEqualTo(200);
    assertThat(template.getResponse().getContentType()).contains("spreadsheetml");
    try (Workbook wb =
        WorkbookFactory.create(
            new ByteArrayInputStream(template.getResponse().getContentAsByteArray()))) {
      assertThat(wb.getSheetAt(0).getRow(0).getCell(0).getStringCellValue()).isEqualTo("客户名称");
      assertThat(wb.getSheetAt(0).getLastRowNum()).isZero();
    }

    // import (multipart) -> async job
    String importJobId = submitImport(adminToken, "customers.xlsx", importBytes);
    String jobJson = awaitJob(adminToken, importJobId, 20000);
    assertThat((String) JsonPath.read(jobJson, "$.data.status")).isEqualTo("SUCCESS");
    assertThat((String) JsonPath.read(jobJson, "$.data.jobType")).isEqualTo("CUSTOMER_IMPORT");
    assertThat(numberAt(jobJson, "$.data.totalRows")).isEqualTo(7);
    assertThat(numberAt(jobJson, "$.data.processedRows")).isEqualTo(7);
    assertThat(numberAt(jobJson, "$.data.successRows")).isEqualTo(2);
    assertThat(numberAt(jobJson, "$.data.failedRows")).isEqualTo(5);
    assertThat(numberAt(jobJson, "$.data.progress")).isEqualTo(100);
    assertThat((String) JsonPath.read(jobJson, "$.data.fileName")).isEqualTo("customers.xlsx");
    assertThat((String) JsonPath.read(jobJson, "$.data.createdByName")).isEqualTo("超级管理员");

    assertThat(totalCustomers("keyword=S10 导入有效")).isEqualTo(2);
    String imported = listBody(adminToken, "/crm/customers", "keyword=S10 导入有效二");
    assertThat(numberAt(imported, "$.data.list[0].customerType")).isEqualTo(2);
    assertThat((String) JsonPath.read(imported, "$.data.list[0].customerLevel")).isEqualTo("B");
    assertThat((String) JsonPath.read(imported, "$.data.list[0].customerSource"))
        .isEqualTo("REFERRAL");

    // row-level error details
    String errors = okBody(perform(get("/crm/jobs/{id}/errors", importJobId), adminToken, null));
    assertThat(numberAt(errors, "$.data.total")).isEqualTo(5);
    List<Map<String, Object>> errorList = JsonPath.read(errors, "$.data.list");
    Map<Integer, Map<String, Object>> byRow = new LinkedHashMap<>();
    for (Map<String, Object> e : errorList) {
      byRow.put(((Number) e.get("rowNo")).intValue(), e);
      assertThat((String) e.get("message")).isNotBlank();
    }
    assertThat((String) byRow.get(3).get("message")).contains("客户名称不能为空");
    assertThat((String) byRow.get(4).get("message")).contains("客户编号已存在");
    assertThat((String) byRow.get(5).get("message")).contains("邮箱格式不正确");
    assertThat((String) byRow.get(6).get("message")).contains("客户级别不合法");
    assertThat((String) byRow.get(7).get("message")).contains("负责人不存在或未启用");
    assertThat((String) byRow.get(4).get("fieldName")).isEqualTo("客户编号");

    // export with filters -> async job -> download xlsx
    Map<String, Object> exportFilter = new LinkedHashMap<>();
    exportFilter.put("keyword", "S10");
    String exportJobId =
        readString(
            okBody(perform(post("/crm/customers/export"), adminToken, exportFilter)), "$.data.id");
    String exportJson = awaitJob(adminToken, exportJobId, 20000);
    assertThat((String) JsonPath.read(exportJson, "$.data.status")).isEqualTo("SUCCESS");
    assertThat((String) JsonPath.read(exportJson, "$.data.jobType")).isEqualTo("CUSTOMER_EXPORT");
    assertThat(numberAt(exportJson, "$.data.totalRows")).isEqualTo(3);
    assertThat(numberAt(exportJson, "$.data.successRows")).isEqualTo(3);
    assertThat(numberAt(exportJson, "$.data.progress")).isEqualTo(100);
    assertThat((String) JsonPath.read(exportJson, "$.data.resultFileName"))
        .isEqualTo("crm-customers-" + exportJobId + ".xlsx");

    MvcResult downloaded = perform(get("/crm/jobs/{id}/download", exportJobId), adminToken, null);
    assertThat(downloaded.getResponse().getStatus()).isEqualTo(200);
    assertThat(downloaded.getResponse().getContentType()).contains("spreadsheetml");
    assertThat(downloaded.getResponse().getHeader("Content-Disposition")).contains("attachment");
    byte[] xlsx = downloaded.getResponse().getContentAsByteArray();
    try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
      Sheet sheet = wb.getSheetAt(0);
      assertThat(sheet.getLastRowNum()).isEqualTo(3);
      StringBuilder text = new StringBuilder();
      for (int r = 1; r <= sheet.getLastRowNum(); r++) {
        Row row = sheet.getRow(r);
        text.append(row.getCell(1).getStringCellValue()).append('|');
      }
      assertThat(text.toString()).contains("S10 现有客户").contains("S10 导入有效一");
    }

    // jobs list has both jobs
    String jobs = okBody(perform(get("/crm/jobs").param("size", "20"), adminToken, null));
    assertThat(numberAt(jobs, "$.data.total")).isGreaterThanOrEqualTo(2);
    String importOnly =
        okBody(perform(get("/crm/jobs").param("jobType", "CUSTOMER_IMPORT"), adminToken, null));
    assertThat(numberAt(importOnly, "$.data.total")).isEqualTo(1);

    // unparseable file -> FAILED job with error message
    String badJobId = submitImport(adminToken, "broken.xlsx", "not an excel file".getBytes());
    String badJob = awaitJob(adminToken, badJobId, 20000);
    assertThat((String) JsonPath.read(badJob, "$.data.status")).isEqualTo("FAILED");
    assertThat((String) JsonPath.read(badJob, "$.data.errorMessage")).contains("无法解析 Excel");

    // wrong template header -> FAILED
    byte[] wrongTemplate =
        workbookBytes(new String[] {"名称"}, List.<String[]>of(new String[] {"x"}));
    String wrongJobId = submitImport(adminToken, "wrong.xlsx", wrongTemplate);
    String wrongJob = awaitJob(adminToken, wrongJobId, 20000);
    assertThat((String) JsonPath.read(wrongJob, "$.data.status")).isEqualTo("FAILED");
    assertThat((String) JsonPath.read(wrongJob, "$.data.errorMessage")).contains("缺少必需列");

    // invalid uploads -> 400
    MockMultipartFile txt =
        new MockMultipartFile("file", "customers.csv", "text/csv", "a,b".getBytes());
    MvcResult csvResult = perform(multipart("/crm/customers/import").file(txt), adminToken, null);
    assertStandardError(csvResult, 400);
    assertThat(messageOf(csvResult)).contains("仅支持 .xlsx");

    // permissions: read-only -> 403 on import/template/export/jobs; import-only can read
    // jobs/template
    List<Long> readPerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code = 'crm:customer:list'",
            Long.class);
    String readRole = createRole("S10_IMPORT_READ", "S10 只读", "1", readPerms);
    createUser("s10_import_read", 1L, List.of(Long.parseLong(readRole)));
    String readToken = loginAccess("s10_import_read", PASSWORD);
    assertThat(listTotal(readToken, "/crm/customers", "keyword=S10 现有")).isEqualTo(1);
    assertStandardError(perform(get("/crm/customers/import/template"), readToken, null), 403);
    assertStandardError(perform(get("/crm/jobs"), readToken, null), 403);
    assertStandardError(
        perform(post("/crm/customers/export"), readToken, Map.of("keyword", "S10")), 403);
    assertStandardError(perform(get("/crm/jobs/{id}/download", exportJobId), readToken, null), 403);

    List<Long> importPerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code IN"
                + " ('crm:customer:list','crm:customer:import') AND deleted = 0",
            Long.class);
    String importRole = createRole("S10_IMPORT_ONLY", "S10 仅导入", "1", importPerms);
    createUser("s10_import_only", 1L, List.of(Long.parseLong(importRole)));
    String importToken = loginAccess("s10_import_only", PASSWORD);
    assertThat(perform(get("/crm/jobs"), importToken, null).getResponse().getStatus())
        .isEqualTo(200);
    assertThat(
            perform(get("/crm/customers/import/template"), importToken, null)
                .getResponse()
                .getStatus())
        .isEqualTo(200);
    assertStandardError(
        perform(get("/crm/jobs/{id}/download", exportJobId), importToken, null), 403);
    assertThat(existing).isNotBlank();
  }

  // ------------------------------------------------------------------ 7 approval linkage

  @Test
  void opportunityApprovalLinkageWithWorkflowAndFormEngine() throws Exception {
    // form definition bound to the approval (required fields + numeric rule)
    Map<String, Object> schema =
        schema(
            fd(
                "discountRate",
                "折扣率",
                "NUMBER",
                "required",
                true,
                "rules",
                List.of(rule("min", 0), rule("max", 100))),
            fd("contractNo", "合同编号", "TEXT", "required", true),
            fd(
                "contractAmount",
                "合同金额",
                "NUMBER",
                "required",
                true,
                "rules",
                List.of(rule("min", 0))),
            fd("reason", "申请说明", "TEXTAREA"),
            fd("approverId", "审批人ID", "NUMBER"));
    createAndPublishForm("s10_contract", "S10 合同折扣审批", schema, null);

    Map<String, Object> workflow =
        workflowDef(
            List.of(
                baseNode("start", "开始", "START"),
                approvalNode(
                    "approve",
                    "合同折扣审批",
                    "ANY",
                    Map.of("type", "FORM_FIELD", "field", "approverId")),
                baseNode("end", "结束", "END")),
            List.of(edge("start", "approve"), edge("approve", "end")));
    createWorkflowDef("s10_contract_flow", workflow);

    String customer = createCustomer(adminToken, customer("S10 审批客户"));
    String opp = createOpportunity(adminToken, customer, "S10 审批商机", null, "88000");

    Map<String, Object> submit = new LinkedHashMap<>();
    submit.put("defKey", "s10_contract_flow");
    submit.put("formKey", "s10_contract");
    submit.put("discountRate", 15);
    submit.put("contractNo", "S10-HT-001");
    submit.put("contractAmount", 88000);
    submit.put("remark", "首轮申请");
    submit.put("formData", Map.of("approverId", 1));
    String submitted =
        okBody(perform(post("/crm/opportunities/{id}/approvals", opp), adminToken, submit));
    assertThat((String) JsonPath.read(submitted, "$.data.status")).isEqualTo("RUNNING");
    String instanceId = readString(submitted, "$.data.instanceId");
    assertThat((String) JsonPath.read(submitted, "$.data.businessKey"))
        .startsWith("CRM-OPP-" + opp);
    assertThat((String) JsonPath.read(submitted, "$.data.defKey")).isEqualTo("s10_contract_flow");
    assertThat((String) JsonPath.read(submitted, "$.data.formKey")).isEqualTo("s10_contract");

    String oppDetail = okBody(perform(get("/crm/opportunities/{id}", opp), adminToken, null));
    assertThat((String) JsonPath.read(oppDetail, "$.data.opportunity.approvalStatus"))
        .isEqualTo("RUNNING");
    assertThat((String) JsonPath.read(oppDetail, "$.data.opportunity.approvalInstanceId"))
        .isEqualTo(instanceId);
    assertThat(amountOf(JsonPath.read(oppDetail, "$.data.opportunity.discountRate")))
        .isEqualByComparingTo("15");
    assertThat((String) JsonPath.read(oppDetail, "$.data.opportunity.contractNo"))
        .isEqualTo("S10-HT-001");
    assertThat(amountOf(JsonPath.read(oppDetail, "$.data.opportunity.contractAmount")))
        .isEqualByComparingTo("88000");
    assertThat(JsonPath.<List<?>>read(oppDetail, "$.data.approvals")).hasSize(1);

    // workflow instance carries CRM businessType/businessKey and the bound form
    String wfDetail =
        okBody(perform(get("/workflow/instances/{id}", instanceId), adminToken, null));
    assertThat((String) JsonPath.read(wfDetail, "$.data.instance.businessType"))
        .isEqualTo("CRM_OPPORTUNITY");
    assertThat((String) JsonPath.read(wfDetail, "$.data.instance.formKey"))
        .isEqualTo("s10_contract");
    assertThat(JsonPath.<List<?>>read(wfDetail, "$.data.formSchema.fields"))
        .hasSizeGreaterThanOrEqualTo(4);
    String taskId = pendingTaskId(wfDetail);

    // approve -> status write-back through the workflow event listener
    okBody(
        perform(
            post("/workflow/tasks/{id}/approve", taskId), adminToken, Map.of("comment", "同意签约")));
    oppDetail = okBody(perform(get("/crm/opportunities/{id}", opp), adminToken, null));
    assertThat((String) JsonPath.read(oppDetail, "$.data.opportunity.approvalStatus"))
        .isEqualTo("APPROVED");
    assertThat((String) JsonPath.read(oppDetail, "$.data.approvals[0].status"))
        .isEqualTo("APPROVED");

    // form validation failure: required contractNo missing -> 400, no new approval row
    Map<String, Object> invalid = new LinkedHashMap<>(submit);
    invalid.remove("contractNo");
    invalid.put("discountRate", 20);
    MvcResult badForm =
        perform(post("/crm/opportunities/{id}/approvals", opp), adminToken, invalid);
    assertStandardError(badForm, 400);
    assertThat(messageOf(badForm)).contains("表单校验失败");
    assertThat(messageOf(badForm)).contains("合同编号不能为空");
    String afterInvalid =
        okBody(perform(get("/crm/opportunities/{id}/approvals", opp), adminToken, null));
    assertThat(JsonPath.<List<?>>read(afterInvalid, "$.data")).hasSize(1);

    // second approval: submit -> reject -> REJECTED write-back; busy guard while RUNNING
    Map<String, Object> second = new LinkedHashMap<>(submit);
    second.put("contractNo", "S10-HT-002");
    second.put("remark", "第二轮申请");
    String secondSubmit =
        okBody(perform(post("/crm/opportunities/{id}/approvals", opp), adminToken, second));
    String secondInstance = readString(secondSubmit, "$.data.instanceId");
    MvcResult busy = perform(post("/crm/opportunities/{id}/approvals", opp), adminToken, second);
    assertStandardError(busy, 400);
    assertThat(messageOf(busy)).contains("已有审批中");
    String wfDetail2 =
        okBody(perform(get("/workflow/instances/{id}", secondInstance), adminToken, null));
    String taskId2 = pendingTaskId(wfDetail2);
    okBody(
        perform(
            post("/workflow/tasks/{id}/reject", taskId2),
            adminToken,
            Map.of("comment", "折扣过低，驳回")));
    oppDetail = okBody(perform(get("/crm/opportunities/{id}", opp), adminToken, null));
    assertThat((String) JsonPath.read(oppDetail, "$.data.opportunity.approvalStatus"))
        .isEqualTo("REJECTED");
    List<Map<String, Object>> approvals = JsonPath.read(oppDetail, "$.data.approvals");
    assertThat(approvals).hasSize(2);
    assertThat((String) approvals.get(0).get("status")).isEqualTo("REJECTED");
    assertThat((String) approvals.get(1).get("status")).isEqualTo("APPROVED");

    // approval permission is distinct
    List<Long> listPerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code = 'crm:opportunity:list'",
            Long.class);
    String listRole = createRole("S10_APPROVAL_READ", "S10 商机只读", "1", listPerms);
    createUser("s10_approval_read", 1L, List.of(Long.parseLong(listRole)));
    String readToken = loginAccess("s10_approval_read", PASSWORD);
    assertThat(
            perform(get("/crm/opportunities/{id}/approvals", opp), readToken, null)
                .getResponse()
                .getStatus())
        .isEqualTo(200);
    assertStandardError(
        perform(post("/crm/opportunities/{id}/approvals", opp), readToken, submit), 403);
  }

  // ------------------------------------------------------------------ helpers

  private Map<String, Object> customer(String name, Object... kv) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerName", name);
    for (int i = 0; i + 1 < kv.length; i += 2) payload.put((String) kv[i], kv[i + 1]);
    return payload;
  }

  private Map<String, Object> contact(
      String customerId,
      String name,
      String gender,
      String mobile,
      String email,
      int primary,
      String title) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerId", customerId);
    payload.put("contactName", name);
    payload.put("gender", Integer.parseInt(gender));
    payload.put("mobile", mobile);
    payload.put("email", email);
    payload.put("isPrimary", primary);
    payload.put("title", title);
    return payload;
  }

  private Map<String, Object> followUp(
      String customerId,
      String content,
      String contactId,
      String opportunityId,
      String nextFollowAt) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerId", customerId);
    payload.put("content", content);
    payload.put("followType", "PHONE");
    if (contactId != null) payload.put("contactId", contactId);
    if (opportunityId != null) payload.put("opportunityId", opportunityId);
    if (nextFollowAt != null) payload.put("nextFollowAt", nextFollowAt);
    return payload;
  }

  private Map<String, Object> opportunity(
      String customerId, String name, String amount, String stage) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("customerId", customerId);
    payload.put("opportunityName", name);
    payload.put("amount", new BigDecimal(amount));
    if (stage != null) payload.put("stage", stage);
    return payload;
  }

  private String createCustomer(String token, Map<String, Object> payload) throws Exception {
    return readString(okBody(perform(post("/crm/customers"), token, payload)), "$.data.id");
  }

  private String createOpportunity(
      String token, String customerId, String name, String ownerId, String amount)
      throws Exception {
    Map<String, Object> payload = opportunity(customerId, name, amount, null);
    if (ownerId != null) payload.put("ownerId", ownerId);
    return readString(okBody(perform(post("/crm/opportunities"), token, payload)), "$.data.id");
  }

  private long totalCustomers(String queryString) throws Exception {
    return listTotal(adminToken, "/crm/customers", queryString);
  }

  private long listTotal(String token, String path, String queryString) throws Exception {
    return numberAt(listBody(token, path, queryString), "$.data.total");
  }

  private String listBody(String token, String path, String queryString) throws Exception {
    MockHttpServletRequestBuilder builder = get(path);
    if (queryString != null && !queryString.isBlank()) {
      for (String pair : queryString.split("&")) {
        int eq = pair.indexOf('=');
        String name = eq < 0 ? pair : pair.substring(0, eq);
        String value = eq < 0 ? "" : pair.substring(eq + 1);
        builder.param(name, value);
      }
    }
    return okBody(perform(builder, token, null));
  }

  private String submitImport(String token, String fileName, byte[] bytes) throws Exception {
    MockMultipartFile file =
        new MockMultipartFile("file", fileName, CrmAsyncJobService.XLSX_CONTENT_TYPE, bytes);
    return readString(
        okBody(perform(multipart("/crm/customers/import").file(file), token, null)), "$.data.id");
  }

  private String awaitJob(String token, String jobId, long timeoutMs) throws Exception {
    long deadline = System.currentTimeMillis() + timeoutMs;
    String body = null;
    while (System.currentTimeMillis() < deadline) {
      body = okBody(perform(get("/crm/jobs/{id}", jobId), token, null));
      String status = JsonPath.read(body, "$.data.status");
      if (!"PENDING".equals(status) && !"RUNNING".equals(status)) return body;
      Thread.sleep(50);
    }
    throw new AssertionError("job did not finish in time: " + body);
  }

  private byte[] workbookBytes(String[] headers, List<String[]> rows) throws Exception {
    try (XSSFWorkbook workbook = new XSSFWorkbook();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet sheet = workbook.createSheet("数据");
      Row header = sheet.createRow(0);
      for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
      for (int r = 0; r < rows.size(); r++) {
        Row row = sheet.createRow(r + 1);
        String[] values = rows.get(r);
        for (int c = 0; c < values.length; c++) row.createCell(c).setCellValue(values[c]);
      }
      workbook.write(out);
      return out.toByteArray();
    }
  }

  private String pendingTaskId(String wfDetailBody) throws Exception {
    List<Map<String, Object>> tasks = JsonPath.read(wfDetailBody, "$.data.tasks");
    for (Map<String, Object> task : tasks) {
      if ("PENDING".equals(task.get("status"))) {
        return (String) task.get("id");
      }
    }
    throw new AssertionError("no pending task in " + wfDetailBody);
  }

  // ------------------------------------------------------------------ workflow/form helpers

  private Map<String, Object> schema(Map<String, Object>... fields) {
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("fields", List.of(fields));
    return schema;
  }

  private Map<String, Object> fd(String key, String label, String type, Object... kv) {
    Map<String, Object> field = new LinkedHashMap<>();
    field.put("key", key);
    field.put("label", label);
    field.put("type", type);
    for (int i = 0; i + 1 < kv.length; i += 2) field.put((String) kv[i], kv[i + 1]);
    return field;
  }

  private Map<String, Object> rule(String type, Object value) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("type", type);
    if (value != null) rule.put("value", value);
    return rule;
  }

  private void createAndPublishForm(
      String formKey, String formName, Map<String, Object> schema, Map<String, Object> layout)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("formKey", formKey);
    payload.put("formName", formName);
    payload.put("schema", schema);
    if (layout != null) payload.put("layout", layout);
    String body = okBody(perform(post("/form/definitions"), adminToken, payload));
    String id = JsonPath.read(body, "$.data.id");
    okBody(perform(post("/form/definitions/{id}/publish", id), adminToken, null));
  }

  private void createWorkflowDef(String defKey, Map<String, Object> def) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("defKey", defKey);
    payload.put("defName", defKey);
    payload.put("definition", def);
    payload.put("remark", "Stage 10 test");
    String body = okBody(perform(post("/workflow/definitions"), adminToken, payload));
    String id = JsonPath.read(body, "$.data.id");
    okBody(perform(post("/workflow/definitions/{id}/publish", id), adminToken, null));
  }

  private Map<String, Object> workflowDef(
      List<Map<String, Object>> nodes, List<Map<String, Object>> edges) {
    Map<String, Object> def = new LinkedHashMap<>();
    def.put("nodes", nodes);
    def.put("edges", edges);
    def.put("settings", Map.of("rejectPolicy", "TO_STARTER"));
    return def;
  }

  private Map<String, Object> baseNode(String key, String name, String type) {
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("key", key);
    node.put("name", name);
    node.put("type", type);
    return node;
  }

  private Map<String, Object> approvalNode(
      String key, String name, String mode, Map<String, Object> approver) {
    Map<String, Object> node = baseNode(key, name, "APPROVAL");
    node.put("approvalMode", mode);
    node.put("approver", approver);
    return node;
  }

  private Map<String, Object> edge(String from, String to) {
    Map<String, Object> edge = new LinkedHashMap<>();
    edge.put("from", from);
    edge.put("to", to);
    return edge;
  }

  // ------------------------------------------------------------------ auth / admin helpers

  private String createDept(String name) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("parentId", 1);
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

  private String createUser(String username, Object deptId, List<Long> roleIds) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", PASSWORD);
    payload.put("nickname", username);
    payload.put("deptId", deptId);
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

  // ------------------------------------------------------------------ request/json helpers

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
    Map<?, ?> body = jsonMapper.readValue(raw, Map.class);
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
    assertThat(body.get("code")).isEqualTo(expectedStatus);
  }

  private String messageOf(MvcResult result) throws Exception {
    Map<?, ?> body = jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    return String.valueOf(body.get("message"));
  }

  private String readString(String body, String path) throws Exception {
    return JsonPath.read(body, path);
  }

  private long numberAt(String body, String path) throws Exception {
    Object value = JsonPath.read(body, path);
    return value == null ? 0 : ((Number) value).longValue();
  }

  private BigDecimal amountOf(Object value) {
    if (value == null) return BigDecimal.ZERO;
    return new BigDecimal(String.valueOf(value));
  }

  private void awaitCount(String sql, long minimum, long timeoutMs) throws Exception {
    long deadline = System.currentTimeMillis() + timeoutMs;
    long count = 0;
    while (System.currentTimeMillis() < deadline) {
      count = jdbcTemplate.queryForObject(sql, Long.class);
      if (count >= minimum) return;
      Thread.sleep(50);
    }
    throw new AssertionError(
        "expected count >= " + minimum + " for [" + sql + "] but was " + count);
  }

  // ------------------------------------------------------------------ cleanup

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM crm_import_error");
    jdbcTemplate.update("DELETE FROM crm_async_job");
    jdbcTemplate.update("DELETE FROM crm_opportunity_approval");
    jdbcTemplate.update("DELETE FROM crm_opportunity_stage_log");
    jdbcTemplate.update("DELETE FROM crm_customer_transfer");
    jdbcTemplate.update("DELETE FROM crm_follow_up");
    jdbcTemplate.update("DELETE FROM crm_opportunity");
    jdbcTemplate.update("DELETE FROM crm_contact");
    jdbcTemplate.update("DELETE FROM crm_customer");
    jdbcTemplate.update("DELETE FROM form_instance_field");
    jdbcTemplate.update("DELETE FROM form_instance");
    jdbcTemplate.update("DELETE FROM wf_task_record");
    jdbcTemplate.update("DELETE FROM wf_task");
    jdbcTemplate.update("DELETE FROM wf_node_exec");
    jdbcTemplate.update("DELETE FROM wf_instance");
    jdbcTemplate.update("DELETE FROM wf_def");
    jdbcTemplate.update("DELETE FROM wf_form_def");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's10_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's10_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S10_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S10_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_dept WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S10_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S10_%'");
    jdbcTemplate.update("DELETE FROM sys_dept WHERE dept_name LIKE 'S10 %'");
  }
}
