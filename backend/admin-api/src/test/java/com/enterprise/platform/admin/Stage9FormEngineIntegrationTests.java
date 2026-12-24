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
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 9 form engine integration tests (H2 + real MockMvc + real Spring transactions).
 *
 * <p>Covers: schema/layout validation + publish immutability + single ACTIVE; data validation
 * (required/range/pattern/cross-field/linkage/options override/subtable/attachment/cascader);
 * workflow binding with $form.* conditions and FORM_FIELD approvers; indexed field filtering;
 * permissions and cross-tenant isolation; old instances rendered with their recorded schema
 * version; pending-task form editing gated by settings.taskEditable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Stage9FormEngineIntegrationTests {

  private static final String PASSWORD = "Stage9@123";

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private AuthStore authStore;
  @Autowired private JsonMapper jsonMapper;

  private String adminToken;
  private String aId;
  private String bId;
  private String starterId;
  private String aToken;
  private String starterToken;

  @BeforeEach
  void setUp() throws Exception {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
    adminToken = loginAccess("admin", "Admin@123456");
    List<Long> workflowPerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE module = 'workflow' AND deleted = 0 ORDER BY id",
            Long.class);
    List<Long> formPerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE module = 'form' AND deleted = 0 ORDER BY id",
            Long.class);
    List<Long> instancePerms =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code IN"
                + " ('form:instance:list','form:instance:detail') AND deleted = 0 ORDER BY id",
            Long.class);

    List<Long> approverPerms = new ArrayList<>(workflowPerms);
    approverPerms.addAll(instancePerms);
    String approverRole = createRole("S9_APPROVERS", "S9 Approvers", approverPerms);
    aId = createUser("s9_a", List.of(Long.parseLong(approverRole)));
    bId = createUser("s9_b", List.of(Long.parseLong(approverRole)));

    List<Long> starterPerms = new ArrayList<>(workflowPerms);
    starterPerms.addAll(formPerms);
    String starterRole = createRole("S9_STARTER", "S9 Starter", starterPerms);
    starterId = createUser("s9_starter", List.of(Long.parseLong(starterRole)));

    aToken = loginAccess("s9_a", PASSWORD);
    starterToken = loginAccess("s9_starter", PASSWORD);
  }

  @AfterEach
  void tearDown() {
    TenantContext.clear();
    if (authStore instanceof InMemoryAuthStore memory) memory.clear();
    cleanup();
  }

  // ------------------------------------------------------------------ 1 schema/lifecycle

  @Test
  void schemaValidationPublishIsImmutableAndSingleActiveIsEnforced() throws Exception {
    Map<String, Object> schema = schema(fd("name", "姓名", "TEXT", "required", true));
    schema.put("settings", Map.of("x", 1));
    Map<String, Object> layout =
        layout(2, List.of(group("基本信息", 2, List.of("name"))), Map.of("name", 1));

    String body =
        okBody(
            perform(
                post("/form/definitions"),
                adminToken,
                formPayload("s9_life", "S9 生命周期", schema, layout)));
    String id = JsonPath.read(body, "$.data.id");
    assertThat((String) JsonPath.read(body, "$.data.status")).isEqualTo("DRAFT");
    assertThat(numberAt(body, "$.data.formVersion")).isEqualTo(1);
    assertThat((String) JsonPath.read(body, "$.data.schema.fields[0].label")).isEqualTo("姓名");

    // --- invalid schemas are rejected with a clear 400 message
    assertSchemaError(
        "s9_bad_dup", schema(List.of(fd("a", "A", "TEXT"), fd("a", "A2", "TEXT"))), null, "key 重复");
    assertSchemaError("s9_bad_type", schema(List.of(fd("a", "A", "RICH_TEXT"))), null, "type 不支持");
    assertSchemaError(
        "s9_bad_regex",
        schema(List.of(fd("a", "A", "TEXT", "rules", List.of(pattern("("))))),
        null,
        "正则表达式不合法");
    Map<String, Object> badLinkage = schema(List.of(fd("a", "A", "TEXT")));
    badLinkage.put("linkage", List.of(linkage("$form.a ==", "a", true, null, null, null)));
    assertSchemaError("s9_bad_linkage", badLinkage, null, "表达式不合法");
    Map<String, Object> unknownTarget = schema(List.of(fd("a", "A", "TEXT")));
    unknownTarget.put(
        "linkage", List.of(linkage("$form.a == \"x\"", "missing", true, null, null, null)));
    assertSchemaError("s9_bad_target", unknownTarget, null, "target 引用了不存在的字段");
    assertSchemaError(
        "s9_bad_layout",
        schema(List.of(fd("a", "A", "TEXT"))),
        layout(2, List.of(group("G", 2, List.of("zzz"))), null),
        "layout.groups[0].fields[0] 引用了不存在的字段");
    assertSchemaError(
        "s9_bad_indexed_sub",
        schema(
            List.of(
                fd(
                    "items",
                    "明细",
                    "SUBTABLE",
                    "indexed",
                    true,
                    "props",
                    Map.of("columns", List.of(fd("item", "物品", "TEXT", "required", true)))))),
        null,
        "不支持作为可索引字段");
    assertSchemaError(
        "s9_bad_indexed_text",
        schema(List.of(fd("a", "A", "TEXT", "indexed", true))),
        null,
        "需配置 maxLength");
    assertSchemaError(
        "s9_bad_choice",
        schema(List.of(fd("a", "A", "SELECT"))),
        null,
        "props.dictType 或 props.options");
    assertSchemaError(
        "s9_bad_range",
        schema(List.of(fd("n", "数字", "NUMBER", "rules", List.of(rule("min", 10), rule("max", 1))))),
        null,
        "min 不能大于 max");

    // --- draft is editable
    Map<String, Object> edited = schema(fd("name", "姓名（修改）", "TEXT", "required", true));
    String updated =
        okBody(
            perform(
                put("/form/definitions/{id}", id),
                adminToken,
                formPayload("s9_life", "S9 生命周期", edited, layout)));
    assertThat((String) JsonPath.read(updated, "$.data.schema.fields[0].label"))
        .isEqualTo("姓名（修改）");

    // --- publish -> immutable, delete rejected
    String published =
        okBody(perform(post("/form/definitions/{id}/publish", id), adminToken, null));
    assertThat((String) JsonPath.read(published, "$.data.status")).isEqualTo("ACTIVE");
    MvcResult updatePublished =
        perform(
            put("/form/definitions/{id}", id),
            adminToken,
            formPayload("s9_life", "S9 生命周期", edited, layout));
    assertStandardError(updatePublished, 400);
    assertThat(messageOf(updatePublished)).contains("仅 DRAFT");
    assertStandardError(perform(delete("/form/definitions/{id}", id), adminToken, null), 400);

    // --- new version same formKey -> old ACTIVE archived, exactly one ACTIVE
    String v2 =
        okBody(
            perform(
                post("/form/definitions"),
                adminToken,
                formPayload("s9_life", "S9 生命周期 v2", schema(fd("name", "姓名 V2", "TEXT")), null)));
    String v2Id = JsonPath.read(v2, "$.data.id");
    assertThat(numberAt(v2, "$.data.formVersion")).isEqualTo(2);
    okBody(perform(post("/form/definitions/{id}/publish", v2Id), adminToken, null));

    String v1Get = okBody(perform(get("/form/definitions/{id}", id), adminToken, null));
    assertThat((String) JsonPath.read(v1Get, "$.data.status")).isEqualTo("ARCHIVED");
    String listActive =
        okBody(
            perform(
                get("/form/definitions").param("formKey", "s9_life").param("status", "ACTIVE"),
                adminToken,
                null));
    assertThat(numberAt(listActive, "$.data.total")).isEqualTo(1);
    assertThat((String) JsonPath.read(listActive, "$.data.list[0].id")).isEqualTo(v2Id);
    assertThat((Object) JsonPath.read(listActive, "$.data.list[0].schema")).isNull();

    // --- disable ACTIVE -> no active version; archived can not be published again
    String disabled =
        okBody(perform(post("/form/definitions/{id}/disable", v2Id), adminToken, null));
    assertThat((String) JsonPath.read(disabled, "$.data.status")).isEqualTo("ARCHIVED");
    assertThat(
            numberAt(
                okBody(
                    perform(
                        get("/form/definitions")
                            .param("formKey", "s9_life")
                            .param("status", "ACTIVE"),
                        adminToken,
                        null)),
                "$.data.total"))
        .isEqualTo(0);
    assertStandardError(
        perform(post("/form/definitions/{id}/publish", v2Id), adminToken, null), 400);

    // --- DRAFT delete works and version numbers are never reused
    String draft =
        okBody(
            perform(
                post("/form/definitions"),
                adminToken,
                formPayload("s9_life", "S9 生命周期 v3", schema(fd("name", "姓名 V3", "TEXT")), null)));
    assertThat(numberAt(draft, "$.data.formVersion")).isEqualTo(3);
    String v3Id = JsonPath.read(draft, "$.data.id");
    okBody(perform(delete("/form/definitions/{id}", v3Id), adminToken, null));
    String draft4 =
        okBody(
            perform(
                post("/form/definitions"),
                adminToken,
                formPayload("s9_life", "S9 生命周期 v4", schema(fd("name", "姓名 V4", "TEXT")), null)));
    assertThat(numberAt(draft4, "$.data.formVersion")).isEqualTo(4);
  }

  // ------------------------------------------------------------------ 2 data validation + linkage

  @Test
  void formDataValidationLinkageCrossFieldAndSubmitsRecords() throws Exception {
    Map<String, Object> schema =
        schema(
            fd(
                "leaveType",
                "请假类型",
                "SELECT",
                "required",
                true,
                "indexed",
                true,
                "props",
                Map.of("options", options("事假", "PERSONAL", "病假", "SICK"))),
            fd(
                "days",
                "请假天数",
                "NUMBER",
                "required",
                true,
                "indexed",
                true,
                "rules",
                List.of(rule("min", 1), rule("max", 10))),
            fd("startDate", "开始日期", "DATE", "required", true, "indexed", true),
            fd("endDate", "结束日期", "DATE", "required", true),
            fd("reason", "请假事由", "TEXTAREA", "rules", List.of(rule("maxLength", 5))),
            fd(
                "subType",
                "请假子类型",
                "RADIO",
                "props",
                Map.of("options", options("年假", "A", "调休", "B"))),
            fd("sickNote", "病假说明", "TEXT"),
            fd("legacyCode", "旧编码", "TEXT", "rules", List.of(rule("maxLength", 2))),
            fd(
                "region",
                "地区",
                "CASCADER",
                "props",
                Map.of(
                    "options",
                    List.of(
                        cascaderNode("浙江", "ZJ", List.of(cascaderNode("杭州", "HZ", null))),
                        cascaderNode("江苏", "JS", null)))),
            fd(
                "items",
                "物品明细",
                "SUBTABLE",
                "props",
                Map.of(
                    "maxRows",
                    3,
                    "columns",
                    List.of(
                        fd("item", "物品", "TEXT", "required", true),
                        fd("qty", "数量", "NUMBER", "rules", List.of(rule("min", 1))))),
                "required",
                false),
            fd("attachments", "附件", "ATTACHMENT", "rules", List.of(rule("maxFiles", 2))));
    schema.put(
        "linkage",
        List.of(
            linkage("$form.leaveType != \"SICK\"", "sickNote", false, false, null, null),
            linkage("$form.leaveType == \"SICK\"", "sickNote", true, true, null, null),
            linkage(
                "$form.leaveType == \"SICK\"",
                "subType",
                null,
                null,
                null,
                options("病假-门诊", "C", "病假-住院", "D")),
            linkage("$form.leaveType == \"SICK\"", "legacyCode", null, null, true, null)));
    schema.put("validators", List.of(validator("$form.endDate > $form.startDate", "结束日期必须晚于开始日期")));
    schema.put("settings", Map.of("taskEditable", false));
    createAndPublishForm("s9_leave_validate", "请假校验", schema, null);
    createWorkflowDef("s9_leave_validate_flow", simpleUserWorkflow(aId));

    String defKey = "s9_leave_validate_flow";

    // all required fields missing -> exact joined message (same text the frontend renders)
    Map<String, Object> empty = new LinkedHashMap<>();
    MvcResult missing =
        startFormRaw(starterToken, defKey, "VAL-EMPTY", empty, "s9_leave_validate", null, null);
    assertStandardError(missing, 400);
    assertThat(messageOf(missing)).isEqualTo("表单校验失败：请假类型不能为空；请假天数不能为空；开始日期不能为空；结束日期不能为空");

    // range / length / cross-field errors in schema order
    Map<String, Object> invalid = new LinkedHashMap<>();
    invalid.put("leaveType", "PERSONAL");
    invalid.put("days", 11);
    invalid.put("startDate", "2026-05-10");
    invalid.put("endDate", "2026-05-01");
    invalid.put("reason", "123456");
    invalid.put("subType", "A");
    invalid.put("items", List.of());
    MvcResult fieldErrors =
        startFormRaw(starterToken, defKey, "VAL-BAD", invalid, "s9_leave_validate", null, null);
    assertStandardError(fieldErrors, 400);
    assertThat(messageOf(fieldErrors)).isEqualTo("表单校验失败：请假天数不能大于10；请假事由长度不能超过5个字符；结束日期必须晚于开始日期");

    // invalid date format
    Map<String, Object> badDate = validLeave();
    badDate.put("startDate", "2026-13-01");
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken, defKey, "VAL-DATE", badDate, "s9_leave_validate", null, null)))
        .contains("开始日期必须是有效的日期（yyyy-MM-dd）");

    // linkage: SICK shows + requires sickNote; PERSONAL hides it and drops the submitted value
    Map<String, Object> sickMissing = validLeave();
    sickMissing.put("leaveType", "SICK");
    sickMissing.put("subType", "C");
    MvcResult sickRequired =
        startFormRaw(
            starterToken, defKey, "VAL-SICK-1", sickMissing, "s9_leave_validate", null, null);
    assertStandardError(sickRequired, 400);
    assertThat(messageOf(sickRequired)).isEqualTo("表单校验失败：病假说明不能为空");

    Map<String, Object> sick = validLeave();
    sick.put("leaveType", "SICK");
    sick.put("subType", "C");
    sick.put("sickNote", "医院证明");
    sick.put("legacyCode", "toolong"); // disabled by linkage -> skips maxLength validation
    sick.put("region", List.of("ZJ", "HZ"));
    sick.put("items", List.of(Map.of("item", "电脑", "qty", 1)));
    sick.put("attachments", List.of(Map.of("fileId", 12345L, "name", "证明.pdf")));
    String sickBody =
        okBody(
            startFormRaw(
                starterToken, defKey, "VAL-SICK-OK", sick, "s9_leave_validate", null, null));
    assertThat((String) JsonPath.read(sickBody, "$.data.instance.status")).isEqualTo("RUNNING");
    assertThat((Object) JsonPath.read(sickBody, "$.data.instance.formKey"))
        .isEqualTo("s9_leave_validate");
    assertThat((Object) JsonPath.read(sickBody, "$.data.instance.formData.sickNote"))
        .isEqualTo("医院证明");
    assertThat((Object) JsonPath.read(sickBody, "$.data.instance.formData.subType")).isEqualTo("C");
    assertThat((String) JsonPath.read(sickBody, "$.data.instance.formData.attachments[0].fileId"))
        .isEqualTo("12345");
    assertThat((Object) JsonPath.read(sickBody, "$.data.instance.formData.items[0].qty"))
        .isEqualTo(1);

    // options override: submitting SICK with the original option A is rejected
    Map<String, Object> badOption = validLeave();
    badOption.put("leaveType", "SICK");
    badOption.put("sickNote", "医院证明");
    badOption.put("subType", "A");
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken, defKey, "VAL-OPT", badOption, "s9_leave_validate", null, null)))
        .isEqualTo("表单校验失败：请假子类型的值不在可选项内");

    // PERSONAL: hidden sickNote value is dropped from stored data; default options still valid
    Map<String, Object> personal = validLeave();
    personal.put("sickNote", "should be dropped");
    personal.put("days", "5");
    String personalBody =
        okBody(
            startFormRaw(
                starterToken, defKey, "VAL-PERSONAL", personal, "s9_leave_validate", null, null));
    assertThat(nullableAt(personalBody, "$.data.instance.formData.sickNote")).isNull();
    assertThat((Object) JsonPath.read(personalBody, "$.data.instance.formData.days")).isEqualTo(5);
    assertThat(((Number) JsonPath.read(personalBody, "$.data.instance.formData.days")).intValue())
        .isEqualTo(5);

    // PERSONAL: legacyCode is enabled -> maxLength applies
    Map<String, Object> legacyTooLong = validLeave();
    legacyTooLong.put("legacyCode", "toolong");
    MvcResult legacyError =
        startFormRaw(
            starterToken, defKey, "VAL-LEGACY-1", legacyTooLong, "s9_leave_validate", null, null);
    assertStandardError(legacyError, 400);
    assertThat(messageOf(legacyError)).isEqualTo("表单校验失败：旧编码长度不能超过2个字符");

    // subtable row validation (first error in row/column order)
    Map<String, Object> badRow = validLeave();
    badRow.put("items", List.of(Map.of("item", "", "qty", 0)));
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken, defKey, "VAL-ROW-1", badRow, "s9_leave_validate", null, null)))
        .isEqualTo("表单校验失败：物品明细第1行物品不能为空");
    Map<String, Object> badQty = validLeave();
    badQty.put("items", List.of(Map.of("item", "电脑", "qty", 0)));
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken, defKey, "VAL-ROW-2", badQty, "s9_leave_validate", null, null)))
        .isEqualTo("表单校验失败：物品明细第1行数量不能小于1");

    // cascader path validation
    Map<String, Object> badRegion = validLeave();
    badRegion.put("region", List.of("ZJ"));
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken, defKey, "VAL-REG-1", badRegion, "s9_leave_validate", null, null)))
        .isEqualTo("表单校验失败：地区必须选择到最后一级");
    Map<String, Object> badRegionValue = validLeave();
    badRegionValue.put("region", List.of("ZJ", "SH"));
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken,
                    defKey,
                    "VAL-REG-2",
                    badRegionValue,
                    "s9_leave_validate",
                    null,
                    null)))
        .isEqualTo("表单校验失败：地区的值不在可选项内");

    // attachment validation
    Map<String, Object> noFileId = validLeave();
    noFileId.put("attachments", List.of(Map.of("name", "证明.pdf")));
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken, defKey, "VAL-ATT-1", noFileId, "s9_leave_validate", null, null)))
        .isEqualTo("表单校验失败：附件第1个附件缺少 fileId");
    Map<String, Object> tooMany = validLeave();
    tooMany.put(
        "attachments",
        List.of(Map.of("fileId", "1"), Map.of("fileId", "2"), Map.of("fileId", "3")));
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken, defKey, "VAL-ATT-2", tooMany, "s9_leave_validate", null, null)))
        .isEqualTo("表单校验失败：附件最多上传2个附件");

    // failed starts did not create workflow instances; a valid retry with the same businessKey
    // succeeds
    long countForBad =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM wf_instance WHERE def_key = ? AND business_key = 'VAL-BAD'",
            Long.class,
            defKey);
    assertThat(countForBad).isZero();
    String retry =
        okBody(
            startFormRaw(
                starterToken, defKey, "VAL-BAD", validLeave(), "s9_leave_validate", null, null));
    assertThat((String) JsonPath.read(retry, "$.data.instance.status")).isEqualTo("RUNNING");
  }

  // ------------------------------------------------------------------ 3 workflow binding

  @Test
  void workflowStartValidatesFormDrivesConditionAndFormFieldApprover() throws Exception {
    Map<String, Object> schema =
        schema(
            fd(
                "leaveType",
                "请假类型",
                "SELECT",
                "required",
                true,
                "indexed",
                true,
                "props",
                Map.of("options", options("事假", "PERSONAL", "病假", "SICK"))),
            fd(
                "days",
                "请假天数",
                "NUMBER",
                "required",
                true,
                "indexed",
                true,
                "rules",
                List.of(rule("min", 1), rule("max", 30))),
            fd(
                "approverId",
                "审批人ID",
                "TEXT",
                "required",
                true,
                "indexed",
                true,
                "rules",
                List.of(rule("maxLength", 64))),
            fd("reason", "请假事由", "TEXT"));
    schema.put("settings", Map.of("taskEditable", false));
    String formId =
        createAndPublishForm(
            "s9_leave_flow",
            "请假表单",
            schema,
            layout(2, List.of(group("请假信息", 2, List.of("leaveType", "days"))), null));
    assertThat(formId).isNotBlank();

    Map<String, Object> def =
        workflowDef(
            List.of(
                baseNode("start", "开始", "START"),
                baseNode("gate", "天数网关", "CONDITION"),
                approvalNode(
                    "longLeave",
                    "长假审批",
                    "ANY",
                    Map.of("type", "FORM_FIELD", "field", "approverId")),
                approvalNode("shortLeave", "短假审批", "ANY", userRule(bId)),
                baseNode("end", "结束", "END")),
            List.of(
                edge("start", "gate"),
                condEdge("gate", "longLeave", "$form.days > 3"),
                edge("gate", "shortLeave"),
                edge("longLeave", "end"),
                edge("shortLeave", "end")));
    createWorkflowDef("s9_leave_flow", def);

    // invalid form data is rejected before any workflow instance is created
    Map<String, Object> invalid = new LinkedHashMap<>();
    invalid.put("leaveType", "PERSONAL");
    invalid.put("days", 99);
    invalid.put("approverId", aId);
    MvcResult invalidStart =
        startFormRaw(
            starterToken, "s9_leave_flow", "FLOW-BAD", invalid, "s9_leave_flow", null, null);
    assertStandardError(invalidStart, 400);
    assertThat(messageOf(invalidStart)).isEqualTo("表单校验失败：请假天数不能大于30");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM wf_instance WHERE business_key = 'FLOW-BAD'", Long.class))
        .isZero();
    assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM form_instance", Long.class))
        .isZero();

    // long leave -> condition hits longLeave, FORM_FIELD approver from the form field
    Map<String, Object> longData = new LinkedHashMap<>();
    longData.put("leaveType", "PERSONAL");
    longData.put("days", 5);
    longData.put("approverId", aId);
    longData.put("reason", "长途旅行");
    String started =
        okBody(
            startFormRaw(
                starterToken, "s9_leave_flow", "FLOW-LONG", longData, "s9_leave_flow", 1, null));
    String instanceId = JsonPath.read(started, "$.data.instance.id");
    assertThat((String) JsonPath.read(started, "$.data.instance.formKey"))
        .isEqualTo("s9_leave_flow");
    assertThat(numberAt(started, "$.data.instance.formVersion")).isEqualTo(1);
    String formInstanceId = JsonPath.read(started, "$.data.instance.formInstanceId");
    assertThat(formInstanceId).isNotBlank();
    assertThat((String) JsonPath.read(started, "$.data.instance.currentNodeKey"))
        .isEqualTo("longLeave");
    Map<String, Object> longTask = firstTask(started, "longLeave");
    assertThat((String) longTask.get("assigneeId")).isEqualTo(aId);
    assertThat((String) longTask.get("assigneeType")).isEqualTo("FORM_FIELD");
    assertThat((String) node(started, "gate").get("branchTarget")).isEqualTo("longLeave");
    assertThat((String) JsonPath.read(started, "$.data.formSchema.fields[1].label"))
        .isEqualTo("请假天数");
    assertThat((Object) JsonPath.read(started, "$.data.formSchema.fields[0].key"))
        .isEqualTo("leaveType");
    assertThat(numberAt(started, "$.data.formLayout.columns")).isEqualTo(2);
    assertThat((String) node(started, "start").get("status")).isEqualTo("APPROVED");

    // the form instance is linked + indexed field rows were written for indexed fields
    Map<String, Object> formRow =
        jdbcTemplate.queryForMap(
            "SELECT * FROM form_instance WHERE id = ?", Long.parseLong(formInstanceId));
    assertThat(String.valueOf(formRow.get("wf_instance_id"))).isEqualTo(instanceId);
    assertThat(String.valueOf(formRow.get("form_version"))).isEqualTo("1");
    assertThat(String.valueOf(formRow.get("status"))).isEqualTo("SUBMITTED");
    BigDecimal daysNumber =
        jdbcTemplate.queryForObject(
            "SELECT value_number FROM form_instance_field WHERE instance_id = ? AND field_key = 'days'",
            BigDecimal.class,
            Long.parseLong(formInstanceId));
    assertThat(daysNumber).isEqualByComparingTo("5");
    Long indexedCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM form_instance_field WHERE instance_id = ?",
            Long.class,
            Long.parseLong(formInstanceId));
    assertThat(indexedCount).isEqualTo(3L); // leaveType, days, approverId
    String formDetail =
        okBody(perform(get("/form/instances/{id}", formInstanceId), starterToken, null));
    assertThat((String) JsonPath.read(formDetail, "$.data.instance.formKey"))
        .isEqualTo("s9_leave_flow");
    assertThat(numberAt(formDetail, "$.data.schema.fields.length()")).isEqualTo(4);

    String approved =
        okBody(
            perform(
                post("/workflow/tasks/{id}/approve", longTask.get("id")),
                aToken,
                Map.of("comment", "同意")));
    assertThat((String) JsonPath.read(approved, "$.data.instance.status")).isEqualTo("APPROVED");

    // short leave -> default edge; USER rule assignee
    Map<String, Object> shortData = new LinkedHashMap<>();
    shortData.put("leaveType", "SICK");
    shortData.put("days", 2);
    shortData.put("approverId", aId);
    String shortStarted =
        okBody(
            startFormRaw(
                starterToken,
                "s9_leave_flow",
                "FLOW-SHORT",
                shortData,
                "s9_leave_flow",
                null,
                null));
    assertThat((String) JsonPath.read(shortStarted, "$.data.instance.currentNodeKey"))
        .isEqualTo("shortLeave");
    Map<String, Object> shortTask = firstTask(shortStarted, "shortLeave");
    assertThat((String) shortTask.get("assigneeId")).isEqualTo(bId);
    assertThat((String) JsonPath.read(shortStarted, "$.data.instance.status")).isEqualTo("RUNNING");

    // explicit formVersion of a non-ACTIVE (or unknown) version is rejected
    MvcResult wrongVersion =
        startFormRaw(starterToken, "s9_leave_flow", "FLOW-V2", longData, "s9_leave_flow", 9, null);
    assertStandardError(wrongVersion, 400);
    assertThat(messageOf(wrongVersion)).contains("表单定义版本不存在");

    // formVersion without formKey is a 400 (legacy callers must omit both)
    Map<String, Object> noKey = new LinkedHashMap<>();
    noKey.put("defKey", "s9_leave_flow");
    noKey.put("businessKey", "FLOW-NOKEY");
    noKey.put("formVersion", 1);
    assertStandardError(perform(post("/workflow/instances"), starterToken, noKey), 400);

    // legacy start without formKey still works with free-form formData (Stage 8 compatibility)
    Map<String, Object> legacy = new LinkedHashMap<>();
    legacy.put("defKey", "s9_leave_flow");
    legacy.put("businessKey", "FLOW-LEGACY");
    legacy.put("title", "旧接口兼容");
    legacy.put("formData", Map.of("leaveType", "PERSONAL", "days", 2, "approverId", aId));
    legacy.put("variables", Map.of());
    String legacyBody = okBody(perform(post("/workflow/instances"), starterToken, legacy));
    assertThat((Object) JsonPath.read(legacyBody, "$.data.instance.formKey")).isNull();
    assertThat((Object) JsonPath.read(legacyBody, "$.data.instance.formVersion")).isNull();
    assertThat((Object) JsonPath.read(legacyBody, "$.data.formSchema")).isNull();
    assertThat((String) JsonPath.read(legacyBody, "$.data.instance.currentNodeKey"))
        .isEqualTo("shortLeave");
  }

  // ------------------------------------------------------------------ 4 indexed filtering + access

  @Test
  void indexedFieldFilteringPermissionsAndTenantIsolation() throws Exception {
    Map<String, Object> schema =
        schema(
            fd(
                "title",
                "标题",
                "TEXT",
                "required",
                true,
                "indexed",
                true,
                "rules",
                List.of(rule("maxLength", 50))),
            fd("amount", "金额", "NUMBER", "indexed", true),
            fd("day", "日期", "DATE", "indexed", true),
            fd(
                "tags",
                "标签",
                "MULTI_SELECT",
                "indexed",
                true,
                "props",
                Map.of("options", options("红", "Red", "蓝", "Blue", "绿", "Green"))),
            fd("note", "备注", "TEXT"));
    schema.put("settings", Map.of("taskEditable", false));
    createAndPublishForm(
        "s9_filter",
        "筛选表单",
        schema,
        layout(3, List.of(group("基本信息", 3, List.of("title", "amount", "day"))), null));
    createWorkflowDef("s9_filter_flow", simpleUserWorkflow(aId));

    String f1 =
        startAs(adminToken, "s9_filter_flow", "F-1", "alpha", 100, "2026-01-15", List.of("Red"));
    String f2 =
        startAs(
            adminToken, "s9_filter_flow", "F-2", "beta", 250, "2026-02-20", List.of("Red", "Blue"));
    String f3 =
        startAs(
            adminToken, "s9_filter_flow", "F-3", "alphabet", 900, "2026-03-05", List.of("Green"));
    startAs(starterToken, "s9_filter_flow", "F-4", "gamma", 40, "2026-04-01", List.of("Blue"));
    String f1FormId =
        String.valueOf(
            jdbcTemplate.queryForObject(
                "SELECT id FROM form_instance WHERE business_key = 'F-1'", Long.class));

    String list = listInstances("formKey=s9_filter&size=20");
    assertThat(numberAt(list, "$.data.total")).isEqualTo(4);
    assertThat((Object) JsonPath.read(list, "$.data.list[0].data")).isNull();

    // numeric range / eq
    String byAmount =
        listInstances(
            "formKey=s9_filter&fieldKey=amount&fieldOp=between&fieldValue=100&fieldValue2=500");
    assertThat(businessKeys(byAmount)).containsExactlyInAnyOrder("F-1", "F-2");
    assertThat(
            businessKeys(
                listInstances("formKey=s9_filter&fieldKey=amount&fieldOp=eq&fieldValue=900")))
        .containsExactly("F-3");
    // date eq / between
    assertThat(
            businessKeys(
                listInstances("formKey=s9_filter&fieldKey=day&fieldOp=eq&fieldValue=2026-02-20")))
        .containsExactly("F-2");
    assertThat(
            businessKeys(
                listInstances(
                    "formKey=s9_filter&fieldKey=day&fieldOp=between&fieldValue=2026-01-01&fieldValue2=2026-02-28")))
        .containsExactlyInAnyOrder("F-1", "F-2");
    // text eq / like
    assertThat(
            businessKeys(
                listInstances("formKey=s9_filter&fieldKey=title&fieldOp=eq&fieldValue=alpha")))
        .containsExactly("F-1");
    assertThat(
            businessKeys(
                listInstances("formKey=s9_filter&fieldKey=title&fieldOp=like&fieldValue=alpha")))
        .containsExactlyInAnyOrder("F-1", "F-3");
    // multi-select stored as comma joined text -> like
    assertThat(
            businessKeys(
                listInstances("formKey=s9_filter&fieldKey=tags&fieldOp=like&fieldValue=Blue")))
        .containsExactlyInAnyOrder("F-2", "F-4");

    // bad filter requests
    assertListError("formKey=s9_filter&fieldKey=note&fieldOp=eq&fieldValue=x", "未标记为可索引");
    assertListError("formKey=s9_filter&fieldKey=missing&fieldOp=eq&fieldValue=x", "表单字段不存在");
    assertListError("fieldKey=amount&fieldOp=eq&fieldValue=1", "formKey 必填");
    assertListError(
        "formKey=s9_filter&fieldKey=day&fieldOp=eq&fieldValue=2026/02/20", "yyyy-MM-dd");
    assertListError("formKey=s9_filter&fieldKey=amount&fieldOp=eq&fieldValue=abc", "必须是数字");
    assertListError(
        "formKey=s9_filter&fieldKey=amount&fieldOp=like&fieldValue=1", "仅支持 eq/between");
    assertListError(
        "formKey=s9_filter&fieldKey=title&fieldOp=between&fieldValue=a&fieldValue2=b",
        "仅支持 eq/like");
    assertListError("formKey=s9_filter&fieldKey=title&fieldOp=eq&fieldValue=", "fieldValue 不能为空");
    assertListError("formKey=s9_filter&startTime=not-a-time", "时间格式");
    assertListError(
        "formKey=s9_filter&fieldKey=amount&fieldOp=between&fieldValue=500&fieldValue2=100", "不能大于");
    assertListError("formKey=missing_key&fieldKey=amount&fieldOp=eq&fieldValue=1", "表单定义不存在");

    // other filters: businessKey, keyword, mine, status, time
    assertThat(numberAt(listInstances("formKey=s9_filter&businessKey=F-3"), "$.data.total"))
        .isEqualTo(1);
    assertThat(numberAt(listInstances("formKey=s9_filter&keyword=F-2"), "$.data.total"))
        .isEqualTo(1);
    assertThat(numberAt(listInstances("formKey=s9_filter&mine=true"), "$.data.total")).isEqualTo(3);
    assertThat(
            numberAt(listInstancesAs(starterToken, "formKey=s9_filter&mine=true"), "$.data.total"))
        .isEqualTo(1);
    assertThat(numberAt(listInstances("formKey=s9_filter&status=SUBMITTED"), "$.data.total"))
        .isEqualTo(4);
    assertThat(numberAt(listInstances("formKey=s9_filter&status=OTHER"), "$.data.total")).isZero();
    assertThat(
            numberAt(
                listInstances(
                    "formKey=s9_filter&startTime=2000-01-01 00:00:00&endTime=2999-01-01 00:00:00"),
                "$.data.total"))
        .isEqualTo(4);
    assertThat(
            numberAt(
                listInstances("formKey=s9_filter&startTime=2999-01-01 00:00:00"), "$.data.total"))
        .isZero();

    // detail returns data + schema/layout of the recorded version
    String detail = okBody(perform(get("/form/instances/{id}", f1FormId), adminToken, null));
    assertThat((String) JsonPath.read(detail, "$.data.instance.businessKey")).isEqualTo("F-1");
    assertThat((Object) JsonPath.read(detail, "$.data.instance.data.amount")).isEqualTo(100);
    assertThat(numberAt(detail, "$.data.schema.fields.length()")).isEqualTo(5);
    assertThat(numberAt(detail, "$.data.layout.columns")).isEqualTo(3);
    assertThat((String) JsonPath.read(detail, "$.data.instance.createdByName")).isNotBlank();

    // permission boundaries: definition:list only can not create or read instances/definitions
    // detail body
    List<Long> definitionListPerm =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code = 'form:definition:list'",
            Long.class);
    String limitedRole = createRole("S9_LIMITED", "S9 Limited", definitionListPerm);
    createUser("s9_limited", List.of(Long.parseLong(limitedRole)));
    String limitedToken = loginAccess("s9_limited", PASSWORD);
    okBody(perform(get("/form/definitions"), limitedToken, null));
    assertStandardError(
        perform(
            post("/form/definitions"),
            limitedToken,
            formPayload("s9_nope", "无权限", schema(fd("a", "A", "TEXT")), null)),
        403);
    assertStandardError(perform(get("/form/instances"), limitedToken, null), 403);
    assertStandardError(perform(get("/form/instances/{id}", f1FormId), limitedToken, null), 403);

    List<Long> instanceListPerm =
        jdbcTemplate.queryForList(
            "SELECT id FROM sys_permission WHERE permission_code = 'form:instance:list'",
            Long.class);
    String viewerRole = createRole("S9_VIEWER", "S9 Viewer", instanceListPerm);
    createUser("s9_viewer", List.of(Long.parseLong(viewerRole)));
    String viewerToken = loginAccess("s9_viewer", PASSWORD);
    okBody(perform(get("/form/instances"), viewerToken, null));
    assertStandardError(perform(get("/form/instances/{id}", f1FormId), viewerToken, null), 403);

    // cross-tenant rows are invisible (tenant filter + explicit tenant_id predicates)
    jdbcTemplate.update(
        "INSERT INTO form_instance (id, tenant_id, form_key, form_name, form_version, business_key,"
            + " data_json, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        9999990001L,
        2L,
        "s9_filter",
        "other tenant",
        1,
        "OTHER-TENANT",
        "{\"title\":\"secret\",\"amount\":1}",
        "SUBMITTED");
    jdbcTemplate.update(
        "INSERT INTO wf_form_def (id, tenant_id, form_key, form_name, form_version, status,"
            + " schema_json) VALUES (?, ?, ?, ?, ?, ?, ?)",
        9999990002L,
        2L,
        "s9_other_tenant",
        "Other tenant def",
        1,
        "ACTIVE",
        "{\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"TEXT\"}]}");
    assertStandardError(perform(get("/form/instances/{id}", 9999990001L), adminToken, null), 404);
    assertStandardError(perform(get("/form/definitions/{id}", 9999990002L), adminToken, null), 404);
    assertThat(numberAt(listInstances("formKey=s9_filter&size=20"), "$.data.total")).isEqualTo(4);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM form_instance WHERE tenant_id = 1", Long.class))
        .isEqualTo(4);
  }

  // ------------------------------------------------------------------ 5 old schema version

  @Test
  void oldInstancesKeepRenderingWithTheirRecordedFormVersionSchema() throws Exception {
    Map<String, Object> v1Schema =
        schema(
            fd("name", "申请人", "TEXT", "required", true),
            fd(
                "days",
                "请假天数 V1",
                "NUMBER",
                "required",
                true,
                "indexed",
                true,
                "rules",
                List.of(rule("max", 10))));
    v1Schema.put("settings", Map.of("taskEditable", false));
    String v1Id =
        createAndPublishForm(
            "s9_version",
            "版本表单",
            v1Schema,
            layout(1, List.of(group("V1 分组", 1, List.of("name", "days"))), null));
    createWorkflowDef("s9_version_flow", simpleUserWorkflow(aId));

    Map<String, Object> oldData = new LinkedHashMap<>();
    oldData.put("name", "旧实例");
    oldData.put("days", 2);
    String oldBody =
        okBody(
            startFormRaw(
                starterToken, "s9_version_flow", "VER-OLD", oldData, "s9_version", null, null));
    String oldInstanceId = JsonPath.read(oldBody, "$.data.instance.id");
    String oldFormInstanceId = JsonPath.read(oldBody, "$.data.instance.formInstanceId");
    assertThat(numberAt(oldBody, "$.data.instance.formVersion")).isEqualTo(1);

    // publish v2: label changed, max lowered, new required field added
    Map<String, Object> v2Schema =
        schema(
            fd("name", "申请人", "TEXT", "required", true),
            fd(
                "days",
                "请假天数 V2",
                "NUMBER",
                "required",
                true,
                "indexed",
                true,
                "rules",
                List.of(rule("max", 5))),
            fd("extra", "扩展信息", "TEXT", "required", true));
    v2Schema.put("settings", Map.of("taskEditable", false));
    Map<String, Object> v2Payload = formPayload("s9_version", "版本表单 v2", v2Schema, null);
    String v2 = okBody(perform(post("/form/definitions"), adminToken, v2Payload));
    String v2Id = JsonPath.read(v2, "$.data.id");
    assertThat(numberAt(v2, "$.data.formVersion")).isEqualTo(2);
    okBody(perform(post("/form/definitions/{id}/publish", v2Id), adminToken, null));

    // old instance (both form detail and workflow detail) still uses v1 schema
    String oldFormDetail =
        okBody(perform(get("/form/instances/{id}", oldFormInstanceId), adminToken, null));
    assertThat(numberAt(oldFormDetail, "$.data.instance.formVersion")).isEqualTo(1);
    assertThat((String) JsonPath.read(oldFormDetail, "$.data.schema.fields[1].label"))
        .isEqualTo("请假天数 V1");
    assertThat(numberAt(oldFormDetail, "$.data.schema.fields.length()")).isEqualTo(2);
    assertThat((Object) JsonPath.read(oldFormDetail, "$.data.instance.data.days")).isEqualTo(2);
    assertThat((String) JsonPath.read(oldFormDetail, "$.data.layout.groups[0].title"))
        .isEqualTo("V1 分组");

    String oldWorkflowDetail =
        okBody(perform(get("/workflow/instances/{id}", oldInstanceId), adminToken, null));
    assertThat(numberAt(oldWorkflowDetail, "$.data.instance.formVersion")).isEqualTo(1);
    assertThat((String) JsonPath.read(oldWorkflowDetail, "$.data.formSchema.fields[1].label"))
        .isEqualTo("请假天数 V1");
    assertThat(numberAt(oldWorkflowDetail, "$.data.formSchema.fields.length()")).isEqualTo(2);
    assertThat((String) JsonPath.read(oldWorkflowDetail, "$.data.formLayout.groups[0].title"))
        .isEqualTo("V1 分组");

    // the archived v1 definition itself is still readable with its old schema
    String v1Def = okBody(perform(get("/form/definitions/{id}", v1Id), adminToken, null));
    assertThat((String) JsonPath.read(v1Def, "$.data.status")).isEqualTo("ARCHIVED");
    assertThat((String) JsonPath.read(v1Def, "$.data.schema.fields[1].label")).isEqualTo("请假天数 V1");

    // new starts use v2 schema: extra is required, days max is 5
    Map<String, Object> newData = new LinkedHashMap<>();
    newData.put("name", "新实例");
    newData.put("days", 4);
    MvcResult missingExtra =
        startFormRaw(
            starterToken, "s9_version_flow", "VER-NEW-1", newData, "s9_version", null, null);
    assertStandardError(missingExtra, 400);
    assertThat(messageOf(missingExtra)).isEqualTo("表单校验失败：扩展信息不能为空");

    Map<String, Object> newDataOk = new LinkedHashMap<>(newData);
    newDataOk.put("extra", "附加");
    String newBody =
        okBody(
            startFormRaw(
                starterToken, "s9_version_flow", "VER-NEW-2", newDataOk, "s9_version", null, null));
    String newFormId = JsonPath.read(newBody, "$.data.instance.formInstanceId");
    assertThat(numberAt(newBody, "$.data.instance.formVersion")).isEqualTo(2);
    String newDetail = okBody(perform(get("/form/instances/{id}", newFormId), adminToken, null));
    assertThat((String) JsonPath.read(newDetail, "$.data.schema.fields[1].label"))
        .isEqualTo("请假天数 V2");
    assertThat(numberAt(newDetail, "$.data.schema.fields.length()")).isEqualTo(3);

    Map<String, Object> tooManyDays = new LinkedHashMap<>(newDataOk);
    tooManyDays.put("days", 6);
    assertThat(
            messageOf(
                startFormRaw(
                    starterToken,
                    "s9_version_flow",
                    "VER-NEW-3",
                    tooManyDays,
                    "s9_version",
                    null,
                    null)))
        .isEqualTo("表单校验失败：请假天数 V2不能大于5");

    // the old instance data + field row were not rewritten by the new publish
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT value_number FROM form_instance_field WHERE instance_id = ? AND field_key = 'days'",
                BigDecimal.class,
                Long.parseLong(oldFormInstanceId)))
        .isEqualByComparingTo("2");
  }

  // ------------------------------------------------------------------ 6 pending-task form edit

  @Test
  void pendingTaskFormEditIsGatedByAssigneeAndTaskEditableSetting() throws Exception {
    Map<String, Object> editableSchema =
        schema(
            fd(
                "days",
                "请假天数",
                "NUMBER",
                "required",
                true,
                "indexed",
                true,
                "rules",
                List.of(rule("min", 1), rule("max", 10))),
            fd("note", "备注", "TEXT", "rules", List.of(rule("maxLength", 5))));
    editableSchema.put("settings", Map.of("taskEditable", true));
    createAndPublishForm("s9_edit", "可编辑表单", editableSchema, null);
    createWorkflowDef("s9_edit_flow", simpleUserWorkflow(aId));

    Map<String, Object> data = new LinkedHashMap<>();
    data.put("days", 2);
    data.put("note", "初始");
    String started =
        okBody(startFormRaw(starterToken, "s9_edit_flow", "EDIT-1", data, "s9_edit", null, null));
    String instanceId = JsonPath.read(started, "$.data.instance.id");
    String formInstanceId = JsonPath.read(started, "$.data.instance.formInstanceId");
    String taskId = JsonPath.read(started, "$.data.tasks[0].id");
    assertThat((String) JsonPath.read(started, "$.data.instance.formData.note")).isEqualTo("初始");

    Map<String, Object> edited = new LinkedHashMap<>();
    edited.put("days", 7);
    edited.put("note", "ok");
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("formData", edited);

    // only the current assignee may edit (starter gets 403)
    assertStandardError(
        perform(put("/workflow/tasks/{id}/form-data", taskId), starterToken, body), 403);

    // assignee edits: form data, wf_instance.form_data and the indexed field row are all updated
    String afterEdit = okBody(perform(put("/workflow/tasks/{id}/form-data", taskId), aToken, body));
    assertThat((Object) JsonPath.read(afterEdit, "$.data.instance.formData.days")).isEqualTo(7);
    assertThat((String) JsonPath.read(afterEdit, "$.data.instance.formData.note")).isEqualTo("ok");
    assertThat(strings(afterEdit, "$.data.records[*].action")).contains("FORM_UPDATE");
    String formDetail =
        okBody(perform(get("/form/instances/{id}", formInstanceId), adminToken, null));
    assertThat((Object) JsonPath.read(formDetail, "$.data.instance.data.days")).isEqualTo(7);
    assertThat((String) JsonPath.read(formDetail, "$.data.instance.data.note")).isEqualTo("ok");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT value_number FROM form_instance_field WHERE instance_id = ? AND field_key = 'days'",
                BigDecimal.class,
                Long.parseLong(formInstanceId)))
        .isEqualByComparingTo("7");
    String byDays = listInstances("formKey=s9_edit&fieldKey=days&fieldOp=eq&fieldValue=7");
    assertThat(businessKeys(byDays)).containsExactly("EDIT-1");

    // invalid edit is rejected and leaves the stored data untouched
    Map<String, Object> invalidEdit = new LinkedHashMap<>();
    invalidEdit.put("days", 11);
    invalidEdit.put("note", "ok");
    MvcResult rejected =
        perform(
            put("/workflow/tasks/{id}/form-data", taskId), aToken, Map.of("formData", invalidEdit));
    assertStandardError(rejected, 400);
    assertThat(messageOf(rejected)).isEqualTo("表单校验失败：请假天数不能大于10");
    String afterReject =
        okBody(perform(get("/workflow/instances/{id}", instanceId), adminToken, null));
    assertThat((Object) JsonPath.read(afterReject, "$.data.instance.formData.days")).isEqualTo(7);

    // after the task is approved it is no longer PENDING -> edit rejected
    okBody(perform(post("/workflow/tasks/{id}/approve", taskId), aToken, Map.of("comment", "同意")));
    MvcResult afterApprove = perform(put("/workflow/tasks/{id}/form-data", taskId), aToken, body);
    assertThat(afterApprove.getResponse().getStatus()).isEqualTo(400);
    assertThat(messageOf(afterApprove)).contains("已处理");

    // a form version that did not opt in (settings.taskEditable=false) can not be edited
    Map<String, Object> lockedSchema =
        schema(fd("days", "请假天数", "NUMBER", "required", true, "indexed", true));
    lockedSchema.put("settings", Map.of("taskEditable", false));
    createAndPublishForm("s9_locked", "锁定表单", lockedSchema, null);
    createWorkflowDef("s9_locked_flow", simpleUserWorkflow(aId));
    Map<String, Object> lockedData = new LinkedHashMap<>();
    lockedData.put("days", 3);
    String lockedStarted =
        okBody(
            startFormRaw(
                starterToken,
                "s9_locked_flow",
                "EDIT-LOCKED",
                lockedData,
                "s9_locked",
                null,
                null));
    String lockedTaskId = JsonPath.read(lockedStarted, "$.data.tasks[0].id");
    Map<String, Object> lockedBody = new LinkedHashMap<>();
    Map<String, Object> lockedEdit = new LinkedHashMap<>();
    lockedEdit.put("days", 4);
    lockedBody.put("formData", lockedEdit);
    MvcResult lockedResult =
        perform(put("/workflow/tasks/{id}/form-data", lockedTaskId), aToken, lockedBody);
    assertStandardError(lockedResult, 400);
    assertThat(messageOf(lockedResult)).contains("未开启审批中编辑");
  }

  // ------------------------------------------------------------------ schema helpers

  private static Map<String, Object> schema(Map<String, Object>... fields) {
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("fields", List.of(fields));
    return schema;
  }

  private static Map<String, Object> schema(List<Map<String, Object>> fields) {
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("fields", fields);
    return schema;
  }

  private static Map<String, Object> fd(String key, String label, String type, Object... kv) {
    Map<String, Object> field = new LinkedHashMap<>();
    field.put("key", key);
    field.put("label", label);
    field.put("type", type);
    for (int i = 0; i + 1 < kv.length; i += 2) {
      field.put((String) kv[i], kv[i + 1]);
    }
    return field;
  }

  private static Map<String, Object> rule(String type, Object value) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("type", type);
    if (value != null) rule.put("value", value);
    return rule;
  }

  private static Map<String, Object> pattern(String regex) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("type", "pattern");
    rule.put("pattern", regex);
    return rule;
  }

  private static Map<String, Object> validator(String expression, String message) {
    Map<String, Object> validator = new LinkedHashMap<>();
    validator.put("expression", expression);
    if (message != null) validator.put("message", message);
    return validator;
  }

  private static Map<String, Object> linkage(
      String when,
      String target,
      Boolean visible,
      Boolean required,
      Boolean disabled,
      List<Map<String, Object>> options) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("when", when);
    rule.put("target", target);
    if (visible != null) rule.put("visible", visible);
    if (disabled != null) rule.put("disabled", disabled);
    if (required != null) rule.put("required", required);
    if (options != null) rule.put("options", options);
    return rule;
  }

  private static List<Map<String, Object>> options(String... labelValues) {
    List<Map<String, Object>> options = new ArrayList<>();
    for (int i = 0; i + 1 < labelValues.length; i += 2) {
      Map<String, Object> option = new LinkedHashMap<>();
      option.put("label", labelValues[i]);
      option.put("value", labelValues[i + 1]);
      options.add(option);
    }
    return options;
  }

  private static Map<String, Object> cascaderNode(
      String label, String value, List<Map<String, Object>> children) {
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("label", label);
    node.put("value", value);
    if (children != null) node.put("children", children);
    return node;
  }

  private static Map<String, Object> layout(
      int columns, List<Map<String, Object>> groups, Map<String, Object> spans) {
    Map<String, Object> layout = new LinkedHashMap<>();
    layout.put("columns", columns);
    if (groups != null) layout.put("groups", groups);
    if (spans != null) layout.put("spans", spans);
    return layout;
  }

  private static Map<String, Object> group(String title, int columns, List<String> fields) {
    Map<String, Object> group = new LinkedHashMap<>();
    group.put("title", title);
    group.put("columns", columns);
    group.put("fields", fields);
    return group;
  }

  private Map<String, Object> validLeave() {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("leaveType", "PERSONAL");
    data.put("days", 2);
    data.put("startDate", "2026-05-01");
    data.put("endDate", "2026-05-03");
    data.put("reason", "探亲");
    data.put("subType", "A");
    return data;
  }

  // ------------------------------------------------------------------ workflow helpers

  private Map<String, Object> simpleUserWorkflow(String approverId) {
    return workflowDef(
        List.of(
            baseNode("start", "开始", "START"),
            approvalNode("approve", "审批", "ANY", userRule(approverId)),
            baseNode("end", "结束", "END")),
        List.of(edge("start", "approve"), edge("approve", "end")));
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

  private Map<String, Object> userRule(String userId) {
    Map<String, Object> rule = new LinkedHashMap<>();
    rule.put("type", "USER");
    rule.put("userIds", List.of(userId));
    return rule;
  }

  private Map<String, Object> edge(String from, String to) {
    Map<String, Object> edge = new LinkedHashMap<>();
    edge.put("from", from);
    edge.put("to", to);
    return edge;
  }

  private Map<String, Object> condEdge(String from, String to, String condition) {
    Map<String, Object> edge = edge(from, to);
    edge.put("condition", condition);
    return edge;
  }

  // ------------------------------------------------------------------ form/workflow API helpers

  private Map<String, Object> formPayload(
      String formKey, String formName, Map<String, Object> schema, Map<String, Object> layout) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("formKey", formKey);
    payload.put("formName", formName);
    payload.put("schema", schema);
    if (layout != null) payload.put("layout", layout);
    payload.put("remark", "Stage 9 test");
    return payload;
  }

  private String createAndPublishForm(
      String formKey, String formName, Map<String, Object> schema, Map<String, Object> layout)
      throws Exception {
    String body =
        okBody(
            perform(
                post("/form/definitions"),
                adminToken,
                formPayload(formKey, formName, schema, layout)));
    String id = JsonPath.read(body, "$.data.id");
    okBody(perform(post("/form/definitions/{id}/publish", id), adminToken, null));
    return id;
  }

  private void assertSchemaError(
      String formKey, Map<String, Object> schema, Map<String, Object> layout, String expected)
      throws Exception {
    MvcResult result =
        perform(
            post("/form/definitions"), adminToken, formPayload(formKey, formKey, schema, layout));
    assertStandardError(result, 400);
    assertThat(messageOf(result)).as("schema error message").contains(expected);
  }

  private void createWorkflowDef(String defKey, Map<String, Object> def) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("defKey", defKey);
    payload.put("defName", defKey);
    payload.put("definition", def);
    payload.put("remark", "Stage 9 test");
    String body = okBody(perform(post("/workflow/definitions"), adminToken, payload));
    String id = JsonPath.read(body, "$.data.id");
    okBody(perform(post("/workflow/definitions/{id}/publish", id), adminToken, null));
  }

  private MvcResult startFormRaw(
      String token,
      String defKey,
      String businessKey,
      Map<String, Object> formData,
      String formKey,
      Integer formVersion,
      Map<String, Object> variables)
      throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("defKey", defKey);
    payload.put("businessKey", businessKey);
    payload.put("title", businessKey);
    if (formKey != null) payload.put("formKey", formKey);
    if (formVersion != null) payload.put("formVersion", formVersion);
    payload.put("formData", formData);
    payload.put("variables", variables == null ? Map.of() : variables);
    return perform(post("/workflow/instances"), token, payload);
  }

  private String startAs(
      String token,
      String defKey,
      String businessKey,
      String title,
      int amount,
      String day,
      List<String> tags)
      throws Exception {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("title", title);
    data.put("amount", amount);
    data.put("day", day);
    data.put("tags", tags);
    String body = okBody(startFormRaw(token, defKey, businessKey, data, "s9_filter", null, null));
    return JsonPath.read(body, "$.data.instance.id");
  }

  private String listInstances(String queryString) throws Exception {
    return listInstancesAs(adminToken, queryString);
  }

  private String listInstancesAs(String token, String queryString) throws Exception {
    String[] pairs = queryString.split("&");
    MockHttpServletRequestBuilder builder = get("/form/instances");
    for (String pair : pairs) {
      int eq = pair.indexOf('=');
      String name = eq < 0 ? pair : pair.substring(0, eq);
      String value = eq < 0 ? "" : pair.substring(eq + 1);
      builder.param(name, value);
    }
    return okBody(perform(builder, token, null));
  }

  private void assertListError(String queryString, String expected) throws Exception {
    String[] pairs = queryString.split("&");
    MockHttpServletRequestBuilder builder = get("/form/instances");
    for (String pair : pairs) {
      int eq = pair.indexOf('=');
      String name = eq < 0 ? pair : pair.substring(0, eq);
      String value = eq < 0 ? "" : pair.substring(eq + 1);
      builder.param(name, value);
    }
    MvcResult result = perform(builder, adminToken, null);
    assertStandardError(result, 400);
    assertThat(messageOf(result)).as("list filter error").contains(expected);
  }

  private List<String> businessKeys(String listBody) {
    return strings(listBody, "$.data.list[*].businessKey");
  }

  private Map<String, Object> firstTask(String detailBody, String nodeKey) throws Exception {
    List<Map<String, Object>> tasks = JsonPath.read(detailBody, "$.data.tasks");
    return tasks.stream()
        .filter(t -> nodeKey.equals(t.get("nodeKey")))
        .filter(t -> "PENDING".equals(t.get("status")))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no pending task for node " + nodeKey));
  }

  private Map<String, Object> node(String detailJson, String nodeKey) throws Exception {
    List<Map<String, Object>> nodes = JsonPath.read(detailJson, "$.data.nodes");
    return nodes.stream()
        .filter(n -> nodeKey.equals(n.get("nodeKey")))
        .reduce((first, second) -> second)
        .orElseThrow(() -> new AssertionError("node not found: " + nodeKey));
  }

  private long numberAt(String body, String path) {
    Object value = JsonPath.read(body, path);
    return value == null ? 0 : ((Number) value).longValue();
  }

  private Object nullableAt(String body, String path) {
    try {
      return JsonPath.read(body, path);
    } catch (RuntimeException ex) {
      return null;
    }
  }

  @SuppressWarnings("unchecked")
  private List<String> strings(String body, String path) {
    return (List<String>) JsonPath.read(body, path);
  }

  // ------------------------------------------------------------------ request helpers

  private MvcResult perform(
      MockHttpServletRequestBuilder builder, String accessToken, Object payload) throws Exception {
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

  private String createRole(String code, String name, List<Long> permissionIds) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", code);
    payload.put("roleName", name);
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

  private String createUser(String username, List<Long> roleIds) throws Exception {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("username", username);
    payload.put("password", PASSWORD);
    payload.put("nickname", username);
    payload.put("deptId", 1);
    payload.put("roleIds", roleIds);
    String body = okBody(perform(post("/system/users"), adminToken, payload));
    return JsonPath.read(body, "$.data.id");
  }

  private void cleanup() {
    jdbcTemplate.update("DELETE FROM form_instance_field");
    jdbcTemplate.update("DELETE FROM form_instance");
    jdbcTemplate.update("DELETE FROM wf_task_record");
    jdbcTemplate.update("DELETE FROM wf_task");
    jdbcTemplate.update("DELETE FROM wf_node_exec");
    jdbcTemplate.update("DELETE FROM wf_instance");
    jdbcTemplate.update("DELETE FROM wf_def");
    jdbcTemplate.update("DELETE FROM wf_form_def");
    jdbcTemplate.update("DELETE FROM sys_notification");
    jdbcTemplate.update(
        "DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE username LIKE 's9_%')");
    jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE 's9_%'");
    jdbcTemplate.update(
        "DELETE FROM sys_role_permission WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S9_%')");
    jdbcTemplate.update(
        "DELETE FROM sys_role_menu WHERE role_id IN (SELECT id FROM sys_role WHERE role_code LIKE 'S9_%')");
    jdbcTemplate.update("DELETE FROM sys_role WHERE role_code LIKE 'S9_%'");
  }
}
